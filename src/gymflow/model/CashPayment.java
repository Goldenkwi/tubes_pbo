package gymflow.model;

import java.time.LocalDate;

public class CashPayment extends Payment {
  private int kembalian;

  public CashPayment(Member member, MembershipPlan plan, User petugas, int uangDiterima) {
    super(member, plan, petugas);
    if (uangDiterima < jumlah) {
      throw new InputException("Uangnya kurang " + Rupiah.format(jumlah - uangDiterima) + "!");
    }
    this.kembalian = uangDiterima - jumlah;
  }

  // dari database, kembaliannya gak disimpan
  public CashPayment(int id, Member member, MembershipPlan plan, User petugas, String namaPaket, int jumlah,
      String tanggalBayar, LocalDate mulai, LocalDate berakhir) {
    super(id, member, plan, petugas, namaPaket, jumlah, tanggalBayar, mulai, berakhir);
  }

  public CashPayment(Payment lama) {
    super(lama);
  }

  @Override
  public String getMetode() {
    return "CASH";
  }

  @Override
  public String getReferensi() {
    return "-";
  }

  @Override
  public String getPesanLunas() {
    return super.getPesanLunas() + "\nKembalian: " + Rupiah.format(kembalian);
  }
}
