package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class PurchaseService {

    private final BusinessRepository businessRepository;
    private final UserRepository userRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final CashAccountRepository cashAccountRepository;
    private final PurchaseRepository purchaseRepository;
    private final PurchasePaymentRepository purchasePaymentRepository;
    private final CashMovementRepository cashMovementRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ActivityLogService activityLogService;

    public PurchaseService(BusinessRepository businessRepository,
                           UserRepository userRepository,
                           SupplierRepository supplierRepository,
                           ProductRepository productRepository,
                           CashAccountRepository cashAccountRepository,
                           PurchaseRepository purchaseRepository,
                           PurchasePaymentRepository purchasePaymentRepository,
                           CashMovementRepository cashMovementRepository,
                           StockMovementRepository stockMovementRepository,
                           ActivityLogService activityLogService) {
        this.businessRepository = businessRepository;
        this.userRepository = userRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.purchaseRepository = purchaseRepository;
        this.purchasePaymentRepository = purchasePaymentRepository;
        this.cashMovementRepository = cashMovementRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public Purchase createPurchase(Long businessId, Long userId, Long supplierId, LocalDate purchaseDate,
                                   Long productId, BigDecimal quantity, BigDecimal purchasePrice,
                                   boolean receiveNow, Long cashAccountId) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("Jumlah barang harus lebih dari 0.");
        }
        if (purchasePrice == null || purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Harga beli tidak valid.");
        }
        Supplier supplier = supplierRepository.findByIdAndBusinessId(supplierId, businessId)
                .orElseThrow(() -> new BusinessException("Supplier tidak ditemukan."));
        Product product = productRepository.findByIdAndBusinessIdForUpdate(productId, businessId)
                .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));

        Business business = businessRepository.getReferenceById(businessId);
        User user = userRepository.getReferenceById(userId);
        LocalDate pDate = purchaseDate != null ? purchaseDate : LocalDate.now();

        String prefix = "PO-" + pDate.format(DateTimeFormatter.BASIC_ISO_DATE) + "-";
        long seq = purchaseRepository.countByBusinessIdAndInvoiceNumberStartingWith(businessId, prefix) + 1;
        String invoiceNo = String.format("%s%04d", prefix, seq);

        BigDecimal subtotal = purchasePrice.multiply(quantity).setScale(2, RoundingMode.HALF_UP);

        Purchase purchase = new Purchase();
        purchase.setBusiness(business);
        purchase.setSupplier(supplier);
        purchase.setUser(user);
        purchase.setInvoiceNumber(invoiceNo);
        purchase.setTotal(subtotal);
        purchase.setStatus("DRAFT");
        purchase.setPurchaseDate(pDate);

        PurchaseItem item = new PurchaseItem();
        item.setPurchase(purchase);
        item.setProduct(product);
        item.setQuantity(quantity);
        item.setPurchasePrice(purchasePrice);
        item.setSubtotal(subtotal);
        purchase.getItems().add(item);

        purchase = purchaseRepository.saveAndFlush(purchase);

        if (receiveNow) {
            receivePurchase(businessId, userId, purchase.getId());
        }
        if (cashAccountId != null && subtotal.compareTo(BigDecimal.ZERO) > 0) {
            recordPayment(businessId, userId, purchase.getId(), cashAccountId, subtotal);
        }

        activityLogService.log(businessId, userId, "CREATE_PURCHASE",
                "Pembelian " + invoiceNo + " dari " + supplier.getName() + " total Rp " + subtotal.toPlainString());
        return purchase;
    }

    @Transactional
    public void receivePurchase(Long businessId, Long userId, Long purchaseId) {
        Purchase purchase = purchaseRepository.findDetailByIdAndBusinessId(purchaseId, businessId)
                .orElseThrow(() -> new BusinessException("Data pembelian tidak ditemukan."));
        if (!"DRAFT".equals(purchase.getStatus())) {
            throw new BusinessException("Hanya pembelian berstatus DRAFT yang dapat diterima.");
        }

        Business business = businessRepository.getReferenceById(businessId);
        User user = userRepository.getReferenceById(userId);

        for (PurchaseItem pi : purchase.getItems()) {
            Product product = productRepository.findByIdAndBusinessIdForUpdate(pi.getProduct().getId(), businessId)
                    .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));
            product.setStock(product.getStock().add(pi.getQuantity()));
            product.setPurchasePrice(pi.getPurchasePrice());
            productRepository.save(product);

            // Constraint: PURCHASE + IN + purchase_item_id NOT NULL + sale_item_id NULL
            StockMovement sm = new StockMovement();
            sm.setBusiness(business);
            sm.setProduct(product);
            sm.setUser(user);
            sm.setMovementType("PURCHASE");
            sm.setDirection("IN");
            sm.setQuantity(pi.getQuantity());
            sm.setPurchaseItem(pi);
            sm.setNotes("Penerimaan pembelian " + purchase.getInvoiceNumber());
            stockMovementRepository.save(sm);
        }

        purchase.setStatus("RECEIVED");
        purchaseRepository.save(purchase);
        activityLogService.log(businessId, userId, "RECEIVE_PURCHASE",
                "Barang diterima untuk pembelian " + purchase.getInvoiceNumber());
    }

    @Transactional
    public void recordPayment(Long businessId, Long userId, Long purchaseId, Long cashAccountId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("Nominal pembayaran harus lebih dari 0.");
        }
        Purchase purchase = purchaseRepository.findByIdAndBusinessId(purchaseId, businessId)
                .orElseThrow(() -> new BusinessException("Data pembelian tidak ditemukan."));
        CashAccount acc = cashAccountRepository.findByIdAndBusinessId(cashAccountId, businessId)
                .filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .orElseThrow(() -> new BusinessException("Akun kas tidak valid."));

        PurchasePayment pp = new PurchasePayment();
        pp.setPurchase(purchase);
        pp.setCashAccount(acc);
        pp.setAmount(amount);
        pp = purchasePaymentRepository.saveAndFlush(pp);

        CashMovement cm = new CashMovement();
        cm.setBusiness(businessRepository.getReferenceById(businessId));
        cm.setCashAccount(acc);
        cm.setDirection("OUT");
        cm.setAmount(amount);
        cm.setPurchasePayment(pp);
        cm.setDescription("Pembayaran pembelian " + purchase.getInvoiceNumber());
        cashMovementRepository.save(cm);

        activityLogService.log(businessId, userId, "PURCHASE_PAYMENT",
                "Bayar pembelian " + purchase.getInvoiceNumber() + " Rp " + amount.toPlainString());
    }
}
