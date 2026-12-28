package gymflow.database;

import gymflow.model.Member;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;

public class DbMember {
  // aktif_sampai gak disimpan di tabel members, tapi diambil dari pembayaran yang paling akhir
  static final String KOLOM = "m.id AS member_id, m.name AS member_name, m.phone, m.joined_at, "
      + "(SELECT MAX(end_date) FROM payments WHERE member_id = m.id) AS aktif_sampai";

  private final Koneksi k = new Koneksi();

  // dipakai juga sama DbPayment
  static Member bacaMember(ResultSet rs) throws SQLException {
    LocalDate aktifSampai = null;
    if (rs.getString("aktif_sampai") != null) {
      aktifSampai = LocalDate.parse(rs.getString("aktif_sampai"));
    }
    return new Member(rs.getInt("member_id"), rs.getString("member_name"), rs.getString("phone"),
        rs.getString("joined_at"), aktifSampai);
  }

  // semua member
  public ArrayList<Member> getMember() throws SQLException {
    return getMember("");
  }

  // member yang nama atau no HP nya cocok
  public ArrayList<Member> getMember(String keyword) throws SQLException {
    ArrayList<Member> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    try {
      String kueri = "SELECT " + KOLOM + " FROM members m WHERE m.name LIKE ? OR m.phone LIKE ? ORDER BY m.id";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setString(1, "%" + keyword + "%");
      ps.setString(2, "%" + keyword + "%");
      ResultSet rs = ps.executeQuery();
      while (rs.next()) {
        daftar.add(bacaMember(rs));
      }
    } finally {
      conn.close();
    }
    return daftar;
  }

  public void tambahMember(Member m) throws SQLException {
    Connection conn = k.getConnection();
    try {
      String kueri = "INSERT INTO members (name, phone, joined_at) VALUES (?, ?, CURDATE())";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setString(1, m.getNama());
      ps.setString(2, m.getNoHp());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  public void editMember(Member m) throws SQLException {
    Connection conn = k.getConnection();
    try {
      PreparedStatement ps = conn.prepareStatement("UPDATE members SET name = ?, phone = ? WHERE id = ?");
      ps.setString(1, m.getNama());
      ps.setString(2, m.getNoHp());
      ps.setInt(3, m.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  public void hapusMember(Member m) throws SQLException {
    Connection conn = k.getConnection();
    try {
      PreparedStatement ps = conn.prepareStatement("DELETE FROM members WHERE id = ?");
      ps.setInt(1, m.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }
}
