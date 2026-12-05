# CASHFLOW

Platform manajemen bisnis dan keuangan all-in-one (Spring Boot + Thymeleaf + PostgreSQL).

## Prasyarat
- Java 21
- Maven 3.9+
- PostgreSQL dengan database `cashflow` yang **sudah ada** (aplikasi tidak membuat/menghapus tabel; `ddl-auto=validate`).

## Environment variable

| Variabel      | Contoh                                       | Keterangan                    |
|---------------|----------------------------------------------|-------------------------------|
| `DB_URL`      | `jdbc:postgresql://localhost:5432/cashflow`  | URL JDBC database             |
| `DB_USERNAME` | `postgres`                                   | User database                 |
| `DB_PASSWORD` | `rahasia`                                    | Password database (wajib)     |
| `PORT`        | `8080`                                       | Port aplikasi (opsional)      |
| `UPLOAD_DIR`  | `uploads`                                    | Folder logo/lampiran (opsional) |

PowerShell (Windows):

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/cashflow"
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "isi_password_anda"
mvn spring-boot:run
```

Buka http://localhost:8080
