package gymflow.gui;

import gymflow.database.DbInvoice;
import gymflow.database.DbPayment;
import gymflow.database.DbPlan;
import gymflow.database.DbUser;
import gymflow.model.AdminGym;
import gymflow.model.CashPayment;
import gymflow.model.Invoice;
import gymflow.model.Member;
import gymflow.model.MembershipPlan;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JComboBox;
import javax.swing.JOptionPane;

public class PanelInvoice extends PanelData {
  private AdminGym admin;
  private DbInvoice dbInvoice = new DbInvoice();
  private DbPayment dbPayment = new DbPayment();
  private DbUser dbUser = new DbUser();
  private DbPlan dbPlan = new DbPlan();
  private ArrayList<Invoice> daftar = new ArrayList<>();
  private JComboBox<Member> comboMember = new JComboBox<>();
  private JComboBox<MembershipPlan> comboPlan = new JComboBox<>();

  public PanelInvoice(AdminGym admin) {
    super(new String[] { "Nomor", "Member", "Paket", "Jumlah", "Status", "Jatuh Tempo" });
    this.admin = admin;
    tambahInput("Member", comboMember);
    tambahInput("Paket", comboPlan);

    tambahTombol("Buat Invoice", e -> tambah());
    tambahTombol("Bayar Tunai", e -> bayarTunai());
    tambahTombol("Perpanjang Jatuh Tempo", e -> perpanjang());
    tambahTombol("Hapus", e -> hapus());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbInvoice.getInvoice(0);
      model.setRowCount(0);
      for (Invoice i : daftar) {
        tambahBaris(i);
      }

      comboMember.removeAllItems();
      for (Member m : dbUser.getMember("")) {
        comboMember.addItem(m);
      }
      comboPlan.removeAllItems();
      for (MembershipPlan p : dbPlan.getPlanAktif()) {
        comboPlan.addItem(p);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void tambah() {
    Member m = (Member) comboMember.getSelectedItem();
    MembershipPlan p = (MembershipPlan) comboPlan.getSelectedItem();
    if (m == null || p == null) {
      Pesan.info(this, "Member atau paket nya masih kosong!");
      return;
    }
    try {
      dbInvoice.tambahInvoice(new Invoice(m, p));
      Pesan.info(this, "Invoice berhasil dibuat!");
      muatData();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void bayarTunai() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    Invoice i = daftar.get(baris);
    String input = JOptionPane.showInputDialog(this, "Uang tunai dari " + i.getMember().getNama() + ":", i.getJumlah());
    if (input == null) {
      return;
    }
    try {
      int jumlah = Integer.parseInt(input.trim());
      dbPayment.tambahPayment(new CashPayment(i, jumlah, admin));
      Pesan.info(this, "Pembayaran tunai berhasil, membership aktif!");
      muatData();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void perpanjang() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    try {
      if (dbInvoice.perpanjangJatuhTempo(daftar.get(baris))) {
        Pesan.info(this, "Jatuh tempo ditambah 1 hari dari sekarang!");
      } else {
        Pesan.info(this, "Invoice sudah lunas!");
      }
      muatData();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus " + daftar.get(baris).getNomor() + "?")) {
      return;
    }
    try {
      if (!dbInvoice.hapusInvoice(daftar.get(baris))) {
        Pesan.info(this, "Invoice yang sudah lunas gak boleh dihapus!");
      }
      muatData();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
