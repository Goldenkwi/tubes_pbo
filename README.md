# GymFlow

Proyek Java untuk pengelolaan membership gym. Proyek ini tidak menggunakan Maven atau Gradle. VS Code memakai `.vscode/settings.json` untuk membaca kode dari `src/`, memuat JAR dari `lib/`, dan menyimpan hasil kompilasi di `bin/`. Folder `bin/` dibuat ulang saat build dan diabaikan oleh Git.

Driver database yang dipakai adalah MySQL Connector/J 8.0.27 (`lib/mysql-connector-java-8.0.27.jar`). Aplikasi menggunakan JDBC untuk mengakses MySQL.

## Struktur kode

| Lokasi | Isi |
| --- | --- |
| `src/gymflow/` | `App` sebagai titik masuk program dan `GymFlowApp` sebagai menu terminal |
| `src/gymflow/config/` | Koneksi MySQL, pembuatan tabel, migrasi idempoten, dan preflight data legacy |
| `src/gymflow/persistence/` | Penyimpanan akun, paket, invoice, pembayaran, membership, rekonsiliasi/pembatalan QRIS lewat JDBC |
| `src/gymflow/user/` | `User`, `Member`, dan `AdminGym` |
| `src/gymflow/membership/` | `Membership` dan `MembershipPlan` |
| `src/gymflow/payment/` | `Invoice`, `Payment`, `CashPayment`, `QrisPayment`, `PaymentGateway`, dan `MidtransService` |
| `src/gymflow/util/` | Utilitas format/parsing uang dengan aturan eksplisit |
| `tests/` | Test suite mandiri (tanpa Maven/Gradle) |

## Menjalankan program

Gunakan JDK 17 atau lebih baru dan MySQL 8 (disarankan 8.0.16+ agar `CHECK` constraint berlaku). Buat database terlebih dahulu:

```sql
CREATE DATABASE IF NOT EXISTS tubes_pbo;
```

Salin [`.env.example`](.env.example) ke `.env` di root proyek, lalu isi pengaturan MySQL sesuai akun lokal:

```sh
cp .env.example .env
```

Kalau perlu membuat admin, buka komentar `GYMFLOW_ADMIN_EMAIL` dan `GYMFLOW_ADMIN_PASSWORD` di `.env`, lalu isi nilainya. Keduanya harus diisi bersamaan dan tidak diperlukan lagi setelah akun tersimpan.

### Akun dan reset password

- Login gagal selalu menampilkan pesan generik `Email atau password salah.` tanpa membocorkan apakah akun ada atau memakai format hash lama. Email yang tidak ditemukan, email tidak valid, dan hash legacy tetap menjalankan derivasi PBKDF2 dummy agar waktu respons tidak membedakan akun.
- Akun admin dengan format hash password lama tidak bisa login. Jalankan sekali dengan `GYMFLOW_ADMIN_EMAIL`, `GYMFLOW_ADMIN_PASSWORD`, dan `GYMFLOW_ADMIN_RESET_PASSWORD=true` untuk mereset password admin tersebut secara eksplisit dari `GYMFLOW_ADMIN_PASSWORD`.
- Password member (termasuk member dengan hash lama) dapat direset oleh admin yang sudah login lewat menu admin **4. Reset password member**. Reset member memvalidasi panjang password dan menyimpan hash PBKDF2 baru.
- Jika program dijalankan tanpa console terminal (mis. input dialihkan lewat pipa), aplikasi mencetak peringatan bahwa password yang diketik melalui input standar dapat terlihat. Jalankan di terminal interaktif agar input password tersamar.

### Mode pembayaran QRIS

