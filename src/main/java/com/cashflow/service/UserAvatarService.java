package com.cashflow.service;

import com.cashflow.entity.BusinessSetting;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.BusinessSettingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Mengelola foto profil per pengguna (Owner, Admin, Cashier)
 * yang disimpan di JSONB {@code business_settings.settings} pada key {@code avatars}
 * sehingga tidak memerlukan perubahan skema database.
 */
@Service
public class UserAvatarService {

    private final BusinessSettingRepository settingRepository;
    private final ObjectMapper objectMapper;
    private final ActivityLogService activityLogService;

    @Value("${cashflow.upload-dir:uploads}")
    private String uploadDir;

    public UserAvatarService(BusinessSettingRepository settingRepository,
                             ObjectMapper objectMapper,
                             ActivityLogService activityLogService) {
        this.settingRepository = settingRepository;
        this.objectMapper = objectMapper;
        this.activityLogService = activityLogService;
    }

    @Transactional(readOnly = true)
    public String getAvatarUrl(Long businessId, Long userId) {
        if (businessId == null || userId == null) return null;
        return getAllAvatars(businessId).get(userId);
    }

    @Transactional(readOnly = true)
    public Map<Long, String> getAllAvatars(Long businessId) {
        Map<Long, String> map = new HashMap<>();
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null || setting.getSettings() == null || setting.getSettings().isBlank()) {
            return map;
        }
        try {
            JsonNode avatars = objectMapper.readTree(setting.getSettings()).path("avatars");
            if (avatars.isObject()) {
                avatars.fields().forEachRemaining(e -> {
                    try {
                        String val = e.getValue().asText("");
                        if (!val.isBlank()) map.put(Long.parseLong(e.getKey()), val);
                    } catch (NumberFormatException ignored) {}
                });
            }
        } catch (Exception ignored) {}
        return map;
    }

    @Transactional
    public String uploadAvatar(Long businessId, Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Silakan pilih file foto terlebih dahulu.");
        }
        if (file.getSize() > 2L * 1024 * 1024) {
            throw new BusinessException("Ukuran foto maksimal 2 MB.");
        }
        String orig = file.getOriginalFilename();
        String ext = (orig != null && orig.contains("."))
                ? orig.substring(orig.lastIndexOf(".")).toLowerCase()
                : ".png";
        if (!ext.matches("\\.(png|jpg|jpeg|webp)")) {
            throw new BusinessException("Format foto harus PNG, JPG, JPEG, atau WEBP.");
        }

        BusinessSetting setting = settingRepository.findByBusinessId(businessId)
                .orElseThrow(() -> new BusinessException("Pengaturan usaha tidak ditemukan."));

        String oldPath = getAvatarUrl(businessId, userId);
        String newUrl;
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            String filename = "avatar-" + businessId + "-" + userId + "-" + UUID.randomUUID().toString().substring(0, 8) + ext;
            file.transferTo(dir.resolve(filename));
            newUrl = "/uploads/" + filename;
        } catch (Exception ex) {
            throw new BusinessException("Gagal menyimpan foto profil: " + ex.getMessage());
        }

        saveAvatarEntry(setting, userId, newUrl);
        deleteOldFileQuietly(oldPath);
        activityLogService.log(businessId, userId, "UPDATE_AVATAR", "Memperbarui foto profil");
        return newUrl;
    }

    @Transactional
    public void removeAvatar(Long businessId, Long userId) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null) return;
        String oldPath = getAvatarUrl(businessId, userId);
        saveAvatarEntry(setting, userId, null);
        deleteOldFileQuietly(oldPath);
        activityLogService.log(businessId, userId, "DELETE_AVATAR", "Menghapus foto profil");
    }

    private void saveAvatarEntry(BusinessSetting setting, Long userId, String url) {
        ObjectNode root;
        try {
            JsonNode parsed = (setting.getSettings() != null && !setting.getSettings().isBlank())
                    ? objectMapper.readTree(setting.getSettings())
                    : null;
            root = (parsed != null && parsed.isObject()) ? (ObjectNode) parsed : objectMapper.createObjectNode();
        } catch (Exception ex) {
            root = objectMapper.createObjectNode();
        }
        JsonNode existing = root.get("avatars");
        ObjectNode avatars = (existing != null && existing.isObject())
                ? (ObjectNode) existing
                : objectMapper.createObjectNode();
        if (url == null || url.isBlank()) {
            avatars.remove(String.valueOf(userId));
        } else {
            avatars.put(String.valueOf(userId), url);
        }
        root.set("avatars", avatars);
        try {
            setting.setSettings(objectMapper.writeValueAsString(root));
            settingRepository.save(setting);
        } catch (Exception ex) {
            throw new BusinessException("Gagal menyimpan data foto profil.");
        }
    }

    private void deleteOldFileQuietly(String oldUrl) {
        if (oldUrl == null || !oldUrl.startsWith("/uploads/")) return;
        try {
            String name = oldUrl.substring("/uploads/".length());
            if (name.contains("..") || name.contains("/") || name.contains("\\")) return;
            Path target = Paths.get(uploadDir).toAbsolutePath().normalize().resolve(name);
            Files.deleteIfExists(target);
        } catch (Exception ignored) {}
    }
}
