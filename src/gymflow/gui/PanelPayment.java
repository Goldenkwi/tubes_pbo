package gymflow.gui;

import gymflow.database.DbMember;
import gymflow.database.DbPayment;
import gymflow.database.DbPlan;
import gymflow.model.CashPayment;
import gymflow.model.InputException;
import gymflow.model.Member;
import gymflow.model.MembershipPlan;
import gymflow.model.Payment;
import gymflow.model.QrisPayment;
import gymflow.model.Rupiah;
import gymflow.model.User;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JComboBox;
import javax.swing.JTextField;

public class PanelPayment extends PanelData {
  private DbPayment dbPayment = new DbPayment();
  private DbMember dbMember = new DbMember();
  private DbPlan dbPlan = new DbPlan();
  private ArrayList<Payment> daftar = new ArrayList<>();
  private User petugas; // yang lagi login
  private JComboBox<Member> cbMember = new JComboBox<>();
  private JComboBox<MembershipPlan> cbPlan = new JComboBox<>();
  private JComboBox<String> cbMetode = new JComboBox<>(new String[] { "CASH", "QRIS" });
  private JTextField tfBayar = new JTextField();

  public PanelPayment(User petugas) {
    super(new String[] { "Tanggal Bayar", "Member", "Paket", "Jumlah", "Metode", "Referensi", "Mulai", "Berakhir",
        "Petugas" });
    this.petugas = petugas;
    tambahInput("Member", cbMember);
    tambahInput("Paket", cbPlan);
    tambahInput("Metode", cbMetode);
    tambahInput("CASH: uang diterima / QRIS: nomor referensi", tfBayar);

    tambahTombol("Bayar", e -> bayar());
    tambahTombol("Ubah Metode", e -> ubahMetode());
    tambahTombol("Hapus", e -> hapus());
  }

  @Override
  public void muatData() {
    try {
      cbMember.removeAllItems();
      for (Member m : dbMember.getMember()) {
        cbMember.addItem(m);
      }
      cbPlan.removeAllItems();
      for (MembershipPlan p : dbPlan.getPlan()) {
        if (p.isAktif()) {
          cbPlan.addItem(p);
        }
      }

      daftar = dbPayment.getPayment();
      model.setRowCount(0);
      for (Payment p : daftar) {
        tambahBaris(p);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void bayar() {
    Member member = (Member) cbMember.getSelectedItem();
    MembershipPlan plan = (MembershipPlan) cbPlan.getSelectedItem();
    if (member == null || plan == null) {
      Pesan.info(this, "Member dan paketnya harus ada dulu!");
      return;
    }
    try {
      Payment p;
      if (cbMetode.getSelectedItem().equals("CASH")) {
        p = new CashPayment(member, plan, petugas, Integer.parseInt(tfBayar.getText().trim()));
      } else {
        p = new QrisPayment(member, plan, petugas, tfBayar.getText());
        if (!Pesan.tanya(this, "Uang QRIS " + Rupiah.format(p.getJumlah()) + " sudah masuk?")) {
          return;
        }
      }
      dbPayment.tambahPayment(p);
      // isi pesannya beda, tergantung p itu cash atau QRIS
      Pesan.info(this, p.getPesanLunas());
      tfBayar.setText("");
      muatData();
    } catch (SQLException | InputException | NumberFormatException ex) {
      Pesan.error(this, ex);
    }
  }

  // buat benerin kalau petugas salah catat metode atau nomor referensi
  private void ubahMetode() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    try {
      Payment lama = daftar.get(baris);
      // objek gak bisa ganti class, jadi dibuat objek baru dengan id yang sama
      Payment baru;
      if (cbMetode.getSelectedItem().equals("CASH")) {
        baru = new CashPayment(lama);
      } else {
        baru = new QrisPayment(lama, tfBayar.getText());
      }
      if (!Pesan.tanya(this, "Ubah pembayaran " + lama.getMember().getNama() + " jadi " + baru.getMetode() + "?")) {
        return;
      }
      dbPayment.editPayment(baru);
      tfBayar.setText("");
      muatData();
    } catch (SQLException | InputException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus pembayaran " + daftar.get(baris).getMember().getNama() + "?")) {
      return;
    }
    try {
      dbPayment.hapusPayment(daftar.get(baris));
      muatData();
    } catch (SQLException | InputException ex) {
      Pesan.error(this, ex);
    }
  }
}
