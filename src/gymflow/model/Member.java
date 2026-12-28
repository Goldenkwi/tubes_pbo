package gymflow.model;

public class Member extends User implements IsiTabel {
  private int memberId;
  private String tanggalGabung;

  // dipakai waktu daftar, id nya nanti dibuat database
  public Member(String nama, String email) {
    super(0, nama, email);
  }

  // dipakai waktu ambil data dari database
  public Member(int id, String nama, String email, int memberId, String tanggalGabung) {
    super(id, nama, email);
    this.memberId = memberId;
    this.tanggalGabung = tanggalGabung;
  }

  @Override
  public String getRole() {
    return "user";
  }

  public int getMemberId() {
    return memberId;
  }

  public String getTanggalGabung() {
    return tanggalGabung;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { memberId, nama, email, tanggalGabung };
  }
}
