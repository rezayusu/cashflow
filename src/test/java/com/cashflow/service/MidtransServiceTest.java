package com.cashflow.service;

import com.cashflow.config.MidtransProperties;
import com.cashflow.dto.PosCheckoutRequest;
import com.cashflow.repository.CustomerRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MidtransServiceTest {

    private MidtransProperties properties;
    private AtomicInteger checkoutCalls;
    private MidtransService service;

    @BeforeEach
    void setUp() {
        properties = new MidtransProperties();
        properties.setEnabled(true);
        properties.setProduction(false);
        properties.setServerKey("SB-Mid-server-TESTKEY123");
        properties.setClientKey("SB-Mid-client-TESTKEY123");

        checkoutCalls = new AtomicInteger(0);

        PosService stubPosService = new PosService(
                null, null, null, null, null, null, null, null, null, null, null
        ) {
            @Override
            public Map<String, Object> checkout(Long businessId, Long userId, PosCheckoutRequest req) {
                checkoutCalls.incrementAndGet();
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("saleId", 42L);
                res.put("invoiceNumber", "INV-20261221-0001");
                res.put("total", BigDecimal.valueOf(25000));
                res.put("paidAmount", BigDecimal.valueOf(25000));
                res.put("change", BigDecimal.ZERO);
                return res;
            }
        };

        CustomerRepository stubCustomerRepo = (CustomerRepository) Proxy.newProxyInstance(
                CustomerRepository.class.getClassLoader(),
                new Class<?>[]{CustomerRepository.class},
                (proxy, method, args) -> Optional.empty()
        );

        service = new MidtransService(properties, stubPosService, stubCustomerRepo, new ObjectMapper());
    }

    @Test
    void properties_resolvesSandboxAndProductionUrls_andConfigurationState() {
        assertTrue(properties.isConfigured());
        assertTrue(properties.getSnapApiUrl().contains("sandbox.midtrans.com"));
        assertTrue(properties.getSnapJsUrl().contains("sandbox.midtrans.com"));
        assertTrue(properties.getCoreApiBaseUrl().contains("api.sandbox.midtrans.com"));

        properties.setProduction(true);
        assertEquals("https://app.midtrans.com/snap/v1/transactions", properties.getSnapApiUrl());
        assertEquals("https://app.midtrans.com/snap/snap.js", properties.getSnapJsUrl());
        assertEquals("https://api.midtrans.com", properties.getCoreApiBaseUrl());

        properties.setServerKey("");
        assertFalse(properties.isConfigured());
    }

    @Test
    void verifySignature_validatesSha512Correctly() {
        String orderId = "CF-1-20261221104500-ABCDEF";
        String statusCode = "200";
        String grossAmount = "25000.00";
        String validSig = MidtransService.sha512Hex(orderId + statusCode + grossAmount + properties.getServerKey());

        assertTrue(service.verifySignature(orderId, statusCode, grossAmount, validSig));
        assertFalse(service.verifySignature(orderId, statusCode, grossAmount, validSig.replace('a', 'b') + "0"));
        assertFalse(service.verifySignature(orderId, statusCode, "99999.00", validSig));
    }

    @Test
    void mapPaymentMethod_mapsMidtransTypesToValidCashflowMethods() {
        assertEquals("QRIS", MidtransService.mapPaymentMethod("qris", "EWALLET"));
        assertEquals("EWALLET", MidtransService.mapPaymentMethod("gopay", "QRIS"));
        assertEquals("EWALLET", MidtransService.mapPaymentMethod("shopeepay", "QRIS"));
        assertEquals("BANK_TRANSFER", MidtransService.mapPaymentMethod("bank_transfer", "QRIS"));
        assertEquals("BANK_TRANSFER", MidtransService.mapPaymentMethod("echannel", "QRIS"));
        assertEquals("OTHER", MidtransService.mapPaymentMethod("credit_card", "QRIS"));
        assertEquals("QRIS", MidtransService.mapPaymentMethod(null, "QRIS"));
    }

    @Test
    void webhookSettlement_finalizesCheckoutIdempotently_andRejectsBadSignature() {
        String orderId = "CF-1-20261221104500-A1B2C3";
        PosCheckoutRequest req = new PosCheckoutRequest();
        req.setPaymentMethod("QRIS");
        req.setCashAccountId(3L);

        service.registerSessionForTest(new MidtransService.MidtransSession(
                orderId, 1L, 7L, 25000L, req, "snap-tok-1", "https://app.sandbox.midtrans.com/snap/v2/vtweb/snap-tok-1"
        ));

        String statusCode = "200";
        String grossAmount = "25000.00";
        String validSig = MidtransService.sha512Hex(orderId + statusCode + grossAmount + properties.getServerKey());

        // Signature palsu wajib ditolak
        Map<String, Object> badPayload = Map.of(
                "order_id", orderId,
                "status_code", statusCode,
                "gross_amount", grossAmount,
                "signature_key", "invalid-signature",
                "transaction_status", "settlement"
        );
        assertThrows(SecurityException.class, () -> service.handleWebhookNotification(badPayload));
        assertEquals(0, checkoutCalls.get());

        // Notifikasi settlement valid menyelesaikan checkout
        Map<String, Object> okPayload = new LinkedHashMap<>();
        okPayload.put("order_id", orderId);
        okPayload.put("status_code", statusCode);
        okPayload.put("gross_amount", grossAmount);
        okPayload.put("signature_key", validSig);
        okPayload.put("transaction_status", "settlement");
        okPayload.put("payment_type", "gopay");
        okPayload.put("transaction_id", "mid-tx-999");

        Map<String, Object> firstRes = service.handleWebhookNotification(okPayload);
        assertEquals("PAID", firstRes.get("status"));
        assertEquals(1, checkoutCalls.get());
        assertEquals("EWALLET", req.getPaymentMethod());
        assertTrue(req.getReferenceNumber().contains(orderId));

        // Notifikasi duplikat dari Midtrans tidak boleh melakukan double-checkout
        Map<String, Object> secondRes = service.handleWebhookNotification(okPayload);
        assertEquals("PAID", secondRes.get("status"));
        assertEquals(1, checkoutCalls.get());
    }

    @Test
    void webhookExpire_marksSessionExpiredWithoutCheckout() {
        String orderId = "CF-1-20261221104500-EXP001";
        PosCheckoutRequest req = new PosCheckoutRequest();
        req.setPaymentMethod("QRIS");
        service.registerSessionForTest(new MidtransService.MidtransSession(
                orderId, 1L, 7L, 10000L, req, "snap-tok-2", "https://example.com"
        ));

        String statusCode = "202";
        String grossAmount = "10000.00";
        String validSig = MidtransService.sha512Hex(orderId + statusCode + grossAmount + properties.getServerKey());

        Map<String, Object> res = service.handleWebhookNotification(Map.of(
                "order_id", orderId,
                "status_code", statusCode,
                "gross_amount", grossAmount,
                "signature_key", validSig,
                "transaction_status", "expire"
        ));

        assertEquals("EXPIRED", res.get("status"));
        assertEquals(0, checkoutCalls.get());
    }
}
