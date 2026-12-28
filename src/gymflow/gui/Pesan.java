package gymflow.gui;

import java.awt.Component;
import java.sql.SQLException;
import javax.swing.JOptionPane;

public class Pesan {

  public static void info(Component induk, String isi) {
    JOptionPane.showMessageDialog(induk, isi);
  }

  public static boolean tanya(Component induk, String isi) {
    int jawaban = JOptionPane.showConfirmDialog(induk, isi, "Konfirmasi", JOptionPane.YES_NO_OPTION);
    return jawaban == JOptionPane.YES_OPTION;
  }

  public static void error(Component induk, Exception ex) {
    String isi = ex.getMessage();
    if (ex instanceof NumberFormatException) {
      isi = "Harus berupa angka!";
    } else if (ex instanceof SQLException) {
      // kode error dari MySQL
      int kode = ((SQLException) ex).getErrorCode();
      if (kode == 1062) {
        isi = "Data itu sudah dipakai, coba yang lain!";
      } else if (kode == 1451) {
        isi = "Gak bisa dihapus, datanya masih dipakai di tabel lain!";
      } else {
        isi = "Database error: " + ex.getMessage();
      }
    }
    JOptionPane.showMessageDialog(induk, isi, "Gagal", JOptionPane.ERROR_MESSAGE);
  }
}
