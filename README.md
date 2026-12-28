# GymFlow

Aplikasi desktop buat petugas gym: ngatur member, paket, dan pembayaran membership. Dibuat pakai Java Swing dan MySQL.

## Cara menjalankan

1. Import `database/gymflow.sql` ke MySQL, pilih salah satu:
   - phpMyAdmin atau MySQL Workbench: buka file nya lalu jalankan.
   - PowerShell: `cmd /c "mysql -u root -p < database\gymflow.sql"`
   - CMD, Linux, Mac: `mysql -u root -p < database/gymflow.sql`
   - Kalau sebelumnya sudah punya database `gymflow` versi lama, hapus dulu: `DROP DATABASE gymflow;`
2. Kalau MySQL kalian pakai password, salin `db.properties.contoh` jadi `db.properties` lalu isi passwordnya.
3. Jalankan `buat-jar.bat` (Windows) atau `sh buat-jar.sh` (Linux/Mac). Butuh JDK 17 ke atas.
4. Jalankan `java -jar GymFlow.jar` dari folder ini. Folder `lib` harus ada di sebelah jar nya.

Login awal: `admin@gym.com` / `admin123`

## Fitur

| Tab | Tabel database | Isinya |
| --- | --- | --- |
| Member | `members` | Tambah, edit, hapus, cari, lihat aktif sampai kapan |
| Paket | `membership_plans` | Tambah, edit, hapus, nonaktifkan paket |
| Transaksi | `payments` | Terima bayaran, ubah metode, hapus pembayaran terakhir |
| Petugas | `users` | Tambah, edit, ganti password, hapus akun petugas |

## Alur bayar

1. Petugas pilih member, paket, dan metode.
2. CASH: isi uang yang diterima, nanti muncul kembaliannya. QRIS: cek uangnya sudah masuk, lalu isi nomor referensi.
3. Membership langsung aktif. Kalau masih aktif, disambung dari tanggal berakhir yang lama.

## Dokumentasi

ERD, kamus data, use case, class diagram, dan screenshot ada di [docs](docs/README.md).

## Isi folder src/gymflow

| Folder | Isi |
| --- | --- |
| `model` | Class data dan aturannya |
| `database` | Koneksi dan query (INSERT, SELECT, UPDATE, DELETE) tiap tabel |
| `gui` | Tampilan Swing |

## Materi PBO yang dipakai

| Materi | Contohnya di kode |
| --- | --- |
| Class, objek, constructor | Semua class di `model` |
| Enkapsulasi | Atribut `private`, diubah lewat setter yang ngecek isinya: `Member.setNoHp` |
| Overloading constructor, `this(...)` | `Member`, `User`, `MembershipPlan`, `Payment` |
| Overloading method | `DbMember.getMember()` dan `getMember(keyword)`, `DbUser.editUser` |
| `static` dan `final` | `Rupiah.format`, `User.MIN_PASSWORD`, `final class Rupiah` |
| Asosiasi | `Payment` menyimpan nama dan harga dari `MembershipPlan` (`namaPaket`, `jumlah`) |
| Agregasi | `Payment` punya objek `Member`, `MembershipPlan`, `User` yang dikirim lewat constructor |
| Komposisi | `FrameUtama` membuat sendiri `PanelMember`, `PanelPlan`, `PanelPayment`, `PanelUser` |
| Pewarisan, `super`, `protected` | `CashPayment` dan `QrisPayment` dari `Payment`, semua panel dari `PanelData` |
| Overriding | `getPesanLunas()` di `CashPayment` dan `QrisPayment` |
| Abstract class dan method | `Payment.getMetode()`, `PanelData.muatData()` |
| Interface | `IsiTabel`, dipakai `User`, `Member`, `MembershipPlan`, `Payment` |
| Polimorfisme | `p.getPesanLunas()` di `PanelPayment.bayar`, `panel.muatData()` di `FrameUtama.muatUlang` |
| `instanceof` dan casting | `DbPayment.cekReferensi`, `FrameUtama.muatUlang` |
| Exception buatan sendiri, `throw` | `InputException` |
| `try`, `catch`, `finally`, `throws` | `catch` di semua panel, `finally` di semua class `Db...` |
| ArrayList | `daftar` di semua panel |
| GUI Swing dan JDBC | Package `gui` dan `database` |
