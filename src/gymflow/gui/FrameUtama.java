package gymflow.gui;

import gymflow.model.User;
import java.awt.BorderLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

// Induk FrameAdmin dan FrameMember: judul + tombol logout di atas, tab di tengah
public abstract class FrameUtama extends JFrame {
  protected JLabel lblJudul = new JLabel();
  protected JTabbedPane tab = new JTabbedPane();

  public FrameUtama(User user) {
    setTitle("GymFlow - " + user.getNama());
    setSize(950, 600);
    setLocationRelativeTo(null);
    setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

    JButton btnLogout = new JButton("Logout");
    btnLogout.addActionListener(e -> logout());

    JPanel atas = new JPanel(new BorderLayout());
    atas.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
    atas.add(lblJudul, BorderLayout.CENTER);
    atas.add(btnLogout, BorderLayout.EAST);

    add(atas, BorderLayout.NORTH);
    add(tab, BorderLayout.CENTER);

    // tiap ganti tab, datanya diambil ulang
    tab.addChangeListener(e -> muatUlang());
  }

  protected void muatUlang() {
    // panel nya beda-beda, tapi semuanya PanelData jadi pasti punya muatData()
    PanelData panel = (PanelData) tab.getSelectedComponent();
    panel.muatData();
  }

  private void logout() {
    new FrameLogin().setVisible(true);
    dispose();
  }
}
