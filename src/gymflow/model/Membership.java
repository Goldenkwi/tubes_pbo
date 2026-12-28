package gymflow.model;

import java.time.LocalDate;

public class Membership implements IsiTabel {
  private int id;
  private Member member;
  private MembershipPlan plan;
  private LocalDate mulai;
  private LocalDate berakhir;

  // membership baru, mulai dari hari ini
  public Membership(Member member, MembershipPlan plan, int durasiBulan) {
    this.member = member;
    this.plan = plan;
    this.mulai = LocalDate.now();
    this.berakhir = mulai.plusMonths(durasiBulan);
  }

  // dari database
  public Membership(int id, Member member, MembershipPlan plan, LocalDate mulai, LocalDate berakhir) {
    this.id = id;
    this.member = member;
    this.plan = plan;
    this.mulai = mulai;
    this.berakhir = berakhir;
  }

  public void perpanjang(MembershipPlan planBaru, int durasiBulan) {
    if (getStatus().equals("ACTIVE")) {
      // masih aktif, jadi ditambah dari tanggal berakhir yang lama
      berakhir = berakhir.plusMonths(durasiBulan);
    } else {
      // sudah habis, jadi mulai lagi dari hari ini
      mulai = LocalDate.now();
      berakhir = mulai.plusMonths(durasiBulan);
    }
    plan = planBaru;
  }

  public String getStatus() {
    if (LocalDate.now().isBefore(berakhir)) {
      return "ACTIVE";
    }
    return "EXPIRED";
  }

  public void setBerakhir(LocalDate berakhir) {
    if (berakhir.isBefore(mulai)) {
      throw new IllegalArgumentException("Tanggal berakhir gak boleh sebelum tanggal mulai!");
    }
    this.berakhir = berakhir;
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

  public LocalDate getMulai() {
    return mulai;
  }

  public LocalDate getBerakhir() {
    return berakhir;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { id, member.getNama(), plan.getNama(), mulai, berakhir, getStatus() };
  }
}
