package com.cashflow.service;

import com.cashflow.dto.QrisConfig;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.repository.BusinessSettingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Konversi QRIS statis EMVCo menjadi QRIS dinamis (nominal otomatis) dan
 * pengelolaan konfigurasi QRIS / E-Wallet di JSONB {@code business_settings.settings}.
 *
 * <p>Seluruh proses berjalan lokal tanpa API pihak ketiga.</p>
 */
@Service
public class QrisService {

    private static final Logger log = LoggerFactory.getLogger(QrisService.class);

    /** Poly & init CRC-16/CCITT-FALSE sesuai standar QRIS Bank Indonesia. */
    private static final int CRC_POLY = 0x1021;
    private static final int CRC_INIT = 0xFFFF;

    private final BusinessSettingRepository settingRepository;
    private final ObjectMapper objectMapper;

    public QrisService(BusinessSettingRepository settingRepository, ObjectMapper objectMapper) {
        this.settingRepository = settingRepository;
        this.objectMapper = objectMapper;
    }

    /* =========================================================
       Konfigurasi JSONB
       ========================================================= */

    public QrisConfig readConfig(Long businessId) {
        return settingRepository.findByBusinessId(businessId)
                .map(this::readConfig)
                .orElseGet(QrisConfig::new);
    }

    public QrisConfig readConfig(BusinessSetting setting) {
        QrisConfig config = new QrisConfig();
        if (setting == null || setting.getSettings() == null || setting.getSettings().isBlank()) {
            return config;
        }
        try {
            JsonNode root = objectMapper.readTree(setting.getSettings());
            JsonNode qris = root.path("qris");
            if (!qris.isObject()) {
                return config;
            }
            config.setStaticQris(text(qris, "staticQris"));
            config.setImagePath(text(qris, "imagePath"));
            config.setEwalletName(text(qris, "ewalletName"));
            config.setEwalletNumber(text(qris, "ewalletNumber"));
            config.setEwalletOwner(text(qris, "ewalletOwner"));
            config.setWebhookSecret(text(qris, "webhookSecret"));
            JsonNode accountId = qris.get("cashAccountId");
            if (accountId != null && !accountId.isNull()) {
                if (accountId.isNumber()) {
                    config.setCashAccountId(accountId.asLong());
                } else if (!accountId.asText().isBlank()) {
                    try {
                        config.setCashAccountId(Long.parseLong(accountId.asText().trim()));
                    } catch (NumberFormatException ignored) {
                        // biarkan null
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Gagal membaca konfigurasi QRIS dari JSONB: {}", ex.getMessage());
        }
        return config;
    }

    /**
     * Menggabungkan konfigurasi QRIS ke JSON pengaturan yang sudah ada tanpa
     * menghapus key lain (mis. pengaturan lain di masa depan).
     */
    public String mergeSettings(String existingJson, QrisConfig config) {
        ObjectNode root;
        try {
            if (existingJson != null && !existingJson.isBlank()) {
                JsonNode parsed = objectMapper.readTree(existingJson);
                root = parsed.isObject() ? (ObjectNode) parsed : objectMapper.createObjectNode();
            } else {
                root = objectMapper.createObjectNode();
            }
        } catch (Exception ex) {
            log.warn("JSON pengaturan tidak valid, akan ditimpa: {}", ex.getMessage());
            root = objectMapper.createObjectNode();
        }

        ObjectNode qris = objectMapper.createObjectNode();
        putText(qris, "staticQris", config.getStaticQris());
        putText(qris, "imagePath", config.getImagePath());
        putText(qris, "ewalletName", config.getEwalletName());
        putText(qris, "ewalletNumber", config.getEwalletNumber());
        putText(qris, "ewalletOwner", config.getEwalletOwner());
        String existingSecret = root.path("qris").path("webhookSecret").asText("");
        String secret = (config.getWebhookSecret() != null && !config.getWebhookSecret().isBlank())
                ? config.getWebhookSecret().trim()
                : (!existingSecret.isBlank() ? existingSecret : generateSecret());
        qris.put("webhookSecret", secret);
        if (config.getCashAccountId() != null) {
            qris.put("cashAccountId", config.getCashAccountId());
        }
        root.set("qris", qris);

        try {
            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            throw new IllegalStateException("Gagal menyimpan konfigurasi QRIS.", ex);
        }
    }

    private static String generateSecret() {
        return "cf_" + java.util.UUID.randomUUID().toString().replace("-", "");
    }

    public String ensureWebhookSecret(Long businessId) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null) return null;
        QrisConfig cfg = readConfig(setting);
        if (cfg.getWebhookSecret() != null && !cfg.getWebhookSecret().isBlank()) {
            return cfg.getWebhookSecret();
        }
        String secret = generateSecret();
        cfg.setWebhookSecret(secret);
        setting.setSettings(mergeSettings(setting.getSettings(), cfg));
        settingRepository.save(setting);
        return secret;
    }

    public Long findBusinessIdByWebhookSecret(String secret) {
        if (secret == null || secret.isBlank()) return null;
        String trimmed = secret.trim();
        for (BusinessSetting bs : settingRepository.findAll()) {
            QrisConfig cfg = readConfig(bs);
            if (trimmed.equals(cfg.getWebhookSecret())) {
                return bs.getBusinessId();
            }
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && !value.isNull() ? value.asText() : null;
    }

    private static void putText(ObjectNode node, String field, String value) {
        if (value != null && !value.isBlank()) {
            node.put(field, value.trim());
        }
    }

    /* =========================================================
       Validasi & konversi QRIS
       ========================================================= */

    /**
     * Normalisasi ringan: buang baris baru/tab dan spasi di ujung, tetapi
     * pertahankan spasi di tengah karena bisa menjadi bagian nama merchant.
     */
    public String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r", "").replace("\n", "").replace("\t", "").trim();
    }

    /**
     * Validasi dasar string QRIS statis EMVCo.
     *
     * @return string yang sudah dinormalisasi
     * @throws IllegalArgumentException bila format tidak valid
     */
    public String validateStaticQris(String raw) {
        String value = normalize(raw);
        if (value.isEmpty()) {
            return "";
        }
        if (!value.startsWith("000201")) {
            throw new IllegalArgumentException("String QRIS harus diawali dengan \"000201\".");
        }
        if (!value.contains("5802ID")) {
            throw new IllegalArgumentException("String QRIS tidak mengandung kode negara \"5802ID\" (QRIS Indonesia).");
        }
        int crcIndex = value.lastIndexOf("6304");
        if (crcIndex < 0 || crcIndex + 8 != value.length()) {
            throw new IllegalArgumentException("String QRIS harus diakhiri tag CRC \"6304\" diikuti 4 karakter heksadesimal.");
        }
        String crc = value.substring(crcIndex + 4);
        if (!crc.matches("[0-9A-Fa-f]{4}")) {
            throw new IllegalArgumentException("Checksum CRC pada string QRIS tidak valid.");
        }
        // Pastikan struktur TLV dapat dibaca.
        parse(stripCrc(value));
        return value;
    }

    /**
     * Konversi QRIS statis menjadi QRIS dinamis dengan nominal tertentu.
     *
     * @param staticQris string QRIS statis dari DANA Bisnis / merchant
     * @param amount     nominal tagihan (dibulatkan ke rupiah bulat)
     * @return string QRIS dinamis lengkap dengan CRC baru
     */
    public String toDynamic(String staticQris, BigDecimal amount) {
        String normalized = validateStaticQris(staticQris);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("String QRIS statis belum diisi.");
        }
        long nominal = formatAmount(amount);

        String payload = stripCrc(normalized);
        List<Tlv> tags = parse(payload);
        boolean hasPoi = tags.stream().anyMatch(t -> "01".equals(t.tag));

        StringBuilder sb = new StringBuilder(payload.length() + 24);
        boolean amountInserted = false;

        for (Tlv tag : tags) {
            switch (tag.tag) {
                case "63" -> {
                    // CRC lama dibuang, dihitung ulang di akhir.
                }
                case "54" -> {
                    // Nominal lama dibuang, diganti nominal baru sebelum tag 58.
                }
                case "01" -> sb.append(tlv("01", "12"));
                case "58" -> {
                    if (!amountInserted) {
                        sb.append(tlv("54", Long.toString(nominal)));
                        amountInserted = true;
                    }
                    sb.append(tlv("58", tag.value));
                }
                case "00" -> {
                    sb.append(tlv("00", tag.value));
                    if (!hasPoi) {
                        // QRIS tanpa tag POI: sisipkan sebagai dinamis tepat setelah payload format.
                        sb.append(tlv("01", "12"));
                    }
                }
                default -> sb.append(tlv(tag.tag, tag.value));
            }
        }

        if (!amountInserted) {
            // Fallback bila tag 58 tidak ditemukan (seharusnya tidak terjadi pada QRIS valid).
            sb.append(tlv("54", Long.toString(nominal)));
        }

        sb.append("6304");
        sb.append(crc16(sb.toString()));
        return sb.toString();
    }

