package gymflow.database;

import gymflow.model.MembershipPlan;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;

public class DbPlan {
  static final String KOLOM = "p.id AS plan_id, p.name AS plan_name, p.type, p.price, p.duration_months, p.is_active";

  private final Koneksi k = new Koneksi();

  static MembershipPlan bacaPlan(ResultSet rs) throws SQLException {
    return new MembershipPlan(rs.getInt("plan_id"), rs.getString("plan_name"), rs.getString("type"),
        rs.getInt("price"), rs.getInt("duration_months"), rs.getBoolean("is_active"));
  }

  public ArrayList<MembershipPlan> getPlan() throws SQLException {
    ArrayList<MembershipPlan> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("SELECT " + KOLOM + " FROM membership_plans p ORDER BY p.id");
    ResultSet rs = ps.executeQuery();
    while (rs.next()) {
      daftar.add(bacaPlan(rs));
    }
    rs.close();
    ps.close();
    conn.close();
    return daftar;
  }

  public ArrayList<MembershipPlan> getPlanAktif() throws SQLException {
    ArrayList<MembershipPlan> aktif = new ArrayList<>();
    for (MembershipPlan p : getPlan()) {
      if (p.isAktif()) {
        aktif.add(p);
      }
    }
    return aktif;
  }

  public void tambahPlan(MembershipPlan p) throws SQLException {
    Connection conn = k.getConnection();
    String kueri = "INSERT INTO membership_plans (name, type, price, duration_months, is_active) VALUES (?, ?, ?, ?, ?)";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setString(1, p.getNama());
    ps.setString(2, p.getTipe());
    ps.setInt(3, p.getHarga());
    ps.setInt(4, p.getDurasiBulan());
    ps.setBoolean(5, p.isAktif());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }

  public void editPlan(MembershipPlan p) throws SQLException {
    Connection conn = k.getConnection();
    String kueri = "UPDATE membership_plans SET name = ?, type = ?, price = ?, duration_months = ?, is_active = ? WHERE id = ?";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setString(1, p.getNama());
    ps.setString(2, p.getTipe());
    ps.setInt(3, p.getHarga());
    ps.setInt(4, p.getDurasiBulan());
    ps.setBoolean(5, p.isAktif());
    ps.setInt(6, p.getId());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }

  public void hapusPlan(MembershipPlan p) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("DELETE FROM membership_plans WHERE id = ?");
    ps.setInt(1, p.getId());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }
}
