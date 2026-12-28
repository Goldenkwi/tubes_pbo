package gymflow.gui;

import gymflow.database.DbInvoice;
import gymflow.database.DbPayment;
import gymflow.model.Invoice;
import gymflow.model.Member;
import gymflow.model.QrisPayment;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JComboBox;
import javax.swing.JTextField;

public class PanelInvoiceSaya extends PanelData {
  private Member member;
  private DbInvoice dbInvoice = new DbInvoice();
  private DbPayment dbPayment = new DbPayment();
  private ArrayList<Invoice> daftar = new ArrayList<>();
  private JComboBox<String> comboProvider = new JComboBox<>(
      new String[] { "GoPay", "DANA", "OVO", "ShopeePay", "Mobile Banking" });
  private JTextField tfReferensi = new JTextField();

  public PanelInvoiceSaya(Member member) {
    super(new String[] { "Nomor", "Member", "Paket", "Jumlah", "Status", "Jatuh Tempo" });
    this.member = member;
    tambahInput("Scan QRIS di kasir pakai", comboProvider);
    tambahInput("Nomor referensi dari bukti bayar", tfReferensi);
    tambahTombol("Kirim Bukti QRIS", e -> bayarQris());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbInvoice.getInvoice(member.getMemberId());
      model.setRowCount(0);
      for (Invoice i : daftar) {
        tambahBaris(i);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void bayarQris() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    Invoice i = daftar.get(baris);
    String provider = comboProvider.getSelectedItem().toString();
    try {
      dbPayment.tambahPayment(new QrisPayment(i, i.getJumlah(), provider, tfReferensi.getText()));
      Pesan.info(this, "Bukti terkirim! Tunggu di cek admin ya.");
      tfReferensi.setText("");
      muatData();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }
}
