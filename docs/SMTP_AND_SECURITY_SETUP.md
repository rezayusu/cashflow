# CASHFLOW — Panduan Setup Keamanan Autentikasi & SMTP

## 1. Environment Variables

Jangan pernah menuliskan password database, password SMTP, atau secret key langsung di `application.properties`. Atur melalui environment variables:

| Variabel | Wajib | Default (Dev) | Keterangan |
|---|---|---|---|
| `DB_URL` | Ya (Prod) | `jdbc:postgresql://localhost:5432/cashflow` | JDBC URL PostgreSQL |
| `DB_USERNAME` | Ya | `postgres` | Username PostgreSQL |
| `DB_PASSWORD` | Ya | *(kosong)* | Password PostgreSQL |
| `APP_BASE_URL` | Ya (Prod) | `http://localhost:8080` | URL dasar untuk tautan verifikasi & reset password |
| `REMEMBER_ME_KEY` | Ya (Prod) | dev key | Secret acak minimal 32 karakter untuk cookie Remember Me |
| `COOKIE_SECURE` | Ya (Prod) | `false` (`true` di profil `prod`) | Wajib `true` saat berjalan di HTTPS |
| `REQUIRE_EMAIL_VERIFICATION` | Opsional | `true` | Wajib `true` di production (tidak ada bypass) |
| `MAIL_HOST` | Untuk email | *(kosong)* | Host SMTP (mis. `smtp.gmail.com`, `smtp.resend.com`, `sandbox.smtp.mailtrap.io`) |
| `MAIL_PORT` | Untuk email | `587` | Port SMTP (`587` STARTTLS / `465` SSL) |
| `MAIL_USERNAME` | Untuk email | *(kosong)* | Username / email akun SMTP |
| `MAIL_PASSWORD` | Untuk email | *(kosong)* | App Password / API Key SMTP |
| `MAIL_FROM` | Untuk email | `no-reply@cashflow.local` | Alamat pengirim email |

## 2. Contoh Setup SMTP (PowerShell — Development)

### Gmail (App Password)
```powershell
$env:DB_PASSWORD="postgres"
$env:MAIL_HOST="smtp.gmail.com"
$env:MAIL_PORT="587"
$env:MAIL_USERNAME="emailkamu@gmail.com"
$env:MAIL_PASSWORD="xxxx xxxx xxxx xxxx"
$env:MAIL_FROM="CASHFLOW <emailkamu@gmail.com>"
$env:APP_BASE_URL="http://localhost:8080"
mvn spring-boot:run
```

### Mailtrap / Sandbox Testing
```powershell
$env:MAIL_HOST="sandbox.smtp.mailtrap.io"
$env:MAIL_PORT="2525"
$env:MAIL_USERNAME="<mailtrap_user>"
$env:MAIL_PASSWORD="<mailtrap_pass>"
```

Jika `MAIL_HOST` tidak diisi, `EmailService` **tidak akan berpura-pura email terkirim** dan akan menampilkan pesan jujur bahwa server SMTP belum dikonfigurasi.

## 3. Menjalankan Mode Production (HTTPS)
```powershell
$env:SPRING_PROFILES_ACTIVE="prod"
$env:REMEMBER_ME_KEY="<random-64-char-secret>"
$env:APP_BASE_URL="https://cashflow.domainkamu.com"
java -jar target/cashflow-0.1.0.jar
```

## 4. Migrasi Database (Opsional & Non-Destruktif)
Saat ini seluruh state keamanan akun & token SHA-256 tersimpan otomatis secara backward-compatible di `business_settings.settings` (JSONB), sehingga `spring.jpa.hibernate.ddl-auto=validate` tetap lulus tanpa mengubah skema existing.

Untuk deployment skala besar dengan tabel token terpisah, tersedia skrip migrasi aman (non-destruktif) di:
`src/main/resources/db/migration/V2__secure_auth.sql`
