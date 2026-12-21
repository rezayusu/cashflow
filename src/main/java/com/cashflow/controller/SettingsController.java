package com.cashflow.controller;

import com.cashflow.dto.QrisConfig;
import com.cashflow.entity.Business;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.entity.CashAccount;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.repository.CashAccountRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ActivityLogService;
import com.cashflow.service.MidtransService;
import com.cashflow.service.QrisService;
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
import java.util.List;
import java.util.UUID;

@Controller
@RequestMapping("/settings")
public class SettingsController {

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository settingRepository;
    private final CashAccountRepository cashAccountRepository;
    private final ActivityLogService activityLogService;
    private final QrisService qrisService;
    private final MidtransService midtransService;

    @Value("${cashflow.upload-dir:uploads}")
    private String uploadDir;

    public SettingsController(BusinessRepository businessRepository,
                              BusinessSettingRepository settingRepository,
                              CashAccountRepository cashAccountRepository,
                              ActivityLogService activityLogService,
                              QrisService qrisService,
                              MidtransService midtransService) {
        this.businessRepository = businessRepository;
        this.settingRepository = settingRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.activityLogService = activityLogService;
        this.qrisService = qrisService;
        this.midtransService = midtransService;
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
        qrisService.ensureWebhookSecret(bizId);
        setting = settingRepository.findByBusinessId(bizId).orElse(setting);
        model.addAttribute("business", biz);
        model.addAttribute("setting", setting);
        model.addAttribute("qris", qrisService.readConfig(setting));
        model.addAttribute("payAccounts", qrisAccounts(bizId));
        model.addAttribute("midtransEnabled", midtransService.isConfigured());
        model.addAttribute("midtransProduction", midtransService.getProperties().isProduction());
        return "settings/index";
    }

    private List<CashAccount> qrisAccounts(Long businessId) {
        return cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(businessId).stream()
                .filter(a -> isQrisAccountType(a.getAccountType()))
                .toList();
    }

    private static boolean isQrisAccountType(String accountType) {
        return "BANK".equalsIgnoreCase(accountType) || "EWALLET".equalsIgnoreCase(accountType);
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
                       @RequestParam(required = false) String qrisStatic,
                       @RequestParam(required = false) String qrisEwalletName,
                       @RequestParam(required = false) String qrisEwalletNumber,
                       @RequestParam(required = false) String qrisEwalletOwner,
                       @RequestParam(required = false) Long qrisCashAccountId,
                       @RequestParam(required = false) MultipartFile qrisImageFile,
                       RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        if (name == null || name.isBlank()) {
            ra.addFlashAttribute("errorMessage", "Nama usaha wajib diisi.");
            return "redirect:/settings";
        }
        if (phone != null && phone.trim().length() > 12) {
            ra.addFlashAttribute("errorMessage", "Nomor telepon maksimal 12 digit.");
            return "redirect:/settings";
        }

        // Validasi QRIS lebih dulu agar tidak ada perubahan setengah jalan.
        String normalizedQris;
        try {
            normalizedQris = qrisService.validateStaticQris(qrisStatic);
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("errorMessage", "QRIS: " + ex.getMessage());
            return "redirect:/settings";
        }

        CashAccount qrisAccount = null;
        if (qrisCashAccountId != null) {
            qrisAccount = cashAccountRepository.findByIdAndBusinessId(qrisCashAccountId, bizId).orElse(null);
            if (qrisAccount == null || !Boolean.TRUE.equals(qrisAccount.getIsActive())
                    || !isQrisAccountType(qrisAccount.getAccountType())) {
                ra.addFlashAttribute("errorMessage",
                        "Akun kas QRIS/E-Wallet tidak valid. Pilih akun bertipe BANK atau EWALLET yang aktif.");
                return "redirect:/settings";
            }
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

        QrisConfig currentQris = qrisService.readConfig(setting);
        String qrisImagePath = currentQris.getImagePath();
        if (qrisImageFile != null && !qrisImageFile.isEmpty()) {
            try {
                String qrisExt = extensionOf(qrisImageFile.getOriginalFilename());
                if (!qrisExt.matches("\\.(png|jpg|jpeg|webp)")) {
                    ra.addFlashAttribute("errorMessage", "Gambar QRIS harus berformat PNG, JPG, atau WEBP.");
                    return "redirect:/settings";
                }
                Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
                Files.createDirectories(dir);
                String filename = "qris-" + bizId + "-" + UUID.randomUUID().toString().substring(0, 8) + qrisExt;
                qrisImageFile.transferTo(dir.resolve(filename));
                qrisImagePath = "/uploads/" + filename;
            } catch (Exception e) {
                ra.addFlashAttribute("errorMessage", "Gagal mengunggah gambar QRIS: " + e.getMessage());
                return "redirect:/settings";
            }
        }

        QrisConfig updatedQris = new QrisConfig(
                normalizedQris,
                qrisImagePath,
                trimToNull(qrisEwalletName),
                trimToNull(qrisEwalletNumber),
                trimToNull(qrisEwalletOwner),
                qrisAccount != null ? qrisAccount.getId() : null);
        setting.setSettings(qrisService.mergeSettings(setting.getSettings(), updatedQris));
        settingRepository.save(setting);

        activityLogService.log(bizId, SecurityUtil.currentUserId(), "UPDATE_SETTINGS", "Memperbarui pengaturan usaha");
        ra.addFlashAttribute("successMessage", "Pengaturan usaha berhasil disimpan.");
        return "redirect:/settings";
    }

    private static String extensionOf(String originalName) {
        return (originalName != null && originalName.contains("."))
                ? originalName.substring(originalName.lastIndexOf(".")).toLowerCase()
                : ".png";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