- **Midtrans nyata:** isi `SERVER_KEY` dengan server key Midtrans (sandbox bila `MIDTRANS_IS_PRODUCTION=false`, production bila `true`). `MIDTRANS_IS_PRODUCTION=true` tanpa `SERVER_KEY` selalu ditolak.
- **Simulasi opt-in:** set `MIDTRANS_SIMULATION=true`. Mode simulasi tidak menghubungi Midtrans, tidak membutuhkan `SERVER_KEY`, dan menampilkan penanda `[MODE SIMULASI]` di menu/pesan. Jika `SERVER_KEY` kosong dan `MIDTRANS_SIMULATION` tidak bernilai `true`, aplikasi menolak startup dengan pesan yang jelas.
- Saat mode simulasi aktif, transaksi baru disimpan sebagai baris `payments` berstatus `PENDING`, mendapat referensi berawalan `SIM-`, lalu difinalisasi menjadi `PAID` lewat alur yang sama. Mode simulasi **hanya** memfinalisasi transaksi dengan referensi `SIM-`; transaksi QRIS nyata/tanpa referensi `SIM-` yang ditemukan di database yang sama ditolak sebagai `ERROR` tanpa mengubah status. Jangan mencampur database berisi transaksi Midtrans nyata dengan mode simulasi.

Java membaca variabel lingkungan proses, jadi muat `.env` dari terminal Linux/macOS sebelum menjalankan aplikasi:

```sh
set -a
. ./.env
set +a

javac -Xlint:all -cp 'lib/*' -d bin $(find src -name '*.java')
java -cp 'bin:lib/*' gymflow.App
```

## Skema, migrasi, indeks, dan data legacy

Aplikasi membuat tabel `users`, `members`, `membership_plans`, `memberships`, `invoices`, dan `payments` jika belum ada. Tabel `users` versi lama dan datanya dipertahankan. Tidak ada tabel atau kolom baru di luar skema yang sudah ada.

Migrasi idempoten saat startup:

- `payments.provider_reference` dilebarkan otomatis ke `VARCHAR(512)`. Jika pelebaran gagal, startup berhenti dengan pesan error eksplisit beserta SQL manual (`ALTER TABLE payments MODIFY COLUMN provider_reference VARCHAR(512) NULL;`), bukan sekadar warning yang berisiko memotong URL redirect.
- Indeks `idx_invoices_status_due (status, due_at)`, `idx_memberships_status_end (status, end_date)`, dan `idx_payments_status_method (status, method)` dibuat bila belum ada. Jika dua startup berlomba membuat indeks yang sama, error duplicate key name ditangani idempoten setelah verifikasi indeks memang ada.
- Setelah preflight data legacy lolos, constraint `CHECK` ditambahkan pada tabel lama yang belum memilikinya dan keberadaannya diverifikasi. Kegagalan menambahkan `CHECK` menghentikan startup dengan pesan eksplisit beserta SQL manual, bukan warning yang ditelan diam-diam. Tabel baru langsung dibuat dengan `CHECK` harga/durasi/amount positif, durasi paket dan snapshot invoice 1–120 bulan, harga paket bilangan bulat rupiah, status, dan metode pembayaran.

### Kebijakan data legacy

Setelah migrasi kolom/indeks, aplikasi menjalankan **preflight validasi** atas seluruh data lama sebelum menambahkan `CHECK` pada tabel lama:

- **Data yang melanggar invariant domain/referensi menggagalkan startup secara eksplisit.** Preflight memeriksa harga paket non-bulat/tidak valid, durasi di luar 1–120, nominal invoice/payment tidak valid atau melebihi `DECIMAL(14,2)`, kecocokan nominal setiap payment dengan invoice-nya (termasuk payment non-`PAID`), format `payments.id` sebagai `order_id` Midtrans (1–50 karakter `A-Z a-z 0-9 . _ ~ -`), method/status tidak dikenal, referensi member/plan/invoice/admin yang hilang, status `PAID` tanpa `paid_at`/pembayaran `PAID` yang cocok, email kosong/tidak valid/duplikat tanpa membedakan huruf besar-kecil, serta aturan domain lain. Pesan error menyebut tabel, ID, nilai bermasalah, serta contoh SQL perbaikan/penghapusan dengan escape kutip/backslash. Buat backup terlebih dahulu dan hapus mengikuti urutan foreign key (`payments -> invoices -> memberships -> members -> membership_plans/users`) sebelum menjalankan ulang. Aplikasi berhenti sebelum memuat data, sehingga tidak ada error generik/NPE saat `load()`.
- **Hash password lama** (bukan format `pbkdf2-sha256-v1$`) tidak membuat loader crash dan hanya memunculkan peringatan. Login akun tersebut tetap ditolak dengan pesan generik; gunakan jalur reset admin lewat environment atau reset member lewat menu admin seperti dijelaskan di atas.

