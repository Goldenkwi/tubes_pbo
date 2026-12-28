package gymflow.database;

import gymflow.model.AdminGym;
import gymflow.model.Member;
import gymflow.model.User;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;

public class DbUser {
  // dipakai juga sama DbInvoice, DbPayment dan DbMembership waktu JOIN
  static final String KOLOM = "u.id AS user_id, u.name AS user_name, u.email, m.id AS member_id, m.joined_at";

  private final Koneksi k = new Koneksi();

  static Member bacaMember(ResultSet rs) throws SQLException {
    return new Member(rs.getInt("user_id"), rs.getString("user_name"), rs.getString("email"),
        rs.getInt("member_id"), rs.getString("joined_at"));
  }

  public User login(String email, String password) throws SQLException {
    Connection conn = k.getConnection();
    String kueri = "SELECT " + KOLOM + ", u.role FROM users u LEFT JOIN members m ON m.user_id = u.id "
        + "WHERE u.email = ? AND u.password_hash = SHA2(?, 256)";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setString(1, email.trim());
    ps.setString(2, password);
    ResultSet rs = ps.executeQuery();

    User user = null;
    if (rs.next()) {
      if (rs.getString("role").equals("admin")) {
        user = new AdminGym(rs.getInt("user_id"), rs.getString("user_name"), rs.getString("email"));
      } else {
        user = bacaMember(rs);
      }
    }
    rs.close();
    ps.close();
    conn.close();

    if (user == null) {
      throw new IllegalArgumentException("Email atau password salah!");
    }
    return user;
  }

  // keyword kosong = tampil semua
  public ArrayList<Member> getMember(String keyword) throws SQLException {
    ArrayList<Member> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    String kueri = "SELECT " + KOLOM + " FROM users u JOIN members m ON m.user_id = u.id "
        + "WHERE u.name LIKE ? OR u.email LIKE ? ORDER BY m.id";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setString(1, "%" + keyword + "%");
    ps.setString(2, "%" + keyword + "%");
    ResultSet rs = ps.executeQuery();
    while (rs.next()) {
      daftar.add(bacaMember(rs));
    }
    rs.close();
    ps.close();
    conn.close();
    return daftar;
  }

  public void tambahMember(Member m, String password) throws SQLException {
    User.cekPassword(password);
    Connection conn = k.getConnection();
    String kueriUser = "INSERT INTO users (email, name, password_hash, role) VALUES (?, ?, SHA2(?, 256), ?)";
    PreparedStatement ps = conn.prepareStatement(kueriUser);
    ps.setString(1, m.getEmail());
    ps.setString(2, m.getNama());
    ps.setString(3, password);
    ps.setString(4, m.getRole());
    ps.executeUpdate();
    ps.close();

    // LAST_INSERT_ID() = id user yang barusan dibuat di atas
    ps = conn.prepareStatement("INSERT INTO members (user_id, joined_at) VALUES (LAST_INSERT_ID(), CURDATE())");
    ps.executeUpdate();
    ps.close();
    conn.close();
  }

  public void editMember(Member m) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("UPDATE users SET name = ?, email = ? WHERE id = ?");
    ps.setString(1, m.getNama());
    ps.setString(2, m.getEmail());
    ps.setInt(3, m.getId());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }

  public void resetPassword(Member m, String passwordBaru) throws SQLException {
    User.cekPassword(passwordBaru);
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("UPDATE users SET password_hash = SHA2(?, 256) WHERE id = ?");
    ps.setString(1, passwordBaru);
    ps.setInt(2, m.getId());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }

  // data di tabel members ikut kehapus karena ON DELETE CASCADE
  public void hapusMember(Member m) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE id = ? AND role = 'user'");
    ps.setInt(1, m.getId());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }
}
