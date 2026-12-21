package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.service.MidtransService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Endpoint HTTP Notification (Webhook) resmi dari Midtrans.
 * URL yang didaftarkan di Dashboard Midtrans (Settings -> Configuration -> Payment Notification URL):
 * {@code https://<domain-anda>/api/midtrans/notification}
 */
@RestController
@RequestMapping("/api/midtrans")
public class MidtransWebhookController {

    private static final Logger log = LoggerFactory.getLogger(MidtransWebhookController.class);

    private final MidtransService midtransService;

    public MidtransWebhookController(MidtransService midtransService) {
        this.midtransService = midtransService;
    }

    @PostMapping("/notification")
    public ResponseEntity<?> handleNotification(@RequestBody(required = false) Map<String, Object> payload) {
        try {
            Map<String, Object> result = midtransService.handleWebhookNotification(payload);
            return ResponseEntity.ok(result);
        } catch (SecurityException ex) {
            log.warn("Webhook Midtrans ditolak (signature tidak valid): {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("ok", false, "error", ex.getMessage()));
        } catch (IllegalArgumentException | BusinessException ex) {
            log.warn("Webhook Midtrans tidak valid: {}", ex.getMessage());
            return ResponseEntity.badRequest()
                    .body(Map.of("ok", false, "error", ex.getMessage()));
        } catch (Exception ex) {
            log.error("Kesalahan internal saat memproses webhook Midtrans: {}", ex.getMessage(), ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("ok", false, "error", "Gagal memproses notifikasi Midtrans."));
        }
    }
}
