package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ProductService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/categories")
public class CategoryController {

    private final ProductService productService;

    public CategoryController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public String index(Model model) {
        model.addAttribute("categories", productService.listCategories(SecurityUtil.currentBusinessId()));
        return "products/categories";
    }

    @PostMapping("/save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam String name,
                       @RequestParam(required = false) String description,
                       RedirectAttributes ra) {
        try {
            productService.saveCategory(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id, name, description);
            ra.addFlashAttribute("successMessage", id == null ? "Kategori berhasil ditambahkan." : "Kategori berhasil diperbarui.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/categories";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        try {
            productService.deleteCategory(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id);
            ra.addFlashAttribute("successMessage", "Kategori berhasil dihapus.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/categories";
    }
}
