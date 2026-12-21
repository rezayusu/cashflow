package com.cashflow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Konfigurasi global Payment Gateway Midtrans (diisi via Environment Variables / application.properties).
 */
@Component
@ConfigurationProperties(prefix = "cashflow.midtrans")
public class MidtransProperties {

    private static final String SANDBOX_SNAP_URL = "https://app.sandbox.midtrans.com/snap/v1/transactions";
    private static final String PRODUCTION_SNAP_URL = "https://app.midtrans.com/snap/v1/transactions";

    private static final String SANDBOX_SNAP_JS_URL = "https://app.sandbox.midtrans.com/snap/snap.js";
    private static final String PRODUCTION_SNAP_JS_URL = "https://app.midtrans.com/snap/snap.js";

    private static final String SANDBOX_API_BASE_URL = "https://api.sandbox.midtrans.com";
    private static final String PRODUCTION_API_BASE_URL = "https://api.midtrans.com";

    private boolean enabled = true;
    private boolean isProduction = false;
    private String serverKey = "";
    private String clientKey = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isProduction() {
        return isProduction;
    }

    public void setProduction(boolean production) {
        isProduction = production;
    }

    /** Alias setter untuk binding property {@code cashflow.midtrans.is-production}. */
    public void setIsProduction(boolean isProduction) {
        this.isProduction = isProduction;
    }

    public String getServerKey() {
        return serverKey;
    }

    public void setServerKey(String serverKey) {
        this.serverKey = serverKey != null ? serverKey.trim() : "";
    }

    public String getClientKey() {
        return clientKey;
    }

    public void setClientKey(String clientKey) {
        this.clientKey = clientKey != null ? clientKey.trim() : "";
    }

    /** True jika Midtrans diaktifkan dan Server Key + Client Key keduanya terisi. */
    public boolean isConfigured() {
        return enabled
                && serverKey != null && !serverKey.isBlank()
                && clientKey != null && !clientKey.isBlank();
    }

    public String getSnapApiUrl() {
        return isProduction ? PRODUCTION_SNAP_URL : SANDBOX_SNAP_URL;
    }

    public String getSnapJsUrl() {
        return isProduction ? PRODUCTION_SNAP_JS_URL : SANDBOX_SNAP_JS_URL;
    }

    public String getCoreApiBaseUrl() {
        return isProduction ? PRODUCTION_API_BASE_URL : SANDBOX_API_BASE_URL;
    }
}
