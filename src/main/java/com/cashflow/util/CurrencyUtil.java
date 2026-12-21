package com.cashflow.util;

import java.util.Locale;
import java.util.Map;

/**
 * Pemetaan kode mata uang ISO (dari business_settings.currency) ke simbol tampilan.
 */
public final class CurrencyUtil {

    private static final Map<String, String> SYMBOLS = Map.ofEntries(
            Map.entry("IDR", "Rp"),
            Map.entry("MYR", "RM"),
            Map.entry("SGD", "S$"),
            Map.entry("THB", "฿"),
            Map.entry("PHP", "₱"),
            Map.entry("VND", "₫"),
            Map.entry("BND", "B$"),
            Map.entry("JPY", "¥"),
            Map.entry("KRW", "₩"),
            Map.entry("CNY", "¥"),
            Map.entry("SAR", "SAR"),
            Map.entry("AED", "AED"),
            Map.entry("USD", "$"),
            Map.entry("EUR", "€"),
            Map.entry("GBP", "£"),
            Map.entry("AUD", "A$")
    );

    private CurrencyUtil() {}

    public static String normalizeCode(String code) {
        if (code == null || code.isBlank()) return "IDR";
        return code.trim().toUpperCase(Locale.ROOT);
    }

    public static String symbolOf(String code) {
        String norm = normalizeCode(code);
        return SYMBOLS.getOrDefault(norm, norm);
    }
}
