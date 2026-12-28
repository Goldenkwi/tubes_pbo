package gymflow.gui;

import gymflow.model.User;
import java.awt.BorderLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

public class FrameUtama extends JFrame {
  private JTabbedPane tab = new JTabbedPane();

  public FrameUtama(User petugas) {
    setTitle("GymFlow - " + petugas.getNama());
    setSize(1000, 600);
    setLocationRelativeTo(null);
    setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

    JButton btnLogout = new JButton("Logout");
    btnLogout.addActionListener(e -> logout());

    JPanel atas = new JPanel(new BorderLayout());
    atas.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
    atas.add(new JLabel("Halo " + petugas.getNama()), BorderLayout.CENTER);
    atas.add(btnLogout, BorderLayout.EAST);

    add(atas, BorderLayout.NORTH);
    add(tab, BorderLayout.CENTER);

    // tiap ganti tab, datanya diambil ulang
    tab.addChangeListener(e -> muatUlang());

    tab.addTab("Member", new PanelMember());
    tab.addTab("Paket", new PanelPlan());
    tab.addTab("Transaksi", new PanelPayment(petugas));
    tab.addTab("Petugas", new PanelUser(petugas));
  }

  private void muatUlang() {
    // panel nya beda-beda, tapi semuanya PanelData jadi pasti punya muatData()
    PanelData panel = (PanelData) tab.getSelectedComponent();
    panel.muatData();
  }

  private void logout() {
    new FrameLogin().setVisible(true);
    dispose();
  }
}
