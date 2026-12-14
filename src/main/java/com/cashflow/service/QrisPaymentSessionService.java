package com.cashflow.service;

import com.cashflow.dto.PosCheckoutRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Menyimpan sesi pembayaran QRIS yang sedang menunggu pembayaran pembeli
 * agar modal Kasir bisa mendeteksi status LUNAS secara otomatis lewat polling
 * ketika webhook notifikasi (DANA/MacroDroid/Payment Gateway) masuk.
 */
@Service
public class QrisPaymentSessionService {

    private static final long TTL_SECONDS = 900; // 15 menit
    private static final Pattern RUPIAH_PATTERN = Pattern.compile("(?i)(?:rp\\.?|idr)\\s*([0-9][0-9.,]*)");

    private final Map<String, QrisSession> sessions = new ConcurrentHashMap<>();
    private final PosService posService;

    public QrisPaymentSessionService(PosService posService) {
        this.posService = posService;
    }

    public QrisSession createSession(Long businessId, Long userId, BigDecimal total, PosCheckoutRequest request) {
        cleanupExpired();
        String token = UUID.randomUUID().toString();
        long expectedRupiah = total.setScale(0, RoundingMode.HALF_UP).longValueExact();
        QrisSession session = new QrisSession(token, businessId, userId, expectedRupiah, request);
        sessions.put(token, session);
        return session;
    }

    public QrisSession getSession(String token, Long businessId) {
        cleanupExpired();
        QrisSession s = sessions.get(token);
        if (s == null || !s.businessId.equals(businessId)) {
            return null;
        }
        return s;
    }

    public void cancelSession(String token, Long businessId) {
        QrisSession s = getSession(token, businessId);
        if (s != null && "PENDING".equals(s.status)) {
            s.status = "CANCELLED";
        }
    }

    /**
     * Dipanggil oleh webhook saat notifikasi uang masuk diterima.
     * Mencocokkan nominal rupiah dengan sesi PENDING terbaru milik usaha tersebut,
     * lalu langsung menyelesaikan checkout secara atomik.
     */
    public synchronized Map<String, Object> matchAndConfirm(Long businessId, Long amountRupiah, String referenceNumber) {
        cleanupExpired();
        if (amountRupiah == null || amountRupiah <= 0) {
            return Map.of("matched", false, "message", "Nominal tidak valid atau tidak terbaca.");
        }

        QrisSession matched = sessions.values().stream()
                .filter(s -> s.businessId.equals(businessId)
                        && "PENDING".equals(s.status)
                        && s.expectedAmount == amountRupiah)
                .max(Comparator.comparing(s -> s.createdAt))
                .orElse(null);

        if (matched == null) {
            return Map.of("matched", false, "message", "Tidak ada tagihan QRIS menunggu dengan nominal Rp " + amountRupiah);
        }

        if (referenceNumber != null && !referenceNumber.isBlank()) {
            matched.request.setReferenceNumber(referenceNumber.trim());
        } else if (matched.request.getReferenceNumber() == null || matched.request.getReferenceNumber().isBlank()) {
            matched.request.setReferenceNumber("AUTO-QRIS");
        }

        Map<String, Object> saleResult = posService.checkout(matched.businessId, matched.userId, matched.request);
        matched.saleResult = saleResult;
        matched.status = "PAID";

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("matched", true);
        res.put("sessionToken", matched.token);
        res.put("sale", saleResult);
        return res;
    }

    /**
     * Ekstrak nominal rupiah dari teks notifikasi HP (mis. "Anda menerima Rp15.000 dari BUDI").
     */
    public Long extractAmountFromText(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher m = RUPIAH_PATTERN.matcher(text);
        if (m.find()) {
            return parseNumericRupiah(m.group(1));
        }
        // Fallback: jika hanya berisi angka
        String digitsOnly = text.replaceAll("[^0-9]", "");
        if (!digitsOnly.isEmpty() && digitsOnly.length() <= 10) {
            try { return Long.parseLong(digitsOnly); } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private Long parseNumericRupiah(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim();
        // Hapus desimal ",00" atau ".00" di ujung
        s = s.replaceAll("[,.]00$", "");
        // Hapus pemisah ribuan titik/koma
        s = s.replace(".", "").replace(",", "");
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void cleanupExpired() {
        Instant cutoff = Instant.now().minusSeconds(TTL_SECONDS);
        sessions.entrySet().removeIf(e -> e.getValue().createdAt.isBefore(cutoff));
    }

    public static class QrisSession {
        public final String token;
        public final Long businessId;
        public final Long userId;
        public final long expectedAmount;
        public final PosCheckoutRequest request;
        public final Instant createdAt = Instant.now();
        public volatile String status = "PENDING";
        public volatile Map<String, Object> saleResult;

        public QrisSession(String token, Long businessId, Long userId, long expectedAmount, PosCheckoutRequest request) {
            this.token = token;
            this.businessId = businessId;
            this.userId = userId;
            this.expectedAmount = expectedAmount;
            this.request = request;
        }
    }
}
