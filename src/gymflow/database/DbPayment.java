package gymflow.database;

import gymflow.model.AdminGym;
import gymflow.model.CashPayment;
import gymflow.model.Invoice;
import gymflow.model.Payment;
import gymflow.model.QrisPayment;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;

public class DbPayment {
  private final Koneksi k = new Koneksi();
  private final DbMembership dbMembership = new DbMembership();

  // memberId 0 = pembayaran semua member
  public ArrayList<Payment> getPayment(int memberId) throws SQLException {
    ArrayList<Payment> daftar = new ArrayList<>();
    Connection conn = k.getConnection();
    String kueri = "SELECT py.id AS payment_id, py.method, py.provider, py.provider_reference, "
        + "py.amount AS payment_amount, py.status AS payment_status, py.paid_at, "
        + "a.id AS admin_id, a.name AS admin_name, a.email AS admin_email, " + DbInvoice.KOLOM
        + " FROM payments py JOIN (" + DbInvoice.TABEL + ") ON py.invoice_id = i.id "
        + "LEFT JOIN users a ON py.recorded_by_user_id = a.id "
        + "WHERE ? = 0 OR i.member_id = ? ORDER BY py.id DESC";
    PreparedStatement ps = conn.prepareStatement(kueri);
    ps.setInt(1, memberId);
    ps.setInt(2, memberId);
    ResultSet rs = ps.executeQuery();
    while (rs.next()) {
      int id = rs.getInt("payment_id");
      Invoice invoice = DbInvoice.bacaInvoice(rs);
      int jumlah = rs.getInt("payment_amount");
      String status = rs.getString("payment_status");
      String tanggal = rs.getString("paid_at");

      if (rs.getString("method").equals("CASH")) {
        AdminGym admin = new AdminGym(rs.getInt("admin_id"), rs.getString("admin_name"), rs.getString("admin_email"));
        daftar.add(new CashPayment(id, invoice, jumlah, status, tanggal, admin));
      } else {
        daftar.add(new QrisPayment(id, invoice, jumlah, status, tanggal, rs.getString("provider"),
            rs.getString("provider_reference")));
      }
    }
    rs.close();
    ps.close();
    conn.close();
    return daftar;
  }

  // Bayar itu ngubah 3 tabel (payments, invoices, memberships).
  // Auto commit dimatikan supaya kalau satu gagal, semuanya dibatalkan (rollback).
  public void tambahPayment(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    conn.setAutoCommit(false);
    try {
      cekBolehBayar(conn, p.getInvoice());
      int paymentId = insert(conn, p);
      if (p.isLangsungLunas()) {
        lunasi(conn, paymentId, p.getInvoice());
      }
      conn.commit();
    } catch (SQLException | IllegalArgumentException e) {
      conn.rollback();
      throw e;
    } finally {
      conn.close();
    }
  }

  // admin sudah cek uang QRIS nya masuk
  public void konfirmasi(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    conn.setAutoCommit(false);
    try {
      lunasi(conn, p.getId(), p.getInvoice());
      conn.commit();
    } catch (SQLException | IllegalArgumentException e) {
      conn.rollback();
      throw e;
    } finally {
      conn.close();
    }
  }

  public boolean tolak(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn
        .prepareStatement("UPDATE payments SET status = 'FAILED' WHERE id = ? AND status = 'PENDING'");
    ps.setInt(1, p.getId());
    int rowAffected = ps.executeUpdate();
    ps.close();
    conn.close();
    return rowAffected == 1;
  }

  // yang boleh dihapus cuma pembayaran yang gagal
  public boolean hapusPayment(Payment p) throws SQLException {
    Connection conn = k.getConnection();
    PreparedStatement ps = conn.prepareStatement("DELETE FROM payments WHERE id = ? AND status = 'FAILED'");
    ps.setInt(1, p.getId());
    int rowAffected = ps.executeUpdate();
    ps.close();
    conn.close();
    return rowAffected == 1;
  }

  private void cekBolehBayar(Connection conn, Invoice i) throws SQLException {
    // FOR UPDATE = invoice nya dikunci dulu, biar gak dibayar 2 kali barengan
    PreparedStatement ps = conn.prepareStatement(
        "SELECT id FROM invoices WHERE id = ? AND status = 'UNPAID' AND due_at > NOW() FOR UPDATE");
    ps.setInt(1, i.getId());
    ResultSet rs = ps.executeQuery();
    boolean bisaDibayar = rs.next();
    rs.close();
    ps.close();
    if (!bisaDibayar) {
      throw new IllegalArgumentException("Invoice sudah lunas atau lewat jatuh tempo!");
    }

    ps = conn.prepareStatement("SELECT id FROM payments WHERE invoice_id = ? AND status = 'PENDING'");
    ps.setInt(1, i.getId());
    rs = ps.executeQuery();
    boolean masihNunggu = rs.next();
    rs.close();
    ps.close();
    if (masihNunggu) {
      throw new IllegalArgumentException("Masih ada pembayaran QRIS yang nunggu di cek admin!");
    }
  }

  private int insert(Connection conn, Payment p) throws SQLException {
    String kueri = "INSERT INTO payments (invoice_id, method, amount, status, recorded_by_user_id, provider, provider_reference) "
        + "VALUES (?, ?, ?, ?, ?, ?, ?)";
    PreparedStatement ps = conn.prepareStatement(kueri, Statement.RETURN_GENERATED_KEYS);
    ps.setInt(1, p.getInvoice().getId());
    ps.setString(2, p.getMetode());
    ps.setInt(3, p.getJumlah());
    ps.setString(4, p.getStatus());
    // tunai punya admin pencatat, QRIS punya provider dan nomor referensi
    if (p instanceof CashPayment) {
      CashPayment cash = (CashPayment) p;
      ps.setInt(5, cash.getAdmin().getId());
      ps.setNull(6, Types.VARCHAR);
      ps.setNull(7, Types.VARCHAR);
    } else {
      QrisPayment qris = (QrisPayment) p;
      ps.setNull(5, Types.INTEGER);
      ps.setString(6, qris.getProvider());
      ps.setString(7, qris.getReferensi());
    }
    ps.executeUpdate();

    ResultSet rs = ps.getGeneratedKeys();
    rs.next();
    int id = rs.getInt(1);
    rs.close();
    ps.close();
    return id;
  }

  private void lunasi(Connection conn, int paymentId, Invoice i) throws SQLException {
    PreparedStatement ps = conn.prepareStatement(
        "UPDATE payments SET status = 'PAID', paid_at = NOW() WHERE id = ? AND status = 'PENDING'");
    ps.setInt(1, paymentId);
    int paymentBerubah = ps.executeUpdate();
    ps.close();

    ps = conn.prepareStatement(
        "UPDATE invoices SET status = 'PAID', paid_at = NOW() WHERE id = ? AND status = 'UNPAID'");
    ps.setInt(1, i.getId());
    int invoiceBerubah = ps.executeUpdate();
    ps.close();

    if (paymentBerubah != 1 || invoiceBerubah != 1) {
      throw new IllegalArgumentException("Pembayaran ini sudah diproses!");
    }
    dbMembership.aktifkan(conn, i);
  }
}
