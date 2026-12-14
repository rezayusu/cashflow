package com.cashflow.dto;

/**
 * Konfigurasi pembayaran QRIS / E-Wallet milik satu usaha.
 * Disimpan sebagai objek {@code qris} di dalam JSONB {@code business_settings.settings}.
 */
public class QrisConfig {

    private String staticQris;
    private String imagePath;
    private String ewalletName;
    private String ewalletNumber;
    private String ewalletOwner;
    private Long cashAccountId;
    private String webhookSecret;

    public QrisConfig() {
    }

    public QrisConfig(String staticQris, String imagePath, String ewalletName,
                      String ewalletNumber, String ewalletOwner, Long cashAccountId) {
        this.staticQris = staticQris;
        this.imagePath = imagePath;
        this.ewalletName = ewalletName;
        this.ewalletNumber = ewalletNumber;
        this.ewalletOwner = ewalletOwner;
        this.cashAccountId = cashAccountId;
    }

    public String getStaticQris() { return staticQris; }
    public void setStaticQris(String staticQris) { this.staticQris = staticQris; }

    public String getImagePath() { return imagePath; }
    public void setImagePath(String imagePath) { this.imagePath = imagePath; }

    public String getEwalletName() { return ewalletName; }
    public void setEwalletName(String ewalletName) { this.ewalletName = ewalletName; }

    public String getEwalletNumber() { return ewalletNumber; }
    public void setEwalletNumber(String ewalletNumber) { this.ewalletNumber = ewalletNumber; }

    public String getEwalletOwner() { return ewalletOwner; }
    public void setEwalletOwner(String ewalletOwner) { this.ewalletOwner = ewalletOwner; }

    public Long getCashAccountId() { return cashAccountId; }
    public void setCashAccountId(Long cashAccountId) { this.cashAccountId = cashAccountId; }

    public String getWebhookSecret() { return webhookSecret; }
    public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }

    public boolean hasStaticQris() {
        return staticQris != null && !staticQris.isBlank();
    }

    public boolean hasImage() {
        return imagePath != null && !imagePath.isBlank();
    }

    /** True bila minimal ada satu cara menampilkan QR (string atau gambar). */
    public boolean isPayable() {
        return hasStaticQris() || hasImage();
    }
}
