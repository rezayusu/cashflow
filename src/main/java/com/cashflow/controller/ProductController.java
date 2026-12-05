package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ProductService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

@Controller
@RequestMapping("/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        model.addAttribute("products", productService.listProducts(bizId));
        model.addAttribute("categories", productService.listCategories(bizId));
        return "products/index";
    }

    @PostMapping("/save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam(required = false) Long categoryId,
                       @RequestParam String sku,
                       @RequestParam String name,
                       @RequestParam(defaultValue = "0") BigDecimal purchasePrice,
                       @RequestParam BigDecimal sellingPrice,
                       @RequestParam(defaultValue = "0") BigDecimal stock,
                       @RequestParam(defaultValue = "0") BigDecimal minimumStock,
                       @RequestParam(defaultValue = "pcs") String unit,
                       RedirectAttributes ra) {
        try {
            productService.saveProduct(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    id, categoryId, sku, name, purchasePrice, sellingPrice, stock, minimumStock, unit);
            ra.addFlashAttribute("successMessage", id == null ? "Produk berhasil ditambahkan." : "Produk berhasil diperbarui.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/products";
    }

    @PostMapping("/{id}/toggle")
    public String toggle(@PathVariable Long id, RedirectAttributes ra) {
        try {
            productService.toggleActive(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id);
            ra.addFlashAttribute("successMessage", "Status produk berhasil diubah.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/products";
    }
}
