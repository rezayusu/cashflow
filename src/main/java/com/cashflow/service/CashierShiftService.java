package com.cashflow.service;

import com.cashflow.entity.BusinessSetting;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.repository.PaymentRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Manajemen Shift Kasir (Buka/Tutup Shift & Rekap Laci Kas / Cash Drawer Reconciliation).
 * Data shift tersimpan per business_id secara persisten di business_settings.settings (JSONB),
 * sedangkan ringkasan penjualan tunai & non-tunai dihitung langsung dari tabel payments PostgreSQL.
 */
@Service
public class CashierShiftService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_HISTORY = 30;

    private final BusinessSettingRepository settingRepository;
    private final PaymentRepository paymentRepository;
    private final ActivityLogService activityLogService;

    public CashierShiftService(BusinessSettingRepository settingRepository,
                               PaymentRepository paymentRepository,
                               ActivityLogService activityLogService) {
        this.settingRepository = settingRepository;
        this.paymentRepository = paymentRepository;
        this.activityLogService = activityLogService;
    }

    public static class ShiftSummary {
        public String id;
        public String status; // OPEN | CLOSED
        public Long openedByUserId;
        public String openedByName;
        public String openedAt;
        public String closedAt;
        public String closedByName;
        public BigDecimal openingCash = BigDecimal.ZERO;
        public BigDecimal cashSales = BigDecimal.ZERO;
        public BigDecimal nonCashSales = BigDecimal.ZERO;
        public long transactionCount;
        public BigDecimal expectedCash = BigDecimal.ZERO;
        public BigDecimal actualCash;
        public BigDecimal difference;
        public String openNote;
        public String closeNote;
    }

    @Transactional(readOnly = true)
    public ShiftSummary getActiveShift(Long businessId) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null) return null;
        Map<String, Object> root = readRoot(setting);
        Object shiftsObj = root.get("cashierShifts");
        if (!(shiftsObj instanceof Map<?, ?> sec)) return null;
        Object activeObj = sec.get("active");
        if (!(activeObj instanceof Map<?, ?> m)) return null;

        ShiftSummary s = fromMap(m);
        if (s == null || !"OPEN".equals(s.status)) return null;

        // Hitung real-time penjualan tunai & non-tunai dari PostgreSQL sejak shift dibuka
        OffsetDateTime start = parseTime(s.openedAt);
        OffsetDateTime now = OffsetDateTime.now();
        populateLiveTotals(businessId, s, start, now);
        return s;
    }

    @Transactional(readOnly = true)
    public List<ShiftSummary> getShiftHistory(Long businessId) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null) return List.of();
        Map<String, Object> root = readRoot(setting);
        Object shiftsObj = root.get("cashierShifts");
        if (!(shiftsObj instanceof Map<?, ?> sec)) return List.of();
        Object histObj = sec.get("history");
        if (!(histObj instanceof List<?> list)) return List.of();

        List<ShiftSummary> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> m) {
                ShiftSummary s = fromMap(m);
                if (s != null) result.add(s);
            }
        }
        return result;
    }

    @Transactional
    public ShiftSummary openShift(Long businessId, Long userId, String userName,
                                  BigDecimal openingCash, String note) {
        if (openingCash == null || openingCash.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Modal awal laci kas tidak boleh negatif.");
        }
        if (getActiveShift(businessId) != null) {
            throw new BusinessException("Masih ada shift kasir yang sedang aktif. Tutup shift sebelumnya terlebih dahulu.");
        }

        BusinessSetting setting = settingRepository.findByBusinessId(businessId)
                .orElseThrow(() -> new BusinessException("Pengaturan usaha tidak ditemukan."));
        Map<String, Object> root = readRoot(setting);
        Map<String, Object> sec = ensureSection(root);

        ShiftSummary s = new ShiftSummary();
        s.id = "SHF-" + System.currentTimeMillis();
        s.status = "OPEN";
        s.openedByUserId = userId;
        s.openedByName = userName;
        s.openedAt = OffsetDateTime.now().toString();
        s.openingCash = openingCash;
        s.expectedCash = openingCash;
        s.openNote = note != null && !note.isBlank() ? note.trim() : null;

        sec.put("active", toMap(s));
        saveRoot(setting, root);

        activityLogService.log(businessId, userId, "SHIFT_OPEN",
                "Membuka shift kasir dengan modal awal " + openingCash.toPlainString());
        return s;
    }

    @Transactional
    public ShiftSummary closeShift(Long businessId, Long userId, String userName,
                                   BigDecimal actualCash, String closeNote) {
        if (actualCash == null || actualCash.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Nominal uang fisik di laci tidak boleh negatif.");
        }

        BusinessSetting setting = settingRepository.findByBusinessId(businessId)
                .orElseThrow(() -> new BusinessException("Pengaturan usaha tidak ditemukan."));
        Map<String, Object> root = readRoot(setting);
        Map<String, Object> sec = ensureSection(root);
        Object activeObj = sec.get("active");
        if (!(activeObj instanceof Map<?, ?> activeMap)) {
            throw new BusinessException("Tidak ada shift kasir yang sedang dibuka.");
        }

        ShiftSummary s = fromMap(activeMap);
        OffsetDateTime start = parseTime(s.openedAt);
        OffsetDateTime closedAt = OffsetDateTime.now();
        populateLiveTotals(businessId, s, start, closedAt);

        s.status = "CLOSED";
        s.closedAt = closedAt.toString();
        s.closedByName = userName;
        s.actualCash = actualCash;
        s.difference = actualCash.subtract(s.expectedCash);
        s.closeNote = closeNote != null && !closeNote.isBlank() ? closeNote.trim() : null;

        List<Map<String, Object>> history = ensureHistory(sec);
        history.add(0, toMap(s));
        if (history.size() > MAX_HISTORY) {
            history.subList(MAX_HISTORY, history.size()).clear();
        }
        sec.remove("active");
        saveRoot(setting, root);

        String statusText = s.difference.compareTo(BigDecimal.ZERO) == 0 ? "COCOK"
                : (s.difference.compareTo(BigDecimal.ZERO) > 0 ? "LEBIH +" + s.difference.toPlainString()
                : "KURANG " + s.difference.toPlainString());
        activityLogService.log(businessId, userId, "SHIFT_CLOSE",
                "Menutup shift kasir (fisik: " + actualCash.toPlainString() + ", seharusnya: " + s.expectedCash.toPlainString() + ", selisih: " + statusText + ")");
        return s;
    }

    private void populateLiveTotals(Long businessId, ShiftSummary s, OffsetDateTime start, OffsetDateTime end) {
        List<Object[]> rows = paymentRepository.summarizeByMethodAndPeriod(businessId, start, end);
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal nonCash = BigDecimal.ZERO;
        long trx = 0;
        for (Object[] row : rows) {
            String method = row[0] != null ? String.valueOf(row[0]) : "";
            long cnt = row[1] instanceof Number n ? n.longValue() : 0L;
            BigDecimal sum = row[2] instanceof BigDecimal bd ? bd : BigDecimal.ZERO;
            trx += cnt;
            if ("CASH".equalsIgnoreCase(method)) {
                cash = cash.add(sum);
            } else {
                nonCash = nonCash.add(sum);
            }
        }
        s.cashSales = cash;
        s.nonCashSales = nonCash;
        s.transactionCount = trx;
        s.expectedCash = s.openingCash.add(cash);
    }

    private OffsetDateTime parseTime(String iso) {
        try {
            return OffsetDateTime.parse(iso);
        } catch (Exception e) {
            return OffsetDateTime.now().minusHours(1);
        }
    }

    private ShiftSummary fromMap(Map<?, ?> m) {
        ShiftSummary s = new ShiftSummary();
        s.id = str(m.get("id"));
        s.status = str(m.get("status"));
        s.openedByUserId = m.get("openedByUserId") instanceof Number n ? n.longValue() : null;
        s.openedByName = str(m.get("openedByName"));
        s.openedAt = str(m.get("openedAt"));
        s.closedAt = str(m.get("closedAt"));
        s.closedByName = str(m.get("closedByName"));
        s.openingCash = bd(m.get("openingCash"));
        s.cashSales = bd(m.get("cashSales"));
        s.nonCashSales = bd(m.get("nonCashSales"));
        s.transactionCount = m.get("transactionCount") instanceof Number n ? n.longValue() : 0L;
        s.expectedCash = bd(m.get("expectedCash"));
        s.actualCash = m.get("actualCash") != null ? bd(m.get("actualCash")) : null;
        s.difference = m.get("difference") != null ? bd(m.get("difference")) : null;
        s.openNote = str(m.get("openNote"));
        s.closeNote = str(m.get("closeNote"));
        return s;
    }

    private Map<String, Object> toMap(ShiftSummary s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id);
        m.put("status", s.status);
        m.put("openedByUserId", s.openedByUserId);
        m.put("openedByName", s.openedByName);
        m.put("openedAt", s.openedAt);
        if (s.closedAt != null) m.put("closedAt", s.closedAt);
        if (s.closedByName != null) m.put("closedByName", s.closedByName);
        m.put("openingCash", s.openingCash);
        m.put("cashSales", s.cashSales);
        m.put("nonCashSales", s.nonCashSales);
        m.put("transactionCount", s.transactionCount);
        m.put("expectedCash", s.expectedCash);
        if (s.actualCash != null) m.put("actualCash", s.actualCash);
        if (s.difference != null) m.put("difference", s.difference);
        if (s.openNote != null) m.put("openNote", s.openNote);
        if (s.closeNote != null) m.put("closeNote", s.closeNote);
        return m;
    }

    private String str(Object o) { return o != null ? String.valueOf(o) : null; }

    private BigDecimal bd(Object o) {
        if (o == null) return BigDecimal.ZERO;
        try { return new BigDecimal(String.valueOf(o)); } catch (Exception e) { return BigDecimal.ZERO; }
    }

    private Map<String, Object> readRoot(BusinessSetting setting) {
        if (setting.getSettings() == null || setting.getSettings().isBlank()) return new LinkedHashMap<>();
        try { return MAPPER.readValue(setting.getSettings(), new TypeReference<>() {}); }
        catch (Exception e) { return new LinkedHashMap<>(); }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> ensureSection(Map<String, Object> root) {
        Object existing = root.get("cashierShifts");
        if (existing instanceof Map<?, ?> m) {
            Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) m);
            root.put("cashierShifts", copy);
            return copy;
        }
        Map<String, Object> fresh = new LinkedHashMap<>();
        root.put("cashierShifts", fresh);
        return fresh;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> ensureHistory(Map<String, Object> sec) {
        Object existing = sec.get("history");
        if (existing instanceof List<?> list) {
            List<Map<String, Object>> copy = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) copy.add(new LinkedHashMap<>((Map<String, Object>) m));
            }
            sec.put("history", copy);
            return copy;
        }
        List<Map<String, Object>> fresh = new ArrayList<>();
        sec.put("history", fresh);
        return fresh;
    }

    private void saveRoot(BusinessSetting setting, Map<String, Object> root) {
        try {
            setting.setSettings(MAPPER.writeValueAsString(root));
            settingRepository.save(setting);
        } catch (Exception e) {
            throw new BusinessException("Gagal menyimpan data shift kasir.");
        }
    }
}
