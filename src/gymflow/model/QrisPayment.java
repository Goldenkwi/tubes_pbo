package gymflow.model;

import java.time.LocalDate;

public class QrisPayment extends Payment {
  private String referensi;

  public QrisPayment(Member member, MembershipPlan plan, User petugas, String referensi) {
    super(member, plan, petugas);
    setReferensi(referensi);
  }

  // dari database
  public QrisPayment(int id, Member member, MembershipPlan plan, User petugas, String namaPaket, int jumlah,
      String tanggalBayar, LocalDate mulai, LocalDate berakhir, String referensi) {
    super(id, member, plan, petugas, namaPaket, jumlah, tanggalBayar, mulai, berakhir);
    this.referensi = referensi;
  }

  public QrisPayment(Payment lama, String referensi) {
    super(lama);
    setReferensi(referensi);
  }

  private void setReferensi(String referensi) {
    if (referensi.isBlank()) {
      throw new InputException("Nomor referensi QRIS wajib di isi!");
    }
    this.referensi = referensi.trim();
  }

  @Override
  public String getMetode() {
    return "QRIS";
  }

  @Override
  public String getReferensi() {
    return referensi;
  }

  @Override
  public String getPesanLunas() {
    return super.getPesanLunas() + "\nQRIS diterima, ref: " + referensi;
  }
}
