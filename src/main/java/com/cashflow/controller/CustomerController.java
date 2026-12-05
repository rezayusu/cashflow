package com.cashflow.controller;

import com.cashflow.entity.Customer;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.CustomerRepository;
import com.cashflow.repository.SaleRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ActivityLogService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/customers")
public class CustomerController {

    private final CustomerRepository customerRepository;
    private final BusinessRepository businessRepository;
    private final SaleRepository saleRepository;
    private final ActivityLogService activityLogService;

    public CustomerController(CustomerRepository customerRepository,
                              BusinessRepository businessRepository,
                              SaleRepository saleRepository,
                              ActivityLogService activityLogService) {
        this.customerRepository = customerRepository;
        this.businessRepository = businessRepository;
        this.saleRepository = saleRepository;
        this.activityLogService = activityLogService;
    }

    @GetMapping
    public String index(@RequestParam(required = false) Long detailId, Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        model.addAttribute("customers", customerRepository.findByBusinessIdOrderByNameAsc(bizId));
        if (detailId != null) {
            customerRepository.findByIdAndBusinessId(detailId, bizId).ifPresent(c -> {
                model.addAttribute("selectedCustomer", c);
                model.addAttribute("customerSales", saleRepository.findByBusinessIdAndCustomerIdOrderByCreatedAtDesc(bizId, c.getId()));
            });
        }
        return "customers/index";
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
            ra.addFlashAttribute("errorMessage", "Nama pelanggan wajib diisi.");
            return "redirect:/customers";
        }
        Customer c = (id != null)
                ? customerRepository.findByIdAndBusinessId(id, bizId).orElse(null)
                : new Customer();
        if (c == null) {
            ra.addFlashAttribute("errorMessage", "Pelanggan tidak ditemukan.");
            return "redirect:/customers";
        }
        if (id == null) c.setBusiness(businessRepository.getReferenceById(bizId));
        c.setName(name.trim());
        c.setPhone(phone != null ? phone.trim() : null);
        c.setAddress(address != null ? address.trim() : null);
        c.setNotes(notes != null ? notes.trim() : null);
        customerRepository.save(c);
        activityLogService.log(bizId, SecurityUtil.currentUserId(),
                id == null ? "CREATE_CUSTOMER" : "UPDATE_CUSTOMER", "Pelanggan: " + c.getName());
        ra.addFlashAttribute("successMessage", id == null ? "Pelanggan berhasil ditambahkan." : "Pelanggan berhasil diperbarui.");
        return "redirect:/customers";
    }
}