## Alur penggunaan

1. Admin login dan menambahkan paket dengan harga rupiah bulat (tanpa desimal, karena nominal QRIS Midtrans harus bulat) dan durasi 1–120 bulan. Nominal maksimal `999999999999.99` sesuai `DECIMAL(14,2)`.
2. Member mendaftar, login, dan memilih paket aktif untuk membuat invoice yang berlaku 24 jam. Harga dan durasi tersimpan di invoice, terlepas dari perubahan paket setelahnya.
3. Member membayar lewat QRIS, atau admin mencatat pembayaran tunai dengan nominal yang sama dengan invoice. Nominal tunai dibandingkan sebagai `BigDecimal` sehingga `100000` dan `100000.00` dianggap sama. Selama pembayaran QRIS belum berstatus final gagal/kedaluwarsa/batal (`FAILED`/`EXPIRED`) atau invoice belum `PAID`, pembayaran tunai ditolak.
4. Setelah invoice lunas, membership mulai aktif atau diperpanjang dari tanggal berakhir sebelumnya. Aktivasi membership hanya bisa terjadi melalui invoice berstatus `PAID` dengan pembayaran `PAID` yang nominalnya cocok.

### Status pembayaran QRIS, rekonsiliasi, dan pembatalan

- Pembayaran QRIS disimpan dulu sebagai baris `payments` berstatus `PENDING` dalam transaksi DB pendek (satu baris per invoice sesuai `UNIQUE(invoice_id)`), dengan `id` pembayaran sekaligus dipakai sebagai `order_id` Midtrans. Validasi konfigurasi/nominal/plan dilakukan sebelum baris `PENDING` dibuat/diubah.
- Panggilan pembuatan transaksi Midtrans, cek status, pembatalan, dan polling dilakukan **di luar transaksi DB**, sehingga row lock `members FOR UPDATE` tidak ditahan selama menunggu jaringan. Pembacaan konteks rekonsiliasi memakai satu query join yang konsisten agar status payment dan invoice tidak tercampur antar snapshot.
- Jika URL redirect berhasil dibuat tetapi penyimpanan `provider_reference` gagal, URL tetap ditampilkan ke pengguna dan kegagalan simpan dilaporkan. URL yang lebih panjang dari 512 karakter tidak disimpan ke kolom (`provider_reference` disimpan `NULL`), tetapi tetap ditampilkan dan **tidak menghalangi finalisasi** pembayaran `PAID` beserta membership.
- Finalisasi (`invoices -> payments -> memberships`) dan sinkronisasi status memakai urutan lock/update yang sama serta transaksi pendek dengan validasi ulang; transaksi juga di-retry terbatas untuk deadlock/lock wait MySQL 1213/1205. Jika pembayaran sudah `PAID` di Midtrans tetapi proses aplikasi sempat crash/timeout, baris `PENDING`/`EXPIRED` tetap tersimpan dan percobaan berikutnya melanjutkan order yang sama. Finalisasi idempoten: memanggil ulang tidak memperpanjang membership dua kali.
- **Status final eksplisit dari gateway** (`deny`, `cancel`, `expire`, `failure`) mengubah baris menjadi `FAILED` terminal (atau finalisasi `PAID` untuk `settlement`/`capture`+`accept`), tanpa melunasi invoice yang gagal. Hanya status final eksplisit ini yang boleh menandai `FAILED`/`EXPIRED`.
- **Error konfigurasi/lokal/auth/HTTP 4xx ambigu/5xx/jaringan** menjadi outcome `ERROR` dan **mempertahankan status `PENDING`**; tidak membuka jalur tunai dan tidak menghapus jalur rekonsiliasi. Saat create order gagal ambigu (termasuk HTTP 4xx duplicate `order_id`), aplikasi mengecek ulang status gateway di luar transaksi: bila `PAID` difinalisasi, bila `PENDING` dibiarkan `PENDING`, dan hanya status final gagal eksplisit yang menjadi `FAILED`.
- Polling berlangsung dengan batas waktu 5 menit, jeda 2 detik, dan backoff hingga 10 detik untuk `IOException`/HTTP 5xx. Batas 5 menit diperiksa di antara panggilan jaringan; satu panggilan HTTP memiliki timeout 30 detik (connect timeout 10 detik), sehingga waktu tempuh total dapat melebihi 5 menit paling lama sekitar durasi satu panggilan HTTP. `not_found` sesaat setelah pembuatan transaksi tidak langsung dianggap gagal. `capture` hanya dianggap lunas jika `fraud_status=accept`; `challenge` tetap `PENDING`.
- Invoice `UNPAID` yang melewati `due_at` dan membership `ACTIVE` yang melewati `end_date` disinkronkan menjadi `EXPIRED` secara idempoten dalam transaksi pendek terpisah tanpa lock member (tidak dipanggil saat lock member dipegang). Pembayaran QRIS `PENDING` untuk invoice kedaluwarsa ikut ditandai `EXPIRED` lokal agar masih bisa direkonsiliasi.
- **Settlement pasca-expired:** menu member **3. Cek pembayaran QRIS tertunda (termasuk invoice kedaluwarsa)** mencari pembayaran QRIS `PENDING`/`EXPIRED` (termasuk invoice `EXPIRED` dan baris tanpa URL). Aplikasi mengecek status ke `PaymentGateway` di luar transaksi DB. Jika gateway menyatakan `PAID`, pembayaran difinalisasi menjadi invoice `PAID` dan membership aktif walau invoice sudah `EXPIRED`. Jika masih `PENDING`/`NOT_FOUND`, status ditampilkan dan pengguna diberi opsi membatalkan. Jika gateway menyatakan gagal final, payment ditandai `FAILED` terminal. Error gateway/konfigurasi menjadi `ERROR` dan status tetap `PENDING`.
- **Pembatalan QRIS:** opsi batal memanggil `PaymentGateway.cancelPayment` (`POST /v2/{order_id}/cancel` untuk Midtrans; mode simulasi/fake menandai batal) di luar transaksi DB. Order yang tidak ditemukan atau yang menurut gateway sudah terminal (`deny`/`cancel`/`expire`/`failure`) dianggap sudah tidak perlu dibatalkan. Setelah berhasil, payment selalu ditandai `FAILED` terminal (termasuk untuk invoice `EXPIRED`) sehingga baris tidak dipilih lagi oleh menu QRIS tertunda dan gateway tidak dipanggil berulang; pembayaran tunai dapat dicatat untuk invoice yang masih `UNPAID`. Pembatalan idempoten. Mode simulasi menolak pembatalan transaksi yang referensinya bukan `SIM-` tanpa mengubah status.