    /**
     * True bila CRC 4 digit terakhir cocok dengan perhitungan ulang.
     */
    public boolean hasValidCrc(String qris) {
        String value = normalize(qris);
        int crcIndex = value.lastIndexOf("6304");
        if (crcIndex < 0 || crcIndex + 8 != value.length()) {
            return false;
        }
        String expected = crc16(value.substring(0, crcIndex + 4));
        return expected.equalsIgnoreCase(value.substring(crcIndex + 4));
    }

    /**
     * CRC-16/CCITT-FALSE: polynomial 0x1021, init 0xFFFF, tanpa reflection, xorout 0x0000.
     */
    public String crc16(String data) {
        int crc = CRC_INIT;
        for (int i = 0; i < data.length(); i++) {
            crc ^= (data.charAt(i) & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ CRC_POLY) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format("%04X", crc);
    }

    private long formatAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Nominal QRIS harus lebih dari 0.");
        }
        BigDecimal rounded = amount.setScale(0, RoundingMode.HALF_UP);
        if (rounded.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Nominal QRIS harus lebih dari 0.");
        }
        return rounded.longValueExact();
    }

    private String stripCrc(String value) {
        int crcIndex = value.lastIndexOf("6304");
        if (crcIndex < 0) {
            throw new IllegalArgumentException("String QRIS tidak memiliki tag CRC \"6304\".");
        }
        return value.substring(0, crcIndex);
    }

    private List<Tlv> parse(String payload) {
        List<Tlv> tags = new ArrayList<>();
        int i = 0;
        while (i < payload.length()) {
            if (i + 4 > payload.length()) {
                throw new IllegalArgumentException("Struktur TLV QRIS tidak lengkap.");
            }
            String tag = payload.substring(i, i + 2);
            int length;
            try {
                length = Integer.parseInt(payload.substring(i + 2, i + 4));
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Panjang data TLV QRIS tidak valid pada tag " + tag + ".");
            }
            int start = i + 4;
            int end = start + length;
            if (end > payload.length()) {
                throw new IllegalArgumentException("Panjang data TLV QRIS melebihi isi string pada tag " + tag + ".");
            }
            tags.add(new Tlv(tag, payload.substring(start, end)));
            i = end;
        }
        return tags;
    }

    private String tlv(String tag, String value) {
        String safe = value != null ? value : "";
        if (safe.length() > 99) {
            throw new IllegalArgumentException("Nilai tag " + tag + " pada QRIS terlalu panjang.");
        }
        return tag + String.format("%02d", safe.length()) + safe;
    }

    private record Tlv(String tag, String value) {
    }
}
