package gymflow.gui;

import gymflow.database.DbMembership;
import gymflow.model.Membership;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import javax.swing.JOptionPane;

// Membership gak ditambah dari sini, tapi otomatis dibuat waktu invoice lunas
public class PanelMembership extends PanelData {
  private DbMembership dbMembership = new DbMembership();
  private ArrayList<Membership> daftar = new ArrayList<>();

  public PanelMembership() {
    super(new String[] { "ID", "Member", "Paket", "Mulai", "Berakhir", "Status" });
    tambahTombol("Ubah Tanggal Berakhir", e -> edit());
    tambahTombol("Hapus", e -> hapus());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbMembership.getMembership();
      model.setRowCount(0);
      for (Membership ms : daftar) {
        tambahBaris(ms);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void edit() {
    int baris = barisDipilih();
    if (baris == -1) {
      return;
    }
    Membership ms = daftar.get(baris);
    String input = JOptionPane.showInputDialog(this, "Tanggal berakhir (tahun-bulan-tanggal):", ms.getBerakhir());
    if (input == null) {
      return;
    }
    try {
      ms.setBerakhir(LocalDate.parse(input.trim()));
      dbMembership.editMembership(ms);
      muatData();
    } catch (DateTimeParseException ex) {
      Pesan.info(this, "Format tanggal salah! Contoh: 2027-01-31");
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }

  private void hapus() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Hapus membership " + daftar.get(baris).getMember().getNama() + "?")) {
      return;
    }
    try {
      dbMembership.hapusMembership(daftar.get(baris));
      muatData();
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
