package gymflow.gui;

import gymflow.database.DbPayment;
import gymflow.model.Payment;
import java.sql.SQLException;
import java.util.ArrayList;

public class PanelPayment extends PanelData {
  private DbPayment dbPayment = new DbPayment();
  private ArrayList<Payment> daftar = new ArrayList<>();

  public PanelPayment() {
    super(new String[] { "Invoice", "Member", "Metode", "Jumlah", "Status", "Tanggal Bayar", "Keterangan" });
    tambahTombol("Konfirmasi QRIS", e -> konfirmasi());
    tambahTombol("Tolak QRIS", e -> tolak());
    tambahTombol("Hapus", e -> hapus());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbPayment.getPayment(0);
      model.setRowCount(0);
      for (Payment p : daftar) {
        tambahBaris(p);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void konfirmasi() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Uang dengan " + daftar.get(baris).getKeterangan() + " sudah masuk?")) {
      return;
    }
    try {
      dbPayment.konfirmasi(daftar.get(baris));
      Pesan.info(this, "Pembayaran lunas, membership aktif!");
      muatData();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void tolak() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    try {
      if (!dbPayment.tolak(daftar.get(baris))) {
        Pesan.info(this, "Yang bisa ditolak cuma yang PENDING!");
      }
      muatData();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus pembayaran ini?")) {
      return;
    }
    try {
      if (!dbPayment.hapusPayment(daftar.get(baris))) {
        Pesan.info(this, "Yang bisa dihapus cuma yang FAILED!");
      }
      muatData();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
