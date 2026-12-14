package com.cashflow.service;

import com.cashflow.dto.PosCheckoutRequest;
import com.cashflow.entity.*;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class PosService {

    private static final Set<String> VALID_METHODS = Set.of("CASH", "BANK_TRANSFER", "QRIS", "EWALLET", "OTHER");
    private static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository settingRepository;
    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final CashAccountRepository cashAccountRepository;
    private final SaleRepository saleRepository;
    private final PaymentRepository paymentRepository;
    private final CashMovementRepository cashMovementRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ActivityLogService activityLogService;

    public PosService(BusinessRepository businessRepository,
                      BusinessSettingRepository settingRepository,
                      UserRepository userRepository,
                      CustomerRepository customerRepository,
                      ProductRepository productRepository,
                      CashAccountRepository cashAccountRepository,
                      SaleRepository saleRepository,
                      PaymentRepository paymentRepository,
                      CashMovementRepository cashMovementRepository,
                      StockMovementRepository stockMovementRepository,
                      ActivityLogService activityLogService) {
        this.businessRepository = businessRepository;
        this.settingRepository = settingRepository;
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.saleRepository = saleRepository;
        this.paymentRepository = paymentRepository;
        this.cashMovementRepository = cashMovementRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public Map<String, Object> checkout(Long businessId, Long userId, PosCheckoutRequest req) {
        if (req.getItems() == null || req.getItems().isEmpty()) {
            throw new BusinessException("Keranjang belanja masih kosong.");
        }

        String method = req.getPaymentMethod() != null ? req.getPaymentMethod().trim().toUpperCase() : "CASH";
        if (!VALID_METHODS.contains(method)) {
            throw new BusinessException("Metode pembayaran tidak valid.");
        }

        CashAccount cashAccount = cashAccountRepository.findByIdAndBusinessId(req.getCashAccountId(), businessId)
                .filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .orElseThrow(() -> new BusinessException("Akun kas/rekening penerima tidak valid."));

        Customer customer = null;
        if (req.getCustomerId() != null) {
            customer = customerRepository.findByIdAndBusinessId(req.getCustomerId(), businessId)
                    .orElseThrow(() -> new BusinessException("Pelanggan tidak ditemukan."));
        }

        // Gabungkan item dengan productId yang sama agar locking rapi
        Map<Long, BigDecimal> qtyByProduct = new LinkedHashMap<>();
        for (PosCheckoutRequest.Item item : req.getItems()) {
            if (item.getProductId() == null || item.getQuantity() == null || item.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("Produk atau kuantitas tidak valid.");
            }
            qtyByProduct.merge(item.getProductId(), item.getQuantity(), BigDecimal::add);
        }

        Business business = businessRepository.getReferenceById(businessId);
        User user = userRepository.getReferenceById(userId);
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);

        // Lock setiap produk & hitung subtotal dari harga database (JANGAN percaya harga frontend!)
        List<SaleItem> saleItems = new ArrayList<>();
        List<Product> lockedProducts = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;

        for (Map.Entry<Long, BigDecimal> entry : qtyByProduct.entrySet()) {
            Product product = productRepository.findByIdAndBusinessIdForUpdate(entry.getKey(), businessId)
                    .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));
            if (!Boolean.TRUE.equals(product.getIsActive())) {
                throw new BusinessException("Produk '" + product.getName() + "' sedang nonaktif.");
            }
            BigDecimal qty = entry.getValue();
            BigDecimal currentStock = product.getStock() != null ? product.getStock() : BigDecimal.ZERO;
            if (currentStock.compareTo(qty) < 0) {
                throw new BusinessException("Stok '" + product.getName() + "' tidak mencukupi (tersedia: "
                        + currentStock.stripTrailingZeros().toPlainString() + " " + product.getUnit() + ").");
            }

            BigDecimal itemSubtotal = product.getSellingPrice().multiply(qty).setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(itemSubtotal);

            SaleItem si = new SaleItem();
            si.setProduct(product);
            si.setProductName(product.getName());
            si.setQuantity(qty);
            si.setPrice(product.getSellingPrice());
            si.setCostPrice(product.getPurchasePrice() != null ? product.getPurchasePrice() : BigDecimal.ZERO);
            si.setSubtotal(itemSubtotal);
            saleItems.add(si);

            product.setStock(currentStock.subtract(qty));
            lockedProducts.add(product);
        }

        BigDecimal discount = req.getDiscount() != null && req.getDiscount().compareTo(BigDecimal.ZERO) > 0
                ? req.getDiscount().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        if (discount.compareTo(subtotal) > 0) {
            throw new BusinessException("Diskon tidak boleh melebihi subtotal.");
        }

        BigDecimal afterDiscount = subtotal.subtract(discount);
        BigDecimal tax = BigDecimal.ZERO;
        if (setting != null && Boolean.TRUE.equals(setting.getTaxEnabled())
                && setting.getTaxRate() != null && setting.getTaxRate().compareTo(BigDecimal.ZERO) > 0) {
            tax = afterDiscount.multiply(setting.getTaxRate())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }

        BigDecimal total = afterDiscount.add(tax).setScale(2, RoundingMode.HALF_UP);
        BigDecimal paidAmount = "CASH".equals(method)
                ? (req.getPaidAmount() != null ? req.getPaidAmount().setScale(2, RoundingMode.HALF_UP) : total)
                : total;
        if (paidAmount.compareTo(total) < 0) {
            throw new BusinessException("Nominal pembayaran kurang dari total transaksi (Rp " + total.toPlainString() + ").");
        }
        BigDecimal change = "CASH".equals(method) ? paidAmount.subtract(total) : BigDecimal.ZERO;

        // Buat nomor invoice unik per usaha
        String prefix = "INV-" + LocalDate.now(JAKARTA).format(DateTimeFormatter.BASIC_ISO_DATE) + "-";
        long seq = saleRepository.countByBusinessIdAndInvoiceNumberStartingWith(businessId, prefix) + 1;
        String invoiceNumber = String.format("%s%04d", prefix, seq);

        Sale sale = new Sale();
        sale.setBusiness(business);
        sale.setUser(user);
        sale.setCustomer(customer);
        sale.setInvoiceNumber(invoiceNumber);
        sale.setSubtotal(subtotal);
        sale.setDiscount(discount);
        sale.setTax(tax);
        sale.setTotal(total);
        sale.setStatus("COMPLETED");
        for (SaleItem si : saleItems) {
            si.setSale(sale);
            sale.getItems().add(si);
        }

        productRepository.saveAll(lockedProducts);
        sale = saleRepository.saveAndFlush(sale);

        // Catat stock_movements (constraint: SALE + OUT + sale_item_id NOT NULL + purchase_item_id NULL)
        for (SaleItem si : sale.getItems()) {
            StockMovement sm = new StockMovement();
            sm.setBusiness(business);
            sm.setProduct(si.getProduct());
            sm.setUser(user);
            sm.setMovementType("SALE");
            sm.setDirection("OUT");
            sm.setQuantity(si.getQuantity());
            sm.setSaleItem(si);
            sm.setNotes("Penjualan " + invoiceNumber);
            stockMovementRepository.save(sm);
        }

        // Catat payment (sebesar total yang dibayar ke kas usaha)
        Payment payment = new Payment();
        payment.setSale(sale);
        payment.setCashAccount(cashAccount);
        payment.setPaymentMethod(method);
        payment.setAmount(total);
        payment.setReferenceNumber(req.getReferenceNumber() != null && !req.getReferenceNumber().isBlank()
                ? req.getReferenceNumber().trim() : null);
        payment = paymentRepository.saveAndFlush(payment);

        // Catat cash_movement (constraint: num_nonnulls(payment_id, expense_id, income_id, purchase_payment_id) = 1)
        if (total.compareTo(BigDecimal.ZERO) > 0) {
            CashMovement cm = new CashMovement();
            cm.setBusiness(business);
            cm.setCashAccount(cashAccount);
            cm.setDirection("IN");
            cm.setAmount(total);
            cm.setPayment(payment);
            cm.setDescription("Penjualan POS " + invoiceNumber + " (" + method + ")");
            cashMovementRepository.save(cm);
        }

        activityLogService.log(businessId, userId, "POS_SALE",
                "Transaksi " + invoiceNumber + " total Rp " + total.toPlainString() + " (" + method + ")");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("saleId", sale.getId());
        result.put("invoiceNumber", invoiceNumber);
        result.put("total", total);
        result.put("paidAmount", paidAmount);
        result.put("change", change);
        return result;
    }

    /**
     * Hitung total transaksi dari harga produk di database tanpa mengunci stok.
     * Dipakai oleh preview QRIS agar nominal yang ditampilkan tidak bisa
     * dimanipulasi dari sisi klien.
     */
    @Transactional(readOnly = true)
    public BigDecimal calculateTotalForPreview(Long businessId, PosCheckoutRequest req) {
        if (req == null || req.getItems() == null || req.getItems().isEmpty()) {
            throw new BusinessException("Keranjang belanja masih kosong.");
        }

        Map<Long, BigDecimal> qtyByProduct = new LinkedHashMap<>();
        for (PosCheckoutRequest.Item item : req.getItems()) {
            if (item.getProductId() == null || item.getQuantity() == null
                    || item.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("Produk atau kuantitas tidak valid.");
            }
            qtyByProduct.merge(item.getProductId(), item.getQuantity(), BigDecimal::add);
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<Long, BigDecimal> entry : qtyByProduct.entrySet()) {
            Product product = productRepository.findByIdAndBusinessId(entry.getKey(), businessId)
                    .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));
            if (!Boolean.TRUE.equals(product.getIsActive())) {
                throw new BusinessException("Produk '" + product.getName() + "' sedang nonaktif.");
            }
            BigDecimal qty = entry.getValue();
            BigDecimal stock = product.getStock() != null ? product.getStock() : BigDecimal.ZERO;
            if (stock.compareTo(qty) < 0) {
                throw new BusinessException("Stok '" + product.getName() + "' tidak mencukupi (tersedia: "
                        + stock.stripTrailingZeros().toPlainString() + " " + product.getUnit() + ").");
            }
            subtotal = subtotal.add(product.getSellingPrice().multiply(qty));
        }
        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);

        BigDecimal discount = req.getDiscount() != null && req.getDiscount().compareTo(BigDecimal.ZERO) > 0
                ? req.getDiscount().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        if (discount.compareTo(subtotal) > 0) {
            throw new BusinessException("Diskon tidak boleh melebihi subtotal.");
        }

        BigDecimal afterDiscount = subtotal.subtract(discount);
        BigDecimal tax = BigDecimal.ZERO;
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting != null && Boolean.TRUE.equals(setting.getTaxEnabled())
                && setting.getTaxRate() != null && setting.getTaxRate().compareTo(BigDecimal.ZERO) > 0) {
            tax = afterDiscount.multiply(setting.getTaxRate())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        return afterDiscount.add(tax).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    public void cancelSale(Long businessId, Long userId, Long saleId) {
        Sale sale = saleRepository.findDetailByIdAndBusinessId(saleId, businessId)
                .orElseThrow(() -> new BusinessException("Transaksi tidak ditemukan."));
        if (!"COMPLETED".equals(sale.getStatus())) {
            throw new BusinessException("Transaksi ini sudah dibatalkan sebelumnya.");
        }

        Business business = businessRepository.getReferenceById(businessId);
        User user = userRepository.getReferenceById(userId);

        // 1. Kembalikan stok + catat stock_movement RETURN IN (sale_item_id NULL sesuai CHECK constraint)
        for (SaleItem si : sale.getItems()) {
            Product product = productRepository.findByIdAndBusinessIdForUpdate(si.getProduct().getId(), businessId)
                    .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));
            product.setStock(product.getStock().add(si.getQuantity()));
            productRepository.save(product);

            StockMovement sm = new StockMovement();
            sm.setBusiness(business);
            sm.setProduct(product);
            sm.setUser(user);
            sm.setMovementType("RETURN");
            sm.setDirection("IN");
            sm.setQuantity(si.getQuantity());
            sm.setNotes("Pembatalan transaksi " + sale.getInvoiceNumber());
            stockMovementRepository.save(sm);
        }

        // 2. Pembalikan kas untuk setiap pembayaran pada transaksi ini
        List<Payment> payments = paymentRepository.findBySaleIdWithAccount(sale.getId());
        for (Payment p : payments) {
            if (p.getAmount().compareTo(BigDecimal.ZERO) > 0) {
                CashMovement reversal = new CashMovement();
                reversal.setBusiness(business);
                reversal.setCashAccount(p.getCashAccount());
                reversal.setDirection("OUT");
                reversal.setAmount(p.getAmount());
                reversal.setPayment(p);
                reversal.setDescription("Pembatalan / pengembalian dana " + sale.getInvoiceNumber());
                cashMovementRepository.save(reversal);
            }
        }

        sale.setStatus("CANCELLED");
        saleRepository.save(sale);

        activityLogService.log(businessId, userId, "CANCEL_SALE",
                "Membatalkan transaksi " + sale.getInvoiceNumber() + " (stok dan kas dikembalikan)");
    }
}
