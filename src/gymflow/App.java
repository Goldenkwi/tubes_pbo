package gymflow;

import gymflow.gui.FrameLogin;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class App {
  public static void main(String[] args) {
    try {
      UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
    } catch (Exception e) {
      System.out.println("Tema gagal dipasang, pakai tema bawaan");
    }
    SwingUtilities.invokeLater(() -> new FrameLogin().setVisible(true));
  }
}
