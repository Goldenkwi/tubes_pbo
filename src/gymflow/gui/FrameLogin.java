package gymflow.gui;

import gymflow.database.DbUser;
import gymflow.model.InputException;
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
    btnLogin.addActionListener(e -> login());

    JPanel panel = new JPanel(new GridLayout(0, 2, 10, 10));
    panel.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
    panel.add(new JLabel("Email"));
    panel.add(tfEmail);
    panel.add(new JLabel("Password"));
    panel.add(tfPassword);
    panel.add(new JLabel());
    panel.add(btnLogin);
    add(panel);

    // biar bisa login pakai tombol Enter
    getRootPane().setDefaultButton(btnLogin);
  }

  private void login() {
    try {
      User petugas = dbUser.login(tfEmail.getText(), new String(tfPassword.getPassword()));
      new FrameUtama(petugas).setVisible(true);
      dispose();
    } catch (SQLException | InputException ex) {
      Pesan.error(this, ex);
    }
  }
}