## Test suite

Test suite tidak memakai Maven/Gradle dan dapat dijalankan langsung dengan JDK:

```sh
javac -Xlint:all -cp 'lib/*' -d bin $(find src -name '*.java')
javac -Xlint:all -cp 'bin:lib/*' -d bin-tests $(find tests -name '*.java')
GYMFLOW_DB_URL='jdbc:mysql://127.0.0.1:3307/tubes_pbo' \
GYMFLOW_DB_USER=root GYMFLOW_DB_PASSWORD='' \
java -cp 'bin:bin-tests:lib/*' gymflow.tests.TestSuite
```

Test database membuat database sementara per run (`tubes_pbo_store_test_*` / `tubes_pbo_legacy_test_*`) lalu menghapusnya kembali, sehingga database `tubes_pbo` default tidak dikotori. Test suite mencetak ringkasan `lulus=..., gagal=..., dilewati=...`.

- Jika test database dilewati, suite keluar dengan **exit code non-zero** secara default agar tidak false green. Untuk mengizinkan skip secara eksplisit saat MySQL tidak tersedia, set `ALLOW_SKIP_DB_TESTS=true` **tanpa** menyediakan `GYMFLOW_DB_URL`. Jika `GYMFLOW_DB_URL` disediakan, test database wajib berjalan dan skip tetap dianggap gagal.
- Test suite tidak menghubungi Midtrans nyata dan tidak membutuhkan `SERVER_KEY`.

