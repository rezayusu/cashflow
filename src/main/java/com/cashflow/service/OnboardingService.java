package com.cashflow.service;

import com.cashflow.entity.BusinessSetting;
import com.cashflow.repository.BusinessSettingRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OnboardingService {

    private final BusinessSettingRepository settingRepository;
    private final ObjectMapper objectMapper;

    public OnboardingService(BusinessSettingRepository settingRepository, ObjectMapper objectMapper) {
        this.settingRepository = settingRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public boolean isCompleted(Long businessId, Long userId) {
        Map<String, Object> root = readSettingsMap(businessId);
        Object onboardingObj = root.get("onboarding");
        if (onboardingObj instanceof Map<?, ?> map) {
            Object userObj = map.get(String.valueOf(userId));
            if (userObj instanceof Map<?, ?> uMap) {
                return Boolean.TRUE.equals(uMap.get("completed"));
            }
        }
        return false;
    }

    @Transactional
    public void setCompleted(Long businessId, Long userId, boolean completed) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null) return;
        Map<String, Object> root = parseJson(setting.getSettings());
        Map<String, Object> onboarding = getOrCreateMap(root, "onboarding");
        Map<String, Object> userState = new LinkedHashMap<>();
        userState.put("completed", completed);
        onboarding.put(String.valueOf(userId), userState);
        root.put("onboarding", onboarding);
        try {
            setting.setSettings(objectMapper.writeValueAsString(root));
            settingRepository.save(setting);
        } catch (Exception ignored) {}
    }

    public List<Map<String, String>> getStepsForRole(String role) {
        if ("ADMIN".equals(role)) {
            return List.of(
                step("Mengenal Dashboard", "Pantau statistik operasional, produk aktif, stok menipis, dan transaksi terbaru setiap hari.", "/dashboard", "layout-dashboard"),
                step("Mengelola Kategori", "Kelompokkan produk agar mudah dicari oleh kasir dan rapi di laporan.", "/categories", "tags"),
                step("Mengelola Produk", "Tambahkan nama produk, SKU, harga modal, harga jual, satuan, dan batas minimum stok.", "/products", "package"),
                step("Mengelola Stok", "Catat stok masuk, penyesuaian stok, dan pantau peringatan stok menipis di menu Inventaris.", "/inventory", "boxes"),
                step("Mengelola Pelanggan", "Simpan data pelanggan dan lihat riwayat pembelian mereka.", "/customers", "users"),
                step("Mengelola Supplier", "Catat data pemasok barang agar proses pembelian stok lebih cepat.", "/suppliers", "truck"),
                step("Mengelola Transaksi", "Lihat daftar transaksi penjualan, detail item, cetak struk, atau lakukan pembatalan jika perlu.", "/transactions", "receipt"),
                step("Melihat Laporan", "Filter laporan penjualan, keuangan, dan stok berdasarkan tanggal serta ekspor ke PDF atau Excel.", "/reports", "bar-chart-3")
            );
        } else if ("CASHIER".equals(role)) {
            return List.of(
                step("Mengenal Halaman Kasir", "Halaman Kasir (POS) dirancang cepat untuk melayani pelanggan di laptop maupun smartphone.", "/cashier", "shopping-cart"),
                step("Mencari Produk", "Gunakan kolom pencarian (nama/SKU) atau tombol filter kategori untuk menemukan produk dengan cepat.", "/cashier", "search"),
                step("Menambahkan ke Keranjang", "Klik kartu produk untuk langsung memasukkannya ke keranjang belanja.", "/cashier", "plus-circle"),
                step("Mengubah Jumlah Barang", "Gunakan tombol + / - pada keranjang untuk mengatur jumlah atau menghapus item.", "/cashier", "sliders"),
                step("Memproses Pembayaran", "Pilih metode pembayaran (Tunai, Transfer, QRIS, E-Wallet), masukkan uang diterima, dan klik Bayar.", "/cashier", "credit-card"),
                step("Mencetak Struk", "Setelah transaksi berhasil, struk invoice langsung siap dicetak atau diunduh.", "/transactions", "printer"),
                step("Melihat Riwayat Transaksi", "Pantau semua transaksi yang Anda layani di halaman Riwayat Transaksi.", "/transactions", "history")
            );
        }
        // OWNER
        return List.of(
            step("Selamat Datang di CASHFLOW!", "CASHFLOW menyatukan kasir, stok, keuangan, dan laporan usaha dalam satu tempat yang mudah dipakai.", "/dashboard", "sparkles"),
            step("Lengkapi Informasi Bisnis", "Atur nama usaha, alamat, nomor telepon, pajak, dan catatan struk di menu Pengaturan.", "/settings", "settings"),
            step("Mengenal Dashboard", "Lihat penjualan hari ini, pemasukan, pengeluaran, keuntungan, saldo kas, dan grafik penjualan.", "/dashboard", "layout-dashboard"),
            step("Buat Kategori Produk", "Buat kategori seperti Makanan, Minuman, atau Sembako agar produk tersusun rapi.", "/categories", "tags"),
            step("Tambahkan Produk", "Masukkan daftar produk beserta harga modal, harga jual, dan stok awal.", "/products", "package"),
            step("Mengatur Stok", "Pantau stok masuk, stok keluar, dan peringatan stok menipis secara otomatis.", "/inventory", "boxes"),
            step("Mengenal Halaman Kasir", "Coba lakukan transaksi pertama di Kasir — stok dan saldo kas akan otomatis diperbarui!", "/cashier", "shopping-cart"),
            step("Mengenal Laporan Keuangan", "Pantau arus kas, laba rugi, dan ekspor laporan ke PDF maupun Excel kapan saja.", "/reports", "bar-chart-3")
        );
    }

    private Map<String, String> step(String title, String desc, String url, String icon) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("title", title);
        m.put("description", desc);
        m.put("url", url);
        m.put("icon", icon);
        return m;
    }

    private Map<String, Object> readSettingsMap(Long businessId) {
        return settingRepository.findByBusinessId(businessId)
                .map(s -> parseJson(s.getSettings()))
                .orElseGet(HashMap::new);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String json) {
        if (json == null || json.isBlank()) return new HashMap<>();
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getOrCreateMap(Map<String, Object> parent, String key) {
        Object existing = parent.get(key);
        if (existing instanceof Map<?, ?> m) {
            return new HashMap<>((Map<String, Object>) m);
        }
        return new HashMap<>();
    }
}
