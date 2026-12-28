package gymflow.gui;

import gymflow.database.DbUser;
import gymflow.model.Member;
import java.awt.GridLayout;
import java.sql.SQLException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

public class FrameDaftar extends JFrame {
  private DbUser dbUser = new DbUser();
  private JTextField tfNama = new JTextField();
  private JTextField tfEmail = new JTextField();
  private JPasswordField tfPassword = new JPasswordField();

  public FrameDaftar() {
    setTitle("GymFlow - Daftar Member");
    setSize(400, 260);
    setLocationRelativeTo(null);

    JButton btnDaftar = new JButton("Daftar");
    btnDaftar.addActionListener(e -> daftar());

    JPanel panel = new JPanel(new GridLayout(0, 2, 10, 10));
    panel.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
    panel.add(new JLabel("Nama"));
    panel.add(tfNama);
    panel.add(new JLabel("Email"));
    panel.add(tfEmail);
    panel.add(new JLabel("Password (min 8)"));
    panel.add(tfPassword);
    panel.add(new JLabel());
    panel.add(btnDaftar);
    add(panel);
  }

  private void daftar() {
    try {
      Member m = new Member(tfNama.getText(), tfEmail.getText());
      dbUser.tambahMember(m, new String(tfPassword.getPassword()));
      Pesan.info(this, "Berhasil daftar! Silakan login.");
      dispose();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }
}
