package gymflow.model;

public class Invoice implements IsiTabel {
  private int id;
  private String nomor;
  private Member member;
  private MembershipPlan plan;
  private String namaPaket;
  private int jumlah;
  private int durasiBulan;
  private String status;
  private String jatuhTempo;

  // invoice baru, data paketnya disalin
  public Invoice(Member member, MembershipPlan plan) {
    if (!plan.isAktif()) {
      throw new IllegalArgumentException("Paket " + plan.getNama() + " lagi gak aktif!");
    }
    this.nomor = "INV-" + System.currentTimeMillis();
    this.member = member;
    this.plan = plan;
    this.namaPaket = plan.getNama();
    this.jumlah = plan.getHarga();
    this.durasiBulan = plan.getDurasiBulan();
    this.status = "UNPAID";
  }

  // dari database
  public Invoice(int id, String nomor, Member member, MembershipPlan plan, String namaPaket, int jumlah,
      int durasiBulan, String status, String jatuhTempo) {
    this.id = id;
    this.nomor = nomor;
    this.member = member;
    this.plan = plan;
    this.namaPaket = namaPaket;
    this.jumlah = jumlah;
    this.durasiBulan = durasiBulan;
    this.status = status;
    this.jatuhTempo = jatuhTempo;
  }

  public int getId() {
    return id;
  }

  public String getNomor() {
    return nomor;
  }

  public Member getMember() {
    return member;
  }

  public MembershipPlan getPlan() {
    return plan;
  }

  public String getNamaPaket() {
    return namaPaket;
  }

  public int getJumlah() {
    return jumlah;
  }

  public int getDurasiBulan() {
    return durasiBulan;
  }

  public String getStatus() {
    return status;
  }

  public String getJatuhTempo() {
    return jatuhTempo;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { nomor, member.getNama(), namaPaket, Rupiah.format(jumlah), status, jatuhTempo };
  }
}
