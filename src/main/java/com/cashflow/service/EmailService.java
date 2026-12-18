package com.cashflow.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * Pengiriman email transaksional (Verifikasi Email, Reset Password, Perubahan Email)
 * menggunakan Spring Mail (SMTP melalui environment variables).
 *
 * Prinsip keamanan:
 * - Tidak pernah hardcode kredensial SMTP.
 * - Tidak pernah menulis token verifikasi/reset ke log.
 * - Jika SMTP belum dikonfigurasi, mengembalikan status NOT_CONFIGURED secara jujur.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    public enum Status { SENT, NOT_CONFIGURED, FAILED }

    public record DeliveryResult(Status status, String message) {
        public boolean isSent() { return status == Status.SENT; }
    }

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String mailHost;
    private final String fromAddress;
    private final String appBaseUrl;

    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                        @Value("${spring.mail.host:}") String mailHost,
                        @Value("${cashflow.mail.from:no-reply@cashflow.local}") String fromAddress,
                        @Value("${cashflow.app.base-url:http://localhost:8080}") String appBaseUrl) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailHost = mailHost;
        this.fromAddress = fromAddress;
        this.appBaseUrl = appBaseUrl.endsWith("/") ? appBaseUrl.substring(0, appBaseUrl.length() - 1) : appBaseUrl;
    }

    public boolean isSmtpConfigured() {
        return mailHost != null && !mailHost.isBlank() && mailSenderProvider.getIfAvailable() != null;
    }

    public DeliveryResult sendVerificationEmail(String toEmail, String fullName, String rawToken) {
        String link = appBaseUrl + "/verify-email?token=" + rawToken;
        String html = buildTemplate(
                "Verifikasi Alamat Email Anda",
                "Halo " + escape(fullName) + ",",
                "Terima kasih telah mendaftar di CASHFLOW. Klik tombol di bawah ini untuk memverifikasi alamat email dan mengaktifkan akun Anda. Tautan ini hanya berlaku 24 jam dan dapat digunakan satu kali.",
                "Verifikasi Email Sekarang",
                link,
                "Jika Anda tidak merasa mendaftar di CASHFLOW, abaikan email ini."
        );
        return sendHtml(toEmail, "Verifikasi Email — CASHFLOW", html);
    }

    public DeliveryResult sendPasswordResetEmail(String toEmail, String fullName, String rawToken) {
        String link = appBaseUrl + "/reset-password?token=" + rawToken;
        String html = buildTemplate(
                "Atur Ulang Password Akun Anda",
                "Halo " + escape(fullName) + ",",
                "Kami menerima permintaan untuk mengatur ulang password akun CASHFLOW Anda. Klik tombol di bawah ini untuk membuat password baru. Tautan ini hanya berlaku 30 menit dan dapat digunakan satu kali.",
                "Atur Ulang Password",
                link,
                "Jika Anda tidak meminta reset password, abaikan email ini. Password Anda tidak akan berubah."
        );
        return sendHtml(toEmail, "Reset Password — CASHFLOW", html);
    }

    public DeliveryResult sendEmailChangeVerification(String newEmail, String fullName, String rawToken) {
        String link = appBaseUrl + "/verify-email-change?token=" + rawToken;
        String html = buildTemplate(
                "Konfirmasi Perubahan Email CASHFLOW",
                "Halo " + escape(fullName) + ",",
                "Anda meminta perubahan alamat email akun CASHFLOW ke alamat ini. Klik tombol di bawah untuk mengonfirmasi. Email lama tetap aktif sampai konfirmasi selesai. Tautan berlaku 24 jam.",
                "Konfirmasi Email Baru",
                link,
                "Jika Anda tidak meminta perubahan ini, segera ganti password akun Anda."
        );
        return sendHtml(newEmail, "Konfirmasi Perubahan Email — CASHFLOW", html);
    }

    private DeliveryResult sendHtml(String to, String subject, String htmlBody) {
        if (!isSmtpConfigured()) {
            log.warn("Pengiriman email dibatalkan: SMTP belum dikonfigurasi (MAIL_HOST kosong).");
            return new DeliveryResult(Status.NOT_CONFIGURED,
                    "Layanan email SMTP belum dikonfigurasi pada server. Silakan hubungi administrator atau atur variabel lingkungan MAIL_HOST.");
        }
        try {
            JavaMailSender sender = mailSenderProvider.getObject();
            MimeMessage msg = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlBody, true);
            sender.send(msg);
            return new DeliveryResult(Status.SENT, "Email berhasil dikirim.");
        } catch (Exception ex) {
            log.error("Gagal mengirim email ke layanan SMTP: {}", ex.getMessage());
            return new DeliveryResult(Status.FAILED, "Gagal mengirim email melalui server SMTP.");
        }
    }

    private String buildTemplate(String heading, String greeting, String body,
                                 String ctaLabel, String ctaUrl, String footnote) {
        return """
                <!DOCTYPE html>
                <html lang="id">
                <body style="margin:0;padding:24px;background:#F8FAFC;font-family:Arial,Helvetica,sans-serif;color:#1E293B;">
                  <div style="max-width:560px;margin:0 auto;background:#FFFFFF;border:1px solid #E2E8F0;border-radius:16px;overflow:hidden;">
                    <div style="background:linear-gradient(135deg,#1D4ED8,#2563EB);padding:24px 28px;color:#FFFFFF;">
                      <div style="font-size:20px;font-weight:700;letter-spacing:-0.02em;">CASHFLOW</div>
                      <div style="font-size:13px;opacity:0.9;margin-top:4px;">Keamanan Akun &amp; Autentikasi</div>
                    </div>
                    <div style="padding:28px;">
                      <h2 style="margin:0 0 12px;font-size:20px;color:#0F172A;">%s</h2>
                      <p style="margin:0 0 12px;font-size:14px;line-height:1.6;">%s</p>
                      <p style="margin:0 0 24px;font-size:14px;line-height:1.6;color:#475569;">%s</p>
                      <div style="text-align:center;margin:24px 0;">
                        <a href="%s" style="display:inline-block;padding:12px 28px;background:#2563EB;color:#FFFFFF;text-decoration:none;border-radius:10px;font-weight:700;font-size:14px;">%s</a>
                      </div>
                      <p style="margin:24px 0 0;font-size:12px;color:#64748B;line-height:1.5;border-top:1px solid #E2E8F0;padding-top:16px;">%s</p>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(heading, greeting, body, ctaUrl, ctaLabel, footnote);
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
