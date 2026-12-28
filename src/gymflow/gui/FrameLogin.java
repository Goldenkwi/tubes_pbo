package gymflow.gui;

import gymflow.database.DbUser;
import gymflow.model.AdminGym;
import gymflow.model.Member;
import gymflow.model.User;
import java.awt.GridLayout;
import java.sql.SQLException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

public class FrameLogin extends JFrame {
  private DbUser dbUser = new DbUser();
  private JTextField tfEmail = new JTextField();
  private JPasswordField tfPassword = new JPasswordField();

  public FrameLogin() {
    setTitle("GymFlow - Login");
    setSize(400, 220);
    setLocationRelativeTo(null);
    setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

    JButton btnLogin = new JButton("Login");
    JButton btnDaftar = new JButton("Daftar Member");
    btnLogin.addActionListener(e -> login());
    btnDaftar.addActionListener(e -> new FrameDaftar().setVisible(true));

    JPanel panel = new JPanel(new GridLayout(0, 2, 10, 10));
    panel.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
    panel.add(new JLabel("Email"));
    panel.add(tfEmail);
    panel.add(new JLabel("Password"));
    panel.add(tfPassword);
    panel.add(btnDaftar);
    panel.add(btnLogin);
    add(panel);

    // biar bisa login pakai tombol Enter
    getRootPane().setDefaultButton(btnLogin);
  }

  private void login() {
    try {
      User user = dbUser.login(tfEmail.getText(), new String(tfPassword.getPassword()));
      if (user instanceof AdminGym) {
        new FrameAdmin((AdminGym) user).setVisible(true);
      } else {
        new FrameMember((Member) user).setVisible(true);
      }
      dispose();
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }
}
