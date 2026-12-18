package com.cashflow.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class RegisterRequest {

    @NotBlank(message = "Nama usaha wajib diisi")
    @Size(max = 150, message = "Nama usaha maksimal 150 karakter")
    private String businessName;

    @NotBlank(message = "Nama lengkap wajib diisi")
    @Size(max = 100, message = "Nama maksimal 100 karakter")
    private String name;

    @NotBlank(message = "Username wajib diisi")
    @Size(min = 3, max = 50, message = "Username minimal 3 dan maksimal 50 karakter")
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "Username hanya boleh huruf, angka, titik, garis bawah, atau strip")
    private String username;

    @NotBlank(message = "Email wajib diisi")
    @Email(message = "Format email tidak valid")
    @Size(max = 150, message = "Email maksimal 150 karakter")
    private String email;

    @Size(max = 12, message = "Nomor telepon maksimal 12 karakter")
    @Pattern(regexp = "^$|^[0-9]{8,12}$", message = "Nomor telepon harus berupa angka (8-12 digit)")
    private String phone;

    @NotBlank(message = "Password wajib diisi")
    @Size(min = 8, max = 12, message = "Password harus 8 sampai 12 karakter")
    private String password;

    @NotBlank(message = "Konfirmasi password wajib diisi")
    private String confirmPassword;

    @AssertTrue(message = "Anda harus menyetujui Kebijakan Privasi dan Ketentuan Penggunaan")
    private boolean acceptTerms;

    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getConfirmPassword() { return confirmPassword; }
    public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
    public boolean isAcceptTerms() { return acceptTerms; }
    public void setAcceptTerms(boolean acceptTerms) { this.acceptTerms = acceptTerms; }
}
