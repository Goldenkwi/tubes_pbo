package gymflow.model;

import java.time.LocalDate;

public abstract class Payment implements IsiTabel {
  protected int id;
  protected Member member;
  protected MembershipPlan plan;
  protected User petugas;
  protected String namaPaket;
  protected int jumlah;
  protected String tanggalBayar;
  protected LocalDate mulai;
  protected LocalDate berakhir;

  // pembayaran baru
  public Payment(Member member, MembershipPlan plan, User petugas) {
    this.member = member;
    this.plan = plan;
    this.petugas = petugas;
    this.namaPaket = plan.getNama();
    this.jumlah = plan.getHarga();

    // masih aktif = disambung dari tanggal berakhir, jadi sisa harinya gak hangus
    if (member.isAktif()) {
      this.mulai = member.getAktifSampai();
    } else {
      this.mulai = LocalDate.now();
    }
    this.berakhir = mulai.plusMonths(plan.getDurasiBulan());
  }

  // dari database
  public Payment(int id, Member member, MembershipPlan plan, User petugas, String namaPaket, int jumlah,
      String tanggalBayar, LocalDate mulai, LocalDate berakhir) {
    this.id = id;
    this.member = member;
    this.plan = plan;
    this.petugas = petugas;
    this.namaPaket = namaPaket;
    this.jumlah = jumlah;
    this.tanggalBayar = tanggalBayar;
    this.mulai = mulai;
    this.berakhir = berakhir;
  }

  // salin pembayaran lama, dipakai waktu ganti metode
  public Payment(Payment lama) {
    this(lama.id, lama.member, lama.plan, lama.petugas, lama.namaPaket, lama.jumlah, lama.tanggalBayar, lama.mulai,
        lama.berakhir);
  }

  public abstract String getMetode();

  public abstract String getReferensi();

  // class anak nambahin info nya sendiri
  public String getPesanLunas() {
    return "Lunas! " + member.getNama() + " aktif sampai " + berakhir;
  }

  public int getId() {
    return id;
  }

  public Member getMember() {
    return member;
  }

  public MembershipPlan getPlan() {
    return plan;
  }

  public User getPetugas() {
    return petugas;
  }

  public String getNamaPaket() {
    return namaPaket;
  }

  public int getJumlah() {
    return jumlah;
  }

  public LocalDate getMulai() {
    return mulai;
  }

  public LocalDate getBerakhir() {
    return berakhir;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { tanggalBayar, member.getNama(), namaPaket, Rupiah.format(jumlah), getMetode(),
        getReferensi(), mulai, berakhir, petugas.getNama() };
  }
}
