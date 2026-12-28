# GymFlow

Aplikasi desktop buat ngatur membership gym. Dibuat pakai Java Swing dan MySQL.

## Cara menjalankan

1. Import `database/gymflow.sql` ke MySQL, pilih salah satu:
   - phpMyAdmin atau MySQL Workbench: buka file nya lalu jalankan.
   - PowerShell: `cmd /c "mysql -u root -p < database\gymflow.sql"`
   - CMD, Linux, Mac: `mysql -u root -p < database/gymflow.sql`
2. Kalau MySQL kalian pakai password, salin `db.properties.contoh` jadi `db.properties` lalu isi passwordnya.
3. Jalankan `buat-jar.bat` (Windows) atau `sh buat-jar.sh` (Linux/Mac). Butuh JDK 17 ke atas.
4. Jalankan `java -jar GymFlow.jar` dari folder ini. Folder `lib` harus ada di sebelah jar nya.

Login admin awal: `admin@gym.com` / `admin123`

## Fitur

| Admin | Member |
| --- | --- |
| Tambah, edit, hapus, cari member, reset password | Daftar dan login |
| Tambah, edit, hapus paket | Lihat dan beli paket |
| Buat invoice, terima bayar tunai | Kirim bukti bayar QRIS |
| Konfirmasi atau tolak QRIS | Lihat riwayat pembayaran |
| Ubah dan hapus membership | Lihat masa aktif membership |

## Alur bayar

1. Member beli paket, invoice dibuat dengan status `UNPAID` dan berlaku 24 jam.
2. Bayarnya ada dua cara:
   - Tunai: admin catat uangnya, langsung `PAID`.
   - QRIS: member kirim nomor referensi (`PENDING`), lalu admin cek dan konfirmasi jadi `PAID`.
3. Begitu `PAID`, membership aktif. Kalau masih aktif, masa aktifnya ditambah dari tanggal berakhir yang lama.

## Isi folder src/gymflow

| Folder | Isi |
| --- | --- |
| `model` | Class data: User, Member, AdminGym, MembershipPlan, Membership, Invoice, Payment |
| `database` | Koneksi dan query (INSERT, SELECT, UPDATE, DELETE) tiap tabel |
| `gui` | Tampilan Swing |

## Konsep PBO yang dipakai

| Konsep | Contohnya |
| --- | --- |
| Enkapsulasi | Atribut `private`/`protected`, diambil lewat getter |
| Pewarisan | `Member` dan `AdminGym` dari `User`, `CashPayment` dan `QrisPayment` dari `Payment` |
| Abstract class | `User`, `Payment`, `PanelData`, `FrameUtama` |
| Interface | `IsiTabel`, dipakai semua data yang tampil di tabel |
| Polimorfisme | `isLangsungLunas()` di `DbPayment.tambahPayment`, `muatData()` di `FrameUtama.muatUlang` |
| Asosiasi | `Invoice` punya `Member` dan `MembershipPlan`, `Payment` punya `Invoice` |
| Eksepsi | `throw` di constructor model, `try-catch` di panel |
