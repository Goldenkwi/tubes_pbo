package gymflow.gui;

import gymflow.database.DbUser;
import gymflow.model.InputException;
import gymflow.model.User;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

public class PanelUser extends PanelData {
  private DbUser dbUser = new DbUser();
  private ArrayList<User> daftar = new ArrayList<>();
  private User petugas; // yang lagi login
  private JTextField tfNama = new JTextField();
  private JTextField tfEmail = new JTextField();
  private JPasswordField tfPassword = new JPasswordField();

  public PanelUser(User petugas) {
    super(new String[] { "ID", "Nama", "Email" });
    this.petugas = petugas;
    tambahInput("Nama", tfNama);
    tambahInput("Email", tfEmail);
    tambahInput("Password (kosongkan kalau gak diganti)", tfPassword);

    tambahTombol("Tambah", e -> tambah());
    tambahTombol("Edit", e -> edit());
    tambahTombol("Hapus", e -> hapus());

    tabel.getSelectionModel().addListSelectionListener(e -> isiForm());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbUser.getUser();
      model.setRowCount(0);
      for (User u : daftar) {
        tambahBaris(u);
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
      tfPassword.setText("");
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
      User u = new User(tfNama.getText(), tfEmail.getText());
      dbUser.tambahUser(u, new String(tfPassword.getPassword()));
      Pesan.info(this, "Petugas berhasil ditambah!");
      kosongkan();
    } catch (SQLException | InputException ex) {
      Pesan.error(this, ex);
    }
  }

  private void edit() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    try {
      User u = new User(daftar.get(baris).getId(), tfNama.getText(), tfEmail.getText());
      String password = new String(tfPassword.getPassword());
      if (password.isEmpty()) {
        dbUser.editUser(u);
      } else {
        dbUser.editUser(u, password);
      }
      Pesan.info(this, "Petugas berhasil di edit!");
      kosongkan();
    } catch (SQLException | InputException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    User u = daftar.get(baris);
    if (u.getId() == petugas.getId()) {
      Pesan.info(this, "Gak bisa hapus akun sendiri!");
      return;
    }
    if (!Pesan.tanya(this, "Hapus petugas " + u.getNama() + "?")) {
      return;
    }
    try {
      dbUser.hapusUser(u);
      kosongkan();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
