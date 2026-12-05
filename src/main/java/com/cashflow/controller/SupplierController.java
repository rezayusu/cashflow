package com.cashflow.controller;

import com.cashflow.entity.Supplier;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.PurchaseRepository;
import com.cashflow.repository.SupplierRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ActivityLogService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/suppliers")
public class SupplierController {

    private final SupplierRepository supplierRepository;
    private final BusinessRepository businessRepository;
    private final PurchaseRepository purchaseRepository;
    private final ActivityLogService activityLogService;

    public SupplierController(SupplierRepository supplierRepository,
                              BusinessRepository businessRepository,
                              PurchaseRepository purchaseRepository,
                              ActivityLogService activityLogService) {
        this.supplierRepository = supplierRepository;
        this.businessRepository = businessRepository;
        this.purchaseRepository = purchaseRepository;
        this.activityLogService = activityLogService;
    }

    @GetMapping
    public String index(@RequestParam(required = false) Long detailId, Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        model.addAttribute("suppliers", supplierRepository.findByBusinessIdOrderByNameAsc(bizId));
        if (detailId != null) {
            supplierRepository.findByIdAndBusinessId(detailId, bizId).ifPresent(s -> {
                model.addAttribute("selectedSupplier", s);
                model.addAttribute("supplierPurchases", purchaseRepository.findByBusinessIdAndSupplierIdOrderByPurchaseDateDesc(bizId, s.getId()));
            });
        }
        return "suppliers/index";
    }

    @PostMapping("/save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam String name,
                       @RequestParam(required = false) String phone,
                       @RequestParam(required = false) String address,
                       @RequestParam(required = false) String notes,
                       RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        if (name == null || name.isBlank()) {
            ra.addFlashAttribute("errorMessage", "Nama supplier wajib diisi.");
            return "redirect:/suppliers";
        }
        Supplier s = (id != null)
                ? supplierRepository.findByIdAndBusinessId(id, bizId).orElse(null)
                : new Supplier();
        if (s == null) {
            ra.addFlashAttribute("errorMessage", "Supplier tidak ditemukan.");
            return "redirect:/suppliers";
        }
        if (id == null) s.setBusiness(businessRepository.getReferenceById(bizId));
        s.setName(name.trim());
        s.setPhone(phone != null ? phone.trim() : null);
        s.setAddress(address != null ? address.trim() : null);
        s.setNotes(notes != null ? notes.trim() : null);
        supplierRepository.save(s);
        activityLogService.log(bizId, SecurityUtil.currentUserId(),
                id == null ? "CREATE_SUPPLIER" : "UPDATE_SUPPLIER", "Supplier: " + s.getName());
        ra.addFlashAttribute("successMessage", id == null ? "Supplier berhasil ditambahkan." : "Supplier berhasil diperbarui.");
        return "redirect:/suppliers";
    }
}
