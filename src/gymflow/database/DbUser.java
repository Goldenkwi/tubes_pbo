package gymflow.database;

import gymflow.model.InputException;
import gymflow.model.User;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;

public class DbUser {
  private final Koneksi k = new Koneksi();

  public User login(String email, String password) throws SQLException {
    Connection conn = k.getConnection();
    // finally selalu dijalankan, jadi koneksi pasti ditutup walaupun query nya error
    try {
      String kueri = "SELECT id, name, email FROM users WHERE email = ? AND password_hash = SHA2(?, 256)";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setString(1, email.trim());
      ps.setString(2, password);
      ResultSet rs = ps.executeQuery();
      if (!rs.next()) {
        throw new InputException("Email atau password salah!");
      }
      return new User(rs.getInt("id"), rs.getString("name"), rs.getString("email"));
    } finally {
      conn.close();
    }
  }

  public ArrayList<User> getUser() throws SQLException {
    ArrayList<User> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    try {
      PreparedStatement ps = conn.prepareStatement("SELECT id, name, email FROM users ORDER BY id");
      ResultSet rs = ps.executeQuery();
      while (rs.next()) {
        daftar.add(new User(rs.getInt("id"), rs.getString("name"), rs.getString("email")));
      }
    } finally {
      conn.close();
    }
    return daftar;
  }

  public void tambahUser(User u, String password) throws SQLException {
    User.cekPassword(password);
    Connection conn = k.getConnection();
    try {
      String kueri = "INSERT INTO users (email, name, password_hash) VALUES (?, ?, SHA2(?, 256))";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setString(1, u.getEmail());
      ps.setString(2, u.getNama());
      ps.setString(3, password);
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  // edit tanpa ganti password
  public void editUser(User u) throws SQLException {
    Connection conn = k.getConnection();
    try {
      PreparedStatement ps = conn.prepareStatement("UPDATE users SET name = ?, email = ? WHERE id = ?");
      ps.setString(1, u.getNama());
      ps.setString(2, u.getEmail());
      ps.setInt(3, u.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  // edit sekalian ganti password
  public void editUser(User u, String passwordBaru) throws SQLException {
    User.cekPassword(passwordBaru);
    Connection conn = k.getConnection();
    try {
      String kueri = "UPDATE users SET name = ?, email = ?, password_hash = SHA2(?, 256) WHERE id = ?";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setString(1, u.getNama());
      ps.setString(2, u.getEmail());
      ps.setString(3, passwordBaru);
      ps.setInt(4, u.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  public void hapusUser(User u) throws SQLException {
    Connection conn = k.getConnection();
    try {
      PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE id = ?");
      ps.setInt(1, u.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }
}
