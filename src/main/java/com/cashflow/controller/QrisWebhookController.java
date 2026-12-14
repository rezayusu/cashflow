package com.cashflow.controller;

import com.cashflow.service.QrisPaymentSessionService;
import com.cashflow.service.QrisService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Endpoint webhook untuk deteksi otomatis pembayaran QRIS masuk
 * (dapat dihubungkan ke MacroDroid/Tasker pembaca notifikasi DANA Bisnis
 * maupun Payment Gateway).
 */
@RestController
@RequestMapping("/api/qris")
public class QrisWebhookController {

    private final QrisService qrisService;
    private final QrisPaymentSessionService sessionService;

    public QrisWebhookController(QrisService qrisService, QrisPaymentSessionService sessionService) {
        this.qrisService = qrisService;
        this.sessionService = sessionService;
    }

    @PostMapping("/notify")
    public ResponseEntity<?> notifyPayment(
            @RequestHeader(value = "X-Webhook-Secret", required = false) String headerSecret,
            @RequestParam(value = "secret", required = false) String paramSecret,
            @RequestParam(value = "amount", required = false) Long paramAmount,
            @RequestParam(value = "text", required = false) String paramText,
            @RequestParam(value = "ref", required = false) String paramRef,
            @RequestBody(required = false) Map<String, Object> body) {

        String secret = firstNonBlank(headerSecret, paramSecret, bodyText(body, "secret"));
        Long businessId = qrisService.findBusinessIdByWebhookSecret(secret);
        if (businessId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Webhook secret tidak valid."));
        }

        Long amount = paramAmount;
        if (amount == null && body != null && body.get("amount") != null) {
            try {
                amount = Math.round(Double.parseDouble(String.valueOf(body.get("amount"))));
            } catch (NumberFormatException ignored) {}
        }
        if (amount == null) {
            String text = firstNonBlank(paramText, bodyText(body, "text"), bodyText(body, "message"));
            amount = sessionService.extractAmountFromText(text);
        }

        String ref = firstNonBlank(paramRef, bodyText(body, "referenceNumber"), bodyText(body, "ref"));
        try {
            Map<String, Object> result = sessionService.matchAndConfirm(businessId, amount, ref);
            return ResponseEntity.ok(result);
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("matched", false, "error", ex.getMessage()));
        }
    }

    private static String bodyText(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) return null;
        return String.valueOf(body.get(key));
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return null;
    }
}
