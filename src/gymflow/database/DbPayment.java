package gymflow.database;

import gymflow.model.CashPayment;
import gymflow.model.InputException;
import gymflow.model.Member;
import gymflow.model.MembershipPlan;
import gymflow.model.Payment;
import gymflow.model.QrisPayment;
import gymflow.model.User;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;

public class DbPayment {
  private final Koneksi k = new Koneksi();

  public ArrayList<Payment> getPayment() throws SQLException {
    ArrayList<Payment> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    try {
      // JOIN ke 3 tabel karena pembayaran butuh data member, paket, dan petugasnya
      String kueri = "SELECT py.id, py.plan_name AS nama_paket, py.method, py.reference, py.amount, py.paid_at, "
          + "py.start_date, py.end_date, u.id AS user_id, u.name AS user_name, u.email, "
          + DbMember.KOLOM + ", " + DbPlan.KOLOM
          + " FROM payments py JOIN members m ON py.member_id = m.id "
          + "JOIN membership_plans p ON py.plan_id = p.id "
          + "JOIN users u ON py.user_id = u.id ORDER BY py.id DESC";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ResultSet rs = ps.executeQuery();
      while (rs.next()) {
        daftar.add(bacaPayment(rs));
      }
    } finally {
      conn.close();
    }
    return daftar;
  }

  // class nya dipilih dari kolom method
  private Payment bacaPayment(ResultSet rs) throws SQLException {
    int id = rs.getInt("id");
    Member member = DbMember.bacaMember(rs);
    MembershipPlan plan = DbPlan.bacaPlan(rs);
    User petugas = new User(rs.getInt("user_id"), rs.getString("user_name"), rs.getString("email"));
    String namaPaket = rs.getString("nama_paket");
    int jumlah = rs.getInt("amount");
    String tanggal = rs.getString("paid_at");
    LocalDate mulai = LocalDate.parse(rs.getString("start_date"));
    LocalDate berakhir = LocalDate.parse(rs.getString("end_date"));

    switch (rs.getString("method")) {
      case "CASH":
        return new CashPayment(id, member, plan, petugas, namaPaket, jumlah, tanggal, mulai, berakhir);
      case "QRIS":
        return new QrisPayment(id, member, plan, petugas, namaPaket, jumlah, tanggal, mulai, berakhir,
            rs.getString("reference"));
      default:
        throw new SQLException("Metode " + rs.getString("method") + " gak dikenal");
    }
  }

  // p bisa CashPayment atau QrisPayment, isinya ngikutin class aslinya
  public void tambahPayment(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    try {
      cekReferensi(conn, p);
      String kueri = "INSERT INTO payments (member_id, plan_id, user_id, plan_name, method, reference, amount, "
          + "paid_at, start_date, end_date) VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), ?, ?)";
      PreparedStatement ps = conn.prepareStatement(kueri);
      ps.setInt(1, p.getMember().getId());
      ps.setInt(2, p.getPlan().getId());
      ps.setInt(3, p.getPetugas().getId());
      ps.setString(4, p.getNamaPaket());
      ps.setString(5, p.getMetode());
      ps.setString(6, p.getReferensi());
      ps.setInt(7, p.getJumlah());
      ps.setString(8, p.getMulai().toString());
      ps.setString(9, p.getBerakhir().toString());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  // yang boleh di edit cuma metode dan nomor referensi
  public void editPayment(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    try {
      cekReferensi(conn, p);
      PreparedStatement ps = conn.prepareStatement("UPDATE payments SET method = ?, reference = ? WHERE id = ?");
      ps.setString(1, p.getMetode());
      ps.setString(2, p.getReferensi());
      ps.setInt(3, p.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  // Cuma pembayaran terakhir member yang boleh dihapus.
  // Kalau yang tengah dihapus, masa aktifnya jadi bolong.
  public void hapusPayment(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    try {
      PreparedStatement ps = conn.prepareStatement("SELECT MAX(id) AS terakhir FROM payments WHERE member_id = ?");
      ps.setInt(1, p.getMember().getId());
      ResultSet rs = ps.executeQuery();
      rs.next();
      if (rs.getInt("terakhir") != p.getId()) {
        throw new InputException("Yang bisa dihapus cuma pembayaran terakhir " + p.getMember().getNama() + "!");
      }

      ps = conn.prepareStatement("DELETE FROM payments WHERE id = ?");
      ps.setInt(1, p.getId());
      ps.executeUpdate();
    } finally {
      conn.close();
    }
  }

  // satu bukti QRIS gak boleh dipakai 2 kali
  private void cekReferensi(Connection conn, Payment p) throws SQLException {
    if (p instanceof QrisPayment) {
      PreparedStatement ps = conn
          .prepareStatement("SELECT id FROM payments WHERE method = 'QRIS' AND reference = ? AND id <> ?");
      ps.setString(1, p.getReferensi());
      ps.setInt(2, p.getId());
      ResultSet rs = ps.executeQuery();
      if (rs.next()) {
        throw new InputException("Nomor referensi " + p.getReferensi() + " sudah pernah dipakai!");
      }
    }
  }
}
