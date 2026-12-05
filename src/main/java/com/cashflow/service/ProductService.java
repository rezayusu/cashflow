package com.cashflow.service;

import com.cashflow.entity.*;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final BusinessRepository businessRepository;
    private final UserRepository userRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ActivityLogService activityLogService;

    public ProductService(ProductRepository productRepository,
                          CategoryRepository categoryRepository,
                          BusinessRepository businessRepository,
                          UserRepository userRepository,
                          StockMovementRepository stockMovementRepository,
                          ActivityLogService activityLogService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.businessRepository = businessRepository;
        this.userRepository = userRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.activityLogService = activityLogService;
    }

    @Transactional(readOnly = true)
    public List<Category> listCategories(Long businessId) {
        return categoryRepository.findByBusinessIdOrderByNameAsc(businessId);
    }

    @Transactional
    public Category saveCategory(Long businessId, Long userId, Long id, String name, String description) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) throw new BusinessException("Nama kategori wajib diisi.");

        Category cat;
        if (id != null) {
            cat = categoryRepository.findByIdAndBusinessId(id, businessId)
                    .orElseThrow(() -> new BusinessException("Kategori tidak ditemukan."));
            if (categoryRepository.existsByBusinessIdAndNameIgnoreCaseAndIdNot(businessId, cleanName, id)) {
                throw new BusinessException("Nama kategori sudah ada.");
            }
        } else {
            if (categoryRepository.existsByBusinessIdAndNameIgnoreCase(businessId, cleanName)) {
                throw new BusinessException("Nama kategori sudah ada.");
            }
            cat = new Category();
            cat.setBusiness(businessRepository.getReferenceById(businessId));
        }
        cat.setName(cleanName);
        cat.setDescription(description != null ? description.trim() : null);
        cat = categoryRepository.save(cat);
        activityLogService.log(businessId, userId, id == null ? "CREATE_CATEGORY" : "UPDATE_CATEGORY",
                "Kategori: " + cat.getName());
        return cat;
    }

    @Transactional
    public void deleteCategory(Long businessId, Long userId, Long id) {
        Category cat = categoryRepository.findByIdAndBusinessId(id, businessId)
                .orElseThrow(() -> new BusinessException("Kategori tidak ditemukan."));
        try {
            categoryRepository.delete(cat);
            categoryRepository.flush();
            activityLogService.log(businessId, userId, "DELETE_CATEGORY", "Hapus kategori: " + cat.getName());
        } catch (Exception e) {
            throw new BusinessException("Kategori tidak dapat dihapus karena masih digunakan oleh produk.");
        }
    }

    @Transactional(readOnly = true)
    public List<Product> listProducts(Long businessId) {
        return productRepository.findAllByBusinessIdWithCategory(businessId);
    }

    @Transactional(readOnly = true)
    public List<Product> listActiveProducts(Long businessId) {
        return productRepository.findActiveByBusinessIdWithCategory(businessId);
    }

    @Transactional
    public Product saveProduct(Long businessId, Long userId, Long id, Long categoryId, String sku, String name,
                               BigDecimal purchasePrice, BigDecimal sellingPrice, BigDecimal stock,
                               BigDecimal minimumStock, String unit) {
        String cleanSku = sku == null ? "" : sku.trim().toUpperCase();
        String cleanName = name == null ? "" : name.trim();
        if (cleanSku.isEmpty() || cleanName.isEmpty()) {
            throw new BusinessException("SKU dan Nama Produk wajib diisi.");
        }
        if (sellingPrice == null || sellingPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Harga jual tidak boleh negatif.");
        }
        BigDecimal cost = purchasePrice != null && purchasePrice.compareTo(BigDecimal.ZERO) >= 0 ? purchasePrice : BigDecimal.ZERO;
        BigDecimal minStock = minimumStock != null && minimumStock.compareTo(BigDecimal.ZERO) >= 0 ? minimumStock : BigDecimal.ZERO;
        BigDecimal initialStock = stock != null && stock.compareTo(BigDecimal.ZERO) >= 0 ? stock : BigDecimal.ZERO;

        Category category = null;
        if (categoryId != null) {
            category = categoryRepository.findByIdAndBusinessId(categoryId, businessId)
                    .orElseThrow(() -> new BusinessException("Kategori tidak ditemukan."));
        }

        Product product;
        boolean isNew = (id == null);
        if (isNew) {
            if (productRepository.existsByBusinessIdAndSkuIgnoreCase(businessId, cleanSku)) {
                throw new BusinessException("SKU '" + cleanSku + "' sudah digunakan produk lain.");
            }
            product = new Product();
            product.setBusiness(businessRepository.getReferenceById(businessId));
            product.setStock(initialStock);
            product.setIsActive(true);
        } else {
            product = productRepository.findByIdAndBusinessId(id, businessId)
                    .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));
            if (productRepository.existsByBusinessIdAndSkuIgnoreCaseAndIdNot(businessId, cleanSku, id)) {
                throw new BusinessException("SKU '" + cleanSku + "' sudah digunakan produk lain.");
            }
        }

        product.setCategory(category);
        product.setSku(cleanSku);
        product.setName(cleanName);
        product.setPurchasePrice(cost);
        product.setSellingPrice(sellingPrice);
        product.setMinimumStock(minStock);
        product.setUnit(unit != null && !unit.isBlank() ? unit.trim() : "pcs");
        product = productRepository.save(product);

        if (isNew && initialStock.compareTo(BigDecimal.ZERO) > 0) {
            StockMovement sm = new StockMovement();
            sm.setBusiness(businessRepository.getReferenceById(businessId));
            sm.setProduct(product);
            sm.setUser(userRepository.getReferenceById(userId));
            sm.setMovementType("ADJUSTMENT");
            sm.setDirection("IN");
            sm.setQuantity(initialStock);
            sm.setNotes("Stok awal produk");
            stockMovementRepository.save(sm);
        }

        activityLogService.log(businessId, userId, isNew ? "CREATE_PRODUCT" : "UPDATE_PRODUCT",
                "Produk: " + product.getName() + " (" + product.getSku() + ")");
        return product;
    }

    @Transactional
    public void toggleActive(Long businessId, Long userId, Long id) {
        Product product = productRepository.findByIdAndBusinessId(id, businessId)
                .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));
        boolean next = !Boolean.TRUE.equals(product.getIsActive());
        product.setIsActive(next);
        productRepository.save(product);
        activityLogService.log(businessId, userId, next ? "ACTIVATE_PRODUCT" : "DEACTIVATE_PRODUCT",
                (next ? "Aktifkan" : "Nonaktifkan") + " produk: " + product.getName());
    }

    @Transactional
    public void adjustStock(Long businessId, Long userId, Long productId, String direction, BigDecimal quantity, String notes) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("Jumlah stok harus lebih dari 0.");
        }
        String dir = "OUT".equalsIgnoreCase(direction) ? "OUT" : "IN";
        Product product = productRepository.findByIdAndBusinessIdForUpdate(productId, businessId)
                .orElseThrow(() -> new BusinessException("Produk tidak ditemukan."));

        BigDecimal current = product.getStock() != null ? product.getStock() : BigDecimal.ZERO;
        BigDecimal updated = "IN".equals(dir) ? current.add(quantity) : current.subtract(quantity);
        if (updated.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Stok tidak mencukupi. Stok saat ini: " + current.stripTrailingZeros().toPlainString());
        }
        product.setStock(updated);
        productRepository.save(product);

        StockMovement sm = new StockMovement();
        sm.setBusiness(businessRepository.getReferenceById(businessId));
        sm.setProduct(product);
        sm.setUser(userRepository.getReferenceById(userId));
        sm.setMovementType("ADJUSTMENT");
        sm.setDirection(dir);
        sm.setQuantity(quantity);
        sm.setNotes(notes != null && !notes.isBlank() ? notes.trim() : ("IN".equals(dir) ? "Stok masuk manual" : "Stok keluar manual"));
        stockMovementRepository.save(sm);

        activityLogService.log(businessId, userId, "STOCK_" + dir,
                "Penyesuaian stok " + dir + " " + quantity.stripTrailingZeros().toPlainString() + " " + product.getUnit() + " untuk " + product.getName());
    }
}
