package gymflow.database;

import gymflow.model.Invoice;
import gymflow.model.Membership;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;

public class DbMembership {
  private static final String SELECT = "SELECT ms.id AS membership_id, ms.start_date, ms.end_date, "
      + DbUser.KOLOM + ", " + DbPlan.KOLOM + " FROM memberships ms JOIN members m ON ms.member_id = m.id "
      + "JOIN users u ON m.user_id = u.id JOIN membership_plans p ON ms.membership_plan_id = p.id";

  private final Koneksi k = new Koneksi();

  private Membership bacaMembership(ResultSet rs) throws SQLException {
    return new Membership(rs.getInt("membership_id"), DbUser.bacaMember(rs), DbPlan.bacaPlan(rs),
        LocalDate.parse(rs.getString("start_date")), LocalDate.parse(rs.getString("end_date")));
  }

  public ArrayList<Membership> getMembership() throws SQLException {
    ArrayList<Membership> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    PreparedStatement ps = conn
        .prepareStatement("UPDATE memberships SET status = 'EXPIRED' WHERE end_date <= CURDATE()");
    ps.executeUpdate();
    ps.close();

    ps = conn.prepareStatement(SELECT + " ORDER BY ms.id");
    ResultSet rs = ps.executeQuery();
    while (rs.next()) {
      daftar.add(bacaMembership(rs));
    }
    rs.close();
    ps.close();
    conn.close();
    return daftar;
  }

  // hasilnya null kalau member belum pernah punya membership
  public Membership cariMembership(int memberId) throws SQLException {
    Connection conn = k.getConnection();
    Membership hasil = cariMembership(conn, memberId);
    conn.close();
    return hasil;
  }

  private Membership cariMembership(Connection conn, int memberId) throws SQLException {
    PreparedStatement ps = conn.prepareStatement(SELECT + " WHERE ms.member_id = ?");
    ps.setInt(1, memberId);
    ResultSet rs = ps.executeQuery();
    Membership hasil = null;
    if (rs.next()) {
      hasil = bacaMembership(rs);
    }
    rs.close();
    ps.close();
    return hasil;
  }

  // dipanggil DbPayment waktu invoice lunas, makanya koneksinya dikirim dari sana
  void aktifkan(Connection conn, Invoice i) throws SQLException {
    Membership ms = cariMembership(conn, i.getMember().getMemberId());
    if (ms == null) {
      ms = new Membership(i.getMember(), i.getPlan(), i.getDurasiBulan());
      String kueri = "INSERT INTO memberships (member_id, membership_plan_id, start_date, end_date, status) VALUES (?, ?, ?, ?, ?)";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setInt(1, ms.getMember().getMemberId());
      ps.setInt(2, ms.getPlan().getId());
      ps.setString(3, ms.getMulai().toString());
      ps.setString(4, ms.getBerakhir().toString());
      ps.setString(5, ms.getStatus());
      ps.executeUpdate();
      ps.close();
    } else {
      ms.perpanjang(i.getPlan(), i.getDurasiBulan());
      simpan(conn, ms);
    }
  }

  public void editMembership(Membership ms) throws SQLException {
    Connection conn = k.getConnection();
    simpan(conn, ms);
    conn.close();
  }

  private void simpan(Connection conn, Membership ms) throws SQLException {
    String kueri = "UPDATE memberships SET membership_plan_id = ?, start_date = ?, end_date = ?, status = ? WHERE id = ?";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setInt(1, ms.getPlan().getId());
    ps.setString(2, ms.getMulai().toString());
    ps.setString(3, ms.getBerakhir().toString());
    ps.setString(4, ms.getStatus());
    ps.setInt(5, ms.getId());
    ps.executeUpdate();
    ps.close();
  }

  public void hapusMembership(Membership ms) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("DELETE FROM memberships WHERE id = ?");
    ps.setInt(1, ms.getId());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }
}
