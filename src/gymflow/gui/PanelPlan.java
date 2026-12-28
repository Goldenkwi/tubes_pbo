package gymflow.gui;

import gymflow.database.DbPlan;
import gymflow.model.InputException;
import gymflow.model.MembershipPlan;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JCheckBox;
import javax.swing.JTextField;

public class PanelPlan extends PanelData {
  private DbPlan dbPlan = new DbPlan();
  private ArrayList<MembershipPlan> daftar = new ArrayList<>();
  private JTextField tfNama = new JTextField();
  private JTextField tfTipe = new JTextField();
  private JTextField tfHarga = new JTextField();
  private JTextField tfDurasi = new JTextField();
  private JCheckBox cbAktif = new JCheckBox("Masih dijual", true);

  public PanelPlan() {
    super(new String[] { "ID", "Nama", "Tipe", "Harga", "Durasi", "Aktif" });
    tambahInput("Nama paket", tfNama);
    tambahInput("Tipe", tfTipe);
    tambahInput("Harga (angka saja)", tfHarga);
    tambahInput("Durasi (bulan)", tfDurasi);
    tambahInput("Aktif", cbAktif);

    tambahTombol("Tambah", e -> tambah());
    tambahTombol("Edit", e -> edit());
    tambahTombol("Hapus", e -> hapus());

    tabel.getSelectionModel().addListSelectionListener(e -> isiForm());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbPlan.getPlan();
      model.setRowCount(0);
      for (MembershipPlan p : daftar) {
        tambahBaris(p);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void isiForm() {
    int baris = tabel.getSelectedRow();
    if (baris != -1) {
      MembershipPlan p = daftar.get(baris);
      tfNama.setText(p.getNama());
      tfTipe.setText(p.getTipe());
      tfHarga.setText("" + p.getHarga());
      tfDurasi.setText("" + p.getDurasiBulan());
      cbAktif.setSelected(p.isAktif());
    }
  }

  private void kosongkan() {
    tfNama.setText("");
    tfTipe.setText("");
    tfHarga.setText("");
    tfDurasi.setText("");
    cbAktif.setSelected(true);
    muatData();
  }

  private MembershipPlan bacaForm(int id) {
    int harga = Integer.parseInt(tfHarga.getText().trim());
    int durasi = Integer.parseInt(tfDurasi.getText().trim());
    return new MembershipPlan(id, tfNama.getText(), tfTipe.getText(), harga, durasi, cbAktif.isSelected());
  }

  private void tambah() {
    try {
      dbPlan.tambahPlan(bacaForm(0));
      Pesan.info(this, "Paket berhasil ditambah!");
      kosongkan();
    } catch (SQLException | InputException | NumberFormatException ex) {
      Pesan.error(this, ex);
    }
  }

  private void edit() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    try {
      dbPlan.editPlan(bacaForm(daftar.get(baris).getId()));
      Pesan.info(this, "Paket berhasil di edit!");
      kosongkan();
    } catch (SQLException | InputException | NumberFormatException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus paket " + daftar.get(baris).getNama() + "?")) {
      return;
    }
    try {
      dbPlan.hapusPlan(daftar.get(baris));
      kosongkan();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