Isi test suite:

- `MoneyTest`: batas `Money.parse`/validasi nominal (termasuk maksimal `999999999999.99`, desimal, pemisah ribuan).
- `MembershipPlanTest`: validasi paket, membership, invoice/payment, invariant constructor hasil load, penolakan pemasangan payment ke invoice kedua, dan aktivasi dari invoice `PAID`.
- `MidtransServiceTest`: klasifikasi outcome dan parser JSON top-level (key bersarang tidak ikut terbaca).
- `GymFlowAppTest`: kegagalan `refresh()` di `finally` tidak membuat aplikasi crash, error aksi asli tetap dilaporkan saat refresh gagal, EOF (input benar-benar habis tanpa baris `0`) tidak memicu refresh tambahan, serta login akun legacy/email tidak ditemukan/email invalid mengembalikan `null` secara generik.
- `LegacyPreflightTest`: membuat database sementara, mengisi data legacy invalid (termasuk amount payment tidak cocok, format `payments.id` salah, email invalid/duplikat case-insensitive), memastikan startup gagal dengan pesan tabel/ID/nilai/SQL, memastikan pelebaran `provider_reference`, indeks, migrasi bersamaan, dan 9 `CHECK` constraint benar-benar terpasang serta ditegakkan MySQL, dan hash legacy hanya warning.
- `GymFlowStoreTest`: memakai database sementara dan **fake `PaymentGateway`** untuk menguji alur QRIS normal, rekonsiliasi pasca-expired yang idempoten, transaksi `PENDING` tanpa URL, error konfigurasi/`IllegalArgumentException`/HTTP ambigu yang tetap `PENDING` dan memblokir tunai, status final gateway eksplisit yang menjadi `FAILED`, race create `order_id` dengan probe status, URL panjang >512 + `PAID` yang tetap difinalisasi, mode simulasi yang menolak transaksi nyata, pembatalan QRIS idempoten (termasuk invoice `EXPIRED`), `ensureAdmin` bersamaan, dan reset password member.

## Keterbatasan

- Uang memakai `BigDecimal` di domain dan `DECIMAL(14,2)` di DB dengan input tanpa pemisah ribuan; nominal dibatasi maksimal `999999999999.99`, dan harga paket dibatasi bilangan bulat rupiah agar konsisten dengan Midtrans.
- Mode Midtrans nyata (termasuk endpoint cancel dan klasifikasi respons aktualnya) belum diuji otomatis tanpa `SERVER_KEY`; pengujian repositori ini memakai mode simulasi, domain unit test, preflight legacy, dan persistence MySQL dengan fake gateway.
- Mode simulasi tidak boleh dicampur dengan database yang berisi transaksi Midtrans nyata; transaksi non-`SIM-` sengaja tidak difinalisasi/diubah oleh mode simulasi.
- Serialisasi race create mengandalkan probe status gateway setelah kegagalan ambigu, bukan lock DB yang ditahan selama HTTP; perilaku akhir tetap bergantung pada status yang dilaporkan gateway.
