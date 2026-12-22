package com.cashflow.service;

import com.cashflow.config.MidtransProperties;
import com.cashflow.dto.PosCheckoutRequest;
import com.cashflow.entity.Customer;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.CustomerRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Integrasi Payment Gateway Midtrans Snap:
 * <ul>
 *   <li>Membuat transaksi Snap (mengembalikan {@code snapToken} & {@code redirectUrl})</li>
 *   <li>Memverifikasi signature SHA-512 webhook notifikasi Midtrans</li>
 *   <li>Memeriksa status transaksi langsung ke Core API Midtrans ({@code /v2/{order_id}/status})</li>
 *   <li>Menyelesaikan checkout POS secara idempoten (anti double-checkout)</li>
 * </ul>
 */
@Service
public class MidtransService {

    private static final Logger log = LoggerFactory.getLogger(MidtransService.class);
    private static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");
    private static final DateTimeFormatter ORDER_TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final long SESSION_TTL_SECONDS = 1800; // 30 menit

    private final MidtransProperties properties;
    private final PosService posService;
    private final CustomerRepository customerRepository;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    private final Map<String, MidtransSession> sessions = new ConcurrentHashMap<>();

    public MidtransService(MidtransProperties properties,
                           PosService posService,
                           CustomerRepository customerRepository,
                           ObjectMapper objectMapper) {
        this.properties = properties;
        this.posService = posService;
        this.customerRepository = customerRepository;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public boolean isConfigured() {
        return properties.isConfigured();
    }

    public MidtransProperties getProperties() {
        return properties;
    }

    /**
     * Membuat sesi pembayaran Midtrans Snap dan meminta {@code snapToken} ke API Midtrans.
     */
    public Map<String, Object> createSnapTransaction(Long businessId, Long userId, PosCheckoutRequest request) {
        return createSnapTransaction(businessId, userId, request, null);
    }

    /**
     * Membuat sesi pembayaran Midtrans Snap dengan filter opsional {@code enabled_payments}
     * sesuai metode/bank yang dipilih kasir (mis. {@code qris}, {@code gopay}, {@code shopeepay},
     * {@code bca_va}, {@code bni_va}, {@code bri_va}, {@code echannel}, {@code permata_va}).
     */
    public Map<String, Object> createSnapTransaction(Long businessId, Long userId, PosCheckoutRequest request, String channel) {
        if (!properties.isConfigured()) {
            throw new BusinessException("Midtrans belum dikonfigurasi. Isi MIDTRANS_SERVER_KEY dan MIDTRANS_CLIENT_KEY terlebih dahulu.");
        }
        cleanupExpired();

        BigDecimal total = posService.calculateTotalForPreview(businessId, request);
        long grossAmount = total.setScale(0, RoundingMode.HALF_UP).longValueExact();
        if (grossAmount <= 0) {
            throw new BusinessException("Nominal transaksi Midtrans harus lebih dari Rp 0.");
        }

        String orderId = generateOrderId(businessId);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transaction_details", Map.of(
                "order_id", orderId,
                "gross_amount", grossAmount
        ));

        List<String> enabledPayments = resolveEnabledPayments(channel);
        if (!enabledPayments.isEmpty()) {
            body.put("enabled_payments", enabledPayments);
        }

        Map<String, Object> customerDetails = buildCustomerDetails(businessId, request.getCustomerId());
        if (!customerDetails.isEmpty()) {
            body.put("customer_details", customerDetails);
        }

        JsonNode snapResp = postSnapTransaction(body);
        String snapToken = snapResp.path("token").asText("");
        String redirectUrl = snapResp.path("redirect_url").asText("");
        if (snapToken.isBlank()) {
            throw new BusinessException("Midtrans tidak mengembalikan Snap token.");
        }

        log.info("Midtrans Snap token dibuat: orderId={}, grossAmount={}, channel={}, mode={}",
                orderId, grossAmount, channel != null ? channel : "all",
                properties.isProduction() ? "PRODUCTION" : "SANDBOX");

