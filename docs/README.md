# Dokumentasi GymFlow

Gambar tersedia dalam PNG (buat laporan) dan SVG (bisa diperbesar tanpa pecah).

## Use case

![Use case](use-case.png)

| Use case | Tab | Penjelasan |
| --- | --- | --- |
| Login | - | Petugas masuk pakai email dan password |
| Kelola member | Member | Tambah, lihat, cari, edit, hapus member |
| Cek masa aktif member | Member | Lihat kolom Aktif Sampai dan Status |
| Kelola paket | Paket | Tambah, lihat, edit, hapus, nonaktifkan paket |
| Terima pembayaran | Transaksi | Catat pembayaran CASH atau QRIS |
| Ubah metode pembayaran | Transaksi | Perbaiki metode atau nomor referensi yang salah |
| Hapus pembayaran terakhir | Transaksi | Batalkan pembayaran terakhir seorang member |
| Kelola petugas | Petugas | Tambah, lihat, edit, hapus akun, ganti password |

## Alur pembayaran

![Alur pembayaran](alur-pembayaran.png)

## ERD

![ERD](erd.png)

### Relasi

| Dari | Ke | Relasi | Foreign key | Artinya |
| --- | --- | --- | --- | --- |
| `members` | `payments` | 1 : 0..* | `payments.member_id` | Satu member bisa bayar berkali-kali |
| `membership_plans` | `payments` | 1 : 0..* | `payments.plan_id` | Satu paket bisa dibeli berkali-kali |
| `users` | `payments` | 1 : 0..* | `payments.user_id` | Satu petugas bisa mencatat banyak pembayaran |

## Kamus data

Semua kolom wajib diisi (`NOT NULL`).

### `users` (data petugas)

| Kolom | Tipe | Kunci | Keterangan |
| --- | --- | --- | --- |
| `id` | INT | PK | Dibuat otomatis |
| `email` | VARCHAR(100) | UNIQUE | Dipakai untuk login |
| `name` | VARCHAR(100) | | Nama petugas |
| `password_hash` | VARCHAR(64) | | Hasil `SHA2(password, 256)` |

### `members` (data master)

| Kolom | Tipe | Kunci | Keterangan |
| --- | --- | --- | --- |
| `id` | INT | PK | Dibuat otomatis |
| `name` | VARCHAR(100) | | Nama member |
| `phone` | VARCHAR(20) | UNIQUE | 10 sampai 15 angka |
| `joined_at` | DATE | | Tanggal didaftarkan |

### `membership_plans` (data master)

| Kolom | Tipe | Kunci | Keterangan |
| --- | --- | --- | --- |
| `id` | INT | PK | Dibuat otomatis |
| `name` | VARCHAR(100) | UNIQUE | Nama paket |
| `type` | VARCHAR(50) | | Contoh: Reguler, VIP |
| `price` | INT | | Harga dalam rupiah |
| `duration_months` | INT | | Lama paket, 1 sampai 120 bulan |
| `is_active` | BOOLEAN | | Kalau FALSE, paket gak dijual lagi |

### `payments` (data transaksi)

| Kolom | Tipe | Kunci | Keterangan |
| --- | --- | --- | --- |
| `id` | INT | PK | Dibuat otomatis |
| `member_id` | INT | FK | Siapa yang beli |
| `plan_id` | INT | FK | Paket yang dibeli |
| `user_id` | INT | FK | Petugas yang mencatat |
| `plan_name` | VARCHAR(100) | | Nama paket waktu dibeli |
| `method` | VARCHAR(20) | | `CASH` atau `QRIS` |
| `reference` | VARCHAR(100) | | Nomor referensi QRIS, `-` kalau CASH |
| `amount` | INT | | Harga paket waktu dibeli |
| `paid_at` | DATETIME | | Waktu bayar |
| `start_date` | DATE | | Tanggal mulai aktif |
| `end_date` | DATE | | Tanggal berakhir |

## Class diagram

### Package model

![Class diagram model](class-diagram-model.png)

### Package gui dan database

![Class diagram gui dan database](class-diagram-gui-database.png)

## Tampilan aplikasi

![Login](tampilan-login.png)
![Member](tampilan-member.png)
![Paket](tampilan-paket.png)
![Transaksi](tampilan-transaksi.png)
![Petugas](tampilan-petugas.png)
