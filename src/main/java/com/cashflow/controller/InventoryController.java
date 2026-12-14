package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.repository.ProductRepository;
import com.cashflow.repository.StockMovementRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ProductService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Controller
@RequestMapping("/inventory")
public class InventoryController {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ProductService productService;

    public InventoryController(ProductRepository productRepository,
                               StockMovementRepository stockMovementRepository,
                               ProductService productService) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.productService = productService;
    }

    @GetMapping
    public String index(@RequestParam(required = false) String q,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        String keyword = q != null ? q.trim() : "";
        String pattern = "%" + keyword.toLowerCase() + "%";
        Page<?> movementsPage = stockMovementRepository.searchByBusinessId(
                bizId, pattern, PageRequest.of(Math.max(page, 0), 20));

        StringBuilder extra = new StringBuilder();
        if (!keyword.isEmpty()) {
            extra.append("&q=").append(URLEncoder.encode(keyword, StandardCharsets.UTF_8));
        }

        model.addAttribute("products", productRepository.findActiveByBusinessIdWithCategory(bizId));
        model.addAttribute("lowStockProducts", productRepository.findLowStockProducts(bizId));
        model.addAttribute("movementsPage", movementsPage);
        model.addAttribute("movements", movementsPage.getContent());
        model.addAttribute("q", keyword);
        model.addAttribute("extraQuery", extra.toString());
        return "inventory/index";
    }

    @PostMapping("/adjust")
    public String adjust(@RequestParam Long productId,
                         @RequestParam String direction,
                         @RequestParam BigDecimal quantity,
                         @RequestParam(required = false) String notes,
                         RedirectAttributes ra) {
        try {
            productService.adjustStock(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    productId, direction, quantity, notes);
            ra.addFlashAttribute("successMessage", "Pergerakan stok berhasil dicatat.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/inventory";
    }
}