        MidtransSession session = new MidtransSession(orderId, businessId, userId, grossAmount, request, snapToken, redirectUrl);
        sessions.put(orderId, session);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("orderId", orderId);
        res.put("snapToken", snapToken);
        res.put("redirectUrl", redirectUrl);
        res.put("total", total);
        return res;
    }

    private static List<String> resolveEnabledPayments(String channel) {
        if (channel == null || channel.isBlank() || "all".equalsIgnoreCase(channel.trim())) {
            return List.of();
        }
        return switch (channel.trim().toLowerCase(Locale.ROOT)) {
            case "qris", "other_qris" -> List.of("other_qris");
            case "gopay" -> List.of("gopay");
            case "shopeepay" -> List.of("shopeepay");
            case "bca_va" -> List.of("bca_va");
            case "bni_va" -> List.of("bni_va");
            case "bri_va" -> List.of("bri_va");
            case "echannel", "mandiri_bill" -> List.of("echannel");
            case "permata_va" -> List.of("permata_va");
            default -> List.of();
        };
    }

    /**
     * Memeriksa status sesi pembayaran. Jika masih PENDING, melakukan pengecekan
     * langsung ke Midtrans Status API (berguna saat development lokal tanpa webhook publik
     * maupun untuk verifikasi server-side saat {@code onSuccess} Snap terpanggil).
     */
    public Map<String, Object> checkAndSyncStatus(String orderId, Long businessId) {
        cleanupExpired();
        MidtransSession session = getOwnedSession(orderId, businessId);
        if (session == null) {
            return Map.of("status", "EXPIRED");
        }
        if ("PAID".equals(session.status) && session.saleResult != null) {
            return paidResponse(session);
        }
        if (!"PENDING".equals(session.status)) {
            return Map.of("status", session.status);
        }

        // Cek status aktual ke Midtrans API
        JsonNode statusNode = fetchTransactionStatus(orderId);
        if (statusNode != null) {
            String txStatus = statusNode.path("transaction_status").asText("");
            String fraudStatus = statusNode.path("fraud_status").asText("");
            String paymentType = statusNode.path("payment_type").asText("");
            String transactionId = statusNode.path("transaction_id").asText("");
            applyGatewayStatus(session, txStatus, fraudStatus, paymentType, transactionId);
        }

        if ("PAID".equals(session.status) && session.saleResult != null) {
            return paidResponse(session);
        }
        return Map.of("status", session.status, "orderId", session.orderId);
    }

    /**
     * Membatalkan sesi lokal (misalnya saat kasir menutup popup sebelum membayar).
     */
    public void cancelLocalSession(String orderId, Long businessId) {
        MidtransSession session = getOwnedSession(orderId, businessId);
        if (session != null && "PENDING".equals(session.status)) {
            session.status = "CANCELLED";
        }
    }

    /**
     * Memproses webhook notifikasi HTTP dari Midtrans setelah memverifikasi {@code signature_key}.
     */
    public Map<String, Object> handleWebhookNotification(Map<String, Object> payload) {
        if (!properties.isConfigured()) {
            throw new BusinessException("Midtrans belum dikonfigurasi.");
        }
        if (payload == null) {
            throw new IllegalArgumentException("Payload notifikasi Midtrans kosong.");
        }

        String orderId = text(payload, "order_id");
        String statusCode = text(payload, "status_code");
        String grossAmount = text(payload, "gross_amount");
        String signatureKey = text(payload, "signature_key");
        String transactionStatus = text(payload, "transaction_status");
        String fraudStatus = text(payload, "fraud_status");
        String paymentType = text(payload, "payment_type");
        String transactionId = text(payload, "transaction_id");

        if (orderId == null || statusCode == null || grossAmount == null || signatureKey == null) {
            throw new IllegalArgumentException("Field wajib notifikasi Midtrans tidak lengkap.");
        }

        if (!verifySignature(orderId, statusCode, grossAmount, signatureKey)) {
            throw new SecurityException("Signature Midtrans tidak valid.");
        }

        cleanupExpired();
        MidtransSession session = sessions.get(orderId);
        if (session == null) {
            // Bisa terjadi jika test notification dari dashboard Midtrans atau sesi sudah selesai/kedaluwarsa
            log.info("Notifikasi Midtrans diterima untuk order_id={} (status={}), namun sesi tidak ditemukan di memori.",
                    orderId, transactionStatus);
            return Map.of("ok", true, "matched", false, "orderId", orderId, "status", String.valueOf(transactionStatus));
        }

        applyGatewayStatus(session, transactionStatus, fraudStatus, paymentType, transactionId);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ok", true);
        res.put("matched", true);
        res.put("orderId", orderId);
        res.put("status", session.status);
        if (session.saleResult != null) {
            res.put("sale", session.saleResult);
        }
        return res;
    }

    /**
     * Verifikasi signature webhook Midtrans:
     * {@code SHA-512(order_id + status_code + gross_amount + server_key)}
     */
    public boolean verifySignature(String orderId, String statusCode, String grossAmount, String signatureKey) {
        if (orderId == null || statusCode == null || grossAmount == null || signatureKey == null) {
            return false;
        }
        String serverKey = properties.getServerKey();
        if (serverKey == null || serverKey.isBlank()) {
            return false;
        }
        String expected = sha512Hex(orderId + statusCode + grossAmount + serverKey);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureKey.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Memetakan {@code payment_type} dari Midtrans ke {@code payment_method} valid di tabel {@code payments}.
     */
    public static String mapPaymentMethod(String midtransPaymentType, String fallbackMethod) {
        if (midtransPaymentType != null && !midtransPaymentType.isBlank()) {
            String pt = midtransPaymentType.trim().toLowerCase(Locale.ROOT);
            if (pt.equals("qris")) {
                return "QRIS";
            }
            if (pt.equals("gopay") || pt.equals("shopeepay") || pt.equals("dana") || pt.equals("ovo")) {
                return "EWALLET";
            }
            if (pt.equals("bank_transfer") || pt.equals("echannel") || pt.equals("permata") || pt.equals("bca_klikpay")) {
                return "BANK_TRANSFER";
            }
            if (pt.equals("credit_card") || pt.equals("cstore") || pt.equals("akulaku") || pt.equals("kredivo")) {
                return "OTHER";
            }
        }
        return (fallbackMethod != null && !fallbackMethod.isBlank()) ? fallbackMethod : "QRIS";
    }

    public static String sha512Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-512");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-512 tidak tersedia.", ex);
        }
    }

    /* =========================================================
       Internal helpers
       ========================================================= */

    private void applyGatewayStatus(MidtransSession session,
                                    String transactionStatus,
                                    String fraudStatus,
                                    String paymentType,
                                    String transactionId) {
        synchronized (session) {
            if ("PAID".equals(session.status) && session.saleResult != null) {
                return; // Idempoten: sudah pernah checkout
            }
            String tx = transactionStatus != null ? transactionStatus.trim().toLowerCase(Locale.ROOT) : "";
            String fraud = fraudStatus != null ? fraudStatus.trim().toLowerCase(Locale.ROOT) : "";

            boolean isPaid = "settlement".equals(tx)
                    || ("capture".equals(tx) && (fraud.isEmpty() || "accept".equals(fraud)));

            if (isPaid) {
                String resolvedMethod = mapPaymentMethod(paymentType, session.request.getPaymentMethod());
                session.request.setPaymentMethod(resolvedMethod);
                String ref = (transactionId != null && !transactionId.isBlank())
                        ? session.orderId + " / " + transactionId.trim()
                        : session.orderId;
                if (ref.length() > 100) {
                    ref = session.orderId;
                }
                session.request.setReferenceNumber(ref);

                Map<String, Object> saleResult = posService.checkout(session.businessId, session.userId, session.request);
                session.saleResult = saleResult;
                session.paymentMethodResolved = resolvedMethod;
                session.status = "PAID";
                log.info("Transaksi Midtrans LUNAS: orderId={}, saleId={}, method={}",
                        session.orderId, saleResult.get("saleId"), resolvedMethod);
            } else if ("expire".equals(tx)) {
                session.status = "EXPIRED";
            } else if ("cancel".equals(tx) || "deny".equals(tx) || "failure".equals(tx)) {
                session.status = "CANCELLED";
            }
        }
    }

    private JsonNode postSnapTransaction(Map<String, Object> body) {
        try {
            String json = objectMapper.writeValueAsString(body);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getSnapApiUrl()))
                    .timeout(Duration.ofSeconds(15))
                    .header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode root = objectMapper.readTree(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String errMsg = extractMidtransError(root, response.statusCode());
                log.warn("Midtrans Snap API error (HTTP {}): {}", response.statusCode(), errMsg);
                throw new BusinessException("Midtrans menolak permintaan pembayaran: " + errMsg);
            }
            return root;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Gagal menghubungi Midtrans Snap API: {}", ex.getMessage());
            throw new BusinessException("Gagal terhubung ke Midtrans. Periksa koneksi internet dan Server Key Midtrans.");
        }
    }

    private JsonNode fetchTransactionStatus(String orderId) {
        try {
            String url = properties.getCoreApiBaseUrl() + "/v2/" + orderId + "/status";
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
                    .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode node = objectMapper.readTree(response.body());
                // Midtrans dapat mengembalikan HTTP 200 dengan status_code "404" jika transaksi belum dipilih di Snap
                if ("404".equals(node.path("status_code").asText(""))) {
                    return null;
                }
                return node;
            }
            return null;
        } catch (Exception ex) {
            log.debug("Gagal cek status Midtrans untuk {}: {}", orderId, ex.getMessage());
            return null;
        }
    }

    private String basicAuthHeader() {
        String credentials = properties.getServerKey() + ":";
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, Object> buildCustomerDetails(Long businessId, Long customerId) {
        Map<String, Object> details = new LinkedHashMap<>();
        if (customerId == null) {
            details.put("first_name", "Pelanggan Umum");
            return details;
        }
        Customer customer = customerRepository.findByIdAndBusinessId(customerId, businessId).orElse(null);
        if (customer == null) {
            details.put("first_name", "Pelanggan Umum");
            return details;
        }
        if (customer.getName() != null && !customer.getName().isBlank()) {
            details.put("first_name", customer.getName().trim());
        }
        if (customer.getPhone() != null && !customer.getPhone().isBlank()) {
            details.put("phone", customer.getPhone().trim());
        }
        return details;
    }

    private String extractMidtransError(JsonNode root, int statusCode) {
        if (root != null) {
            JsonNode messages = root.get("error_messages");
            if (messages != null && messages.isArray() && !messages.isEmpty()) {
                List<String> list = new ArrayList<>();
                messages.forEach(m -> list.add(m.asText()));
                return String.join("; ", list);
            }
            String statusMsg = root.path("status_message").asText("");
            if (!statusMsg.isBlank()) {
                return statusMsg;
            }
        }
        return "HTTP " + statusCode;
    }

    private MidtransSession getOwnedSession(String orderId, Long businessId) {
        if (orderId == null || businessId == null) return null;
        MidtransSession s = sessions.get(orderId);
        if (s == null || !businessId.equals(s.businessId)) {
            return null;
        }
        return s;
    }

    private Map<String, Object> paidResponse(MidtransSession session) {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", "PAID");
        res.put("orderId", session.orderId);
        res.put("paymentMethod", session.paymentMethodResolved);
        res.put("sale", session.saleResult);
        return res;
    }

    private static String generateOrderId(Long businessId) {
        String ts = LocalDateTime.now(JAKARTA).format(ORDER_TS);
        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        return "CF-" + businessId + "-" + ts + "-" + rand;
    }

    private static String text(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private void cleanupExpired() {
        Instant cutoff = Instant.now().minusSeconds(SESSION_TTL_SECONDS);
        sessions.entrySet().removeIf(e -> e.getValue().createdAt.isBefore(cutoff));
    }

    /** Paket-private untuk keperluan unit test. */
    void registerSessionForTest(MidtransSession session) {
        sessions.put(session.orderId, session);
    }

    public static class MidtransSession {
        public final String orderId;
        public final Long businessId;
        public final Long userId;
        public final long grossAmount;
        public final PosCheckoutRequest request;
        public final String snapToken;
        public final String redirectUrl;
        public final Instant createdAt = Instant.now();
        public volatile String status = "PENDING";
        public volatile String paymentMethodResolved;
        public volatile Map<String, Object> saleResult;

        public MidtransSession(String orderId, Long businessId, Long userId, long grossAmount,
                               PosCheckoutRequest request, String snapToken, String redirectUrl) {
            this.orderId = orderId;
            this.businessId = businessId;
            this.userId = userId;
            this.grossAmount = grossAmount;
            this.request = request;
            this.snapToken = snapToken;
            this.redirectUrl = redirectUrl;
        }
    }
}
