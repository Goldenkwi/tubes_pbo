package gymflow.gui;

import gymflow.database.DbMember;
import gymflow.model.InputException;
import gymflow.model.Member;
import java.sql.SQLException;
import java.util.ArrayList;
import javax.swing.JTextField;

public class PanelMember extends PanelData {
  private DbMember dbMember = new DbMember();
  private ArrayList<Member> daftar = new ArrayList<>();
  private JTextField tfNama = new JTextField();
  private JTextField tfNoHp = new JTextField();
  private JTextField tfCari = new JTextField();

  public PanelMember() {
    super(new String[] { "ID", "Nama", "No HP", "Tanggal Gabung", "Aktif Sampai", "Status" });
    tambahInput("Nama", tfNama);
    tambahInput("No HP", tfNoHp);
    tambahInput("Cari nama atau no HP", tfCari);

    tambahTombol("Tambah", e -> tambah());
    tambahTombol("Edit", e -> edit());
    tambahTombol("Hapus", e -> hapus());
    tambahTombol("Cari", e -> muatData());

    // klik tabel, datanya masuk ke form
    tabel.getSelectionModel().addListSelectionListener(e -> isiForm());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbMember.getMember(tfCari.getText().trim());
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
      tfNoHp.setText(daftar.get(baris).getNoHp());
    }
  }

  private void kosongkan() {
    tfNama.setText("");
    tfNoHp.setText("");
    tfCari.setText("");
    muatData();
  }

  private void tambah() {
    try {
      dbMember.tambahMember(new Member(tfNama.getText(), tfNoHp.getText()));
      Pesan.info(this, "Member berhasil ditambah!");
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
      Member lama = daftar.get(baris);
      Member baru = new Member(lama.getId(), tfNama.getText(), tfNoHp.getText(), lama.getTanggalGabung(),
          lama.getAktifSampai());
      dbMember.editMember(baru);
      Pesan.info(this, "Member berhasil di edit!");
      kosongkan();
    } catch (SQLException | InputException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus " + daftar.get(baris).getNama() + "?")) {
      return;
    }
    try {
      dbMember.hapusMember(daftar.get(baris));
      kosongkan();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
