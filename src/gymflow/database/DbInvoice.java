package gymflow.database;

import gymflow.model.Invoice;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;

public class DbInvoice {
  // invoice butuh data member dan paketnya juga, jadi tabelnya di JOIN
  static final String KOLOM = "i.id AS invoice_id, i.invoice_number, i.plan_name_snapshot, "
      + "i.amount AS invoice_amount, i.duration_months_snapshot, i.status AS invoice_status, i.due_at, "
      + DbUser.KOLOM + ", " + DbPlan.KOLOM;
  static final String TABEL = "invoices i JOIN members m ON i.member_id = m.id "
      + "JOIN users u ON m.user_id = u.id JOIN membership_plans p ON i.membership_plan_id = p.id";

  private final Koneksi k = new Koneksi();

  static Invoice bacaInvoice(ResultSet rs) throws SQLException {
    return new Invoice(rs.getInt("invoice_id"), rs.getString("invoice_number"), DbUser.bacaMember(rs),
        DbPlan.bacaPlan(rs), rs.getString("plan_name_snapshot"), rs.getInt("invoice_amount"),
        rs.getInt("duration_months_snapshot"), rs.getString("invoice_status"), rs.getString("due_at"));
  }

  // memberId 0 = invoice semua member
  public ArrayList<Invoice> getInvoice(int memberId) throws SQLException {
    ArrayList<Invoice> daftar = new ArrayList<>();
    Connection conn = k.getConnection();

    // yang lewat jatuh tempo jadi EXPIRED, kecuali QRIS nya masih nunggu di cek admin
    PreparedStatement ps = conn.prepareStatement("UPDATE invoices SET status = 'EXPIRED' "
        + "WHERE status = 'UNPAID' AND due_at < NOW() "
        + "AND id NOT IN (SELECT invoice_id FROM payments WHERE status = 'PENDING')");
    ps.executeUpdate();
    ps.close();

    ps = conn.prepareStatement("SELECT " + KOLOM + " FROM " + TABEL
        + " WHERE ? = 0 OR i.member_id = ? ORDER BY i.id DESC");
    ps.setInt(1, memberId);
    ps.setInt(2, memberId);
    ResultSet rs = ps.executeQuery();
    while (rs.next()) {
      daftar.add(bacaInvoice(rs));
    }
    rs.close();
    ps.close();
    conn.close();
    return daftar;
  }

  public void tambahInvoice(Invoice i) throws SQLException {
    Connection conn = k.getConnection();
    String kueri = "INSERT INTO invoices (member_id, membership_plan_id, invoice_number, plan_name_snapshot, amount, "
        + "duration_months_snapshot, status, issued_at, due_at) "
        + "VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), DATE_ADD(NOW(), INTERVAL 1 DAY))";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setInt(1, i.getMember().getMemberId());
    ps.setInt(2, i.getPlan().getId());
    ps.setString(3, i.getNomor());
    ps.setString(4, i.getNamaPaket());
    ps.setInt(5, i.getJumlah());
    ps.setInt(6, i.getDurasiBulan());
    ps.setString(7, i.getStatus());
    ps.executeUpdate();
    ps.close();
    conn.close();
  }

  // kasih waktu 1 hari lagi buat invoice yang belum dibayar
  public boolean perpanjangJatuhTempo(Invoice i) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("UPDATE invoices SET status = 'UNPAID', "
        + "due_at = DATE_ADD(NOW(), INTERVAL 1 DAY) WHERE id = ? AND status <> 'PAID'");
    ps.setInt(1, i.getId());
    int rowAffected = ps.executeUpdate();
    ps.close();
    conn.close();
    return rowAffected == 1;
  }

  // yang sudah lunas gak boleh dihapus
  public boolean hapusInvoice(Invoice i) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("DELETE FROM invoices WHERE id = ? AND status <> 'PAID'");
    ps.setInt(1, i.getId());
    int rowAffected = ps.executeUpdate();
    ps.close();
    conn.close();
    return rowAffected == 1;
  }
}
