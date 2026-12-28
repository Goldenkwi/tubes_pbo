package gymflow.gui;

import gymflow.database.DbUser;
import gymflow.model.Member;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

public class PanelMember extends PanelData {
  private DbUser dbUser = new DbUser();
  private ArrayList<Member> daftar = new ArrayList<>();
  private JTextField tfNama = new JTextField();
  private JTextField tfEmail = new JTextField();
  private JPasswordField tfPassword = new JPasswordField();
  private JTextField tfCari = new JTextField();

  public PanelMember() {
    super(new String[] { "ID", "Nama", "Email", "Tanggal Gabung" });
    tambahInput("Nama", tfNama);
    tambahInput("Email", tfEmail);
    tambahInput("Password (buat tambah / reset)", tfPassword);
    tambahInput("Cari nama atau email", tfCari);

    tambahTombol("Tambah", e -> tambah());
    tambahTombol("Edit", e -> edit());
    tambahTombol("Reset Password", e -> resetPassword());
    tambahTombol("Hapus", e -> hapus());
    tambahTombol("Cari", e -> muatData());

    // klik tabel, datanya masuk ke form
    tabel.getSelectionModel().addListSelectionListener(e -> isiForm());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbUser.getMember(tfCari.getText().trim());
      model.setRowCount(0);
      for (Member m : daftar) {
        tambahBaris(m);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void isiForm() {
    int baris = tabel.getSelectedRow();
    if (baris != -1) {
      tfNama.setText(daftar.get(baris).getNama());
      tfEmail.setText(daftar.get(baris).getEmail());
    }
  }

  private void kosongkan() {
    tfNama.setText("");
    tfEmail.setText("");
    tfPassword.setText("");
    muatData();
  }

  private void tambah() {
    try {
      Member m = new Member(tfNama.getText(), tfEmail.getText());
      dbUser.tambahMember(m, new String(tfPassword.getPassword()));
      Pesan.info(this, "Member berhasil ditambah!");
      kosongkan();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void edit() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    Member lama = daftar.get(baris);
    try {
      Member baru = new Member(lama.getId(), tfNama.getText(), tfEmail.getText(), lama.getMemberId(),
          lama.getTanggalGabung());
      dbUser.editMember(baru);
      Pesan.info(this, "Member berhasil di edit!");
      kosongkan();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void resetPassword() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    try {
      dbUser.resetPassword(daftar.get(baris), new String(tfPassword.getPassword()));
      Pesan.info(this, "Password " + daftar.get(baris).getNama() + " berhasil di reset!");
      kosongkan();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus " + daftar.get(baris).getNama() + "?")) {
      return;
    }
    try {
      dbUser.hapusMember(daftar.get(baris));
      kosongkan();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
