package gymflow.model;

import java.time.LocalDate;

public class Member implements IsiTabel {
  private int id;
  private String nama;
  private String noHp;
  private String tanggalGabung;
  private LocalDate aktifSampai; // null = belum pernah beli paket

  // member baru, id nya nanti dibuat database
  public Member(String nama, String noHp) {
    this(0, nama, noHp, null, null);
  }

  public Member(int id, String nama, String noHp, String tanggalGabung, LocalDate aktifSampai) {
    this.id = id;
    setNama(nama);
    setNoHp(noHp);
    this.tanggalGabung = tanggalGabung;
    this.aktifSampai = aktifSampai;
  }

  public boolean isAktif() {
    return aktifSampai != null && LocalDate.now().isBefore(aktifSampai);
  }

  public int getId() {
    return id;
  }

  public String getNama() {
    return nama;
  }

  public void setNama(String nama) {
    if (nama.isBlank()) {
      throw new InputException("Nama wajib di isi!");
    }
    this.nama = nama.trim();
  }

  public String getNoHp() {
    return noHp;
  }

  public void setNoHp(String noHp) {
    // cuma boleh angka, panjangnya 10 sampai 15
    if (!noHp.trim().matches("[0-9]{10,15}")) {
      throw new InputException("No HP harus 10 sampai 15 angka!");
    }
    this.noHp = noHp.trim();
  }

  public String getTanggalGabung() {
    return tanggalGabung;
  }

  public LocalDate getAktifSampai() {
    return aktifSampai;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { id, nama, noHp, tanggalGabung, aktifSampai, isAktif() ? "Aktif" : "Tidak aktif" };
  }

  // tulisan yang muncul di combo box
  @Override
  public String toString() {
    return nama + " (" + noHp + ")";
  }
}
