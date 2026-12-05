package com.cashflow.controller;

import com.cashflow.entity.Business;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ActivityLogService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Controller
@RequestMapping("/settings")
public class SettingsController {

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository settingRepository;
    private final ActivityLogService activityLogService;

    @Value("${cashflow.upload-dir:uploads}")
    private String uploadDir;

    public SettingsController(BusinessRepository businessRepository,
                              BusinessSettingRepository settingRepository,
                              ActivityLogService activityLogService) {
        this.businessRepository = businessRepository;
        this.settingRepository = settingRepository;
        this.activityLogService = activityLogService;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        Business biz = businessRepository.findById(bizId).orElseThrow();
        BusinessSetting setting = settingRepository.findByBusinessId(bizId).orElseGet(() -> {
            BusinessSetting s = new BusinessSetting();
            s.setBusiness(biz);
            return s;
        });
        model.addAttribute("business", biz);
        model.addAttribute("setting", setting);
        return "settings/index";
    }

    @PostMapping("/save")
    public String save(@RequestParam String name,
                       @RequestParam(required = false) String address,
                       @RequestParam(required = false) String phone,
                       @RequestParam(defaultValue = "IDR") String currency,
                       @RequestParam(defaultValue = "Asia/Jakarta") String timezone,
                       @RequestParam(defaultValue = "false") boolean taxEnabled,
                       @RequestParam(defaultValue = "0") BigDecimal taxRate,
                       @RequestParam(required = false) String receiptFooter,
                       @RequestParam(required = false) MultipartFile logoFile,
                       RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        if (name == null || name.isBlank()) {
            ra.addFlashAttribute("errorMessage", "Nama usaha wajib diisi.");
            return "redirect:/settings";
        }

        Business biz = businessRepository.findById(bizId).orElseThrow();
        biz.setName(name.trim());
        biz.setAddress(address != null ? address.trim() : null);
        biz.setPhone(phone != null ? phone.trim() : null);

        if (logoFile != null && !logoFile.isEmpty()) {
            try {
                String orig = logoFile.getOriginalFilename();
                String ext = (orig != null && orig.contains(".")) ? orig.substring(orig.lastIndexOf(".")).toLowerCase() : ".png";
                if (!ext.matches("\\.(png|jpg|jpeg|webp|svg)")) {
                    ra.addFlashAttribute("errorMessage", "Format logo harus PNG, JPG, WEBP, atau SVG.");
                    return "redirect:/settings";
                }
                Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
                Files.createDirectories(dir);
                String filename = "logo-" + bizId + "-" + UUID.randomUUID().toString().substring(0, 8) + ext;
                logoFile.transferTo(dir.resolve(filename));
                biz.setLogo("/uploads/" + filename);
            } catch (Exception e) {
                ra.addFlashAttribute("errorMessage", "Gagal mengunggah logo: " + e.getMessage());
                return "redirect:/settings";
            }
        }
        businessRepository.save(biz);

        BusinessSetting setting = settingRepository.findByBusinessId(bizId).orElseGet(() -> {
            BusinessSetting s = new BusinessSetting();
            s.setBusiness(biz);
            return s;
        });
        setting.setCurrency(currency.trim());
        setting.setTimezone(timezone.trim());
        setting.setTaxEnabled(taxEnabled);
        setting.setTaxRate(taxRate != null && taxRate.compareTo(BigDecimal.ZERO) >= 0 ? taxRate : BigDecimal.ZERO);
        setting.setReceiptFooter(receiptFooter != null ? receiptFooter.trim() : null);
        settingRepository.save(setting);

        activityLogService.log(bizId, SecurityUtil.currentUserId(), "UPDATE_SETTINGS", "Memperbarui pengaturan usaha");
        ra.addFlashAttribute("successMessage", "Pengaturan usaha berhasil disimpan.");
        return "redirect:/settings";
    }
}
