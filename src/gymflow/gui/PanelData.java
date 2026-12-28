package gymflow.gui;

import gymflow.model.IsiTabel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.ActionListener;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

// Induk semua panel yang isinya form di atas, tabel di tengah, tombol di bawah
public abstract class PanelData extends JPanel {
  protected DefaultTableModel model;
  protected JTable tabel;
  private JPanel panelForm = new JPanel(new GridLayout(0, 2, 8, 8));
  private JPanel panelTombol = new JPanel(new FlowLayout(FlowLayout.LEFT));

  public PanelData(String[] kolom) {
    model = new DefaultTableModel(kolom, 0) {
      @Override
      public boolean isCellEditable(int baris, int kolom) {
        return false;
      }
    };
    tabel = new JTable(model);

    setLayout(new BorderLayout(10, 10));
    setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
    add(panelForm, BorderLayout.NORTH);
    add(new JScrollPane(tabel), BorderLayout.CENTER);
    add(panelTombol, BorderLayout.SOUTH);
  }

  // tiap panel ambil datanya sendiri-sendiri
  public abstract void muatData();

  protected void tambahBaris(IsiTabel data) {
    model.addRow(data.keBaris());
  }

  protected void tambahInput(String label, JComponent input) {
    panelForm.add(new JLabel(label));
    panelForm.add(input);
  }

  protected void tambahTombol(String teks, ActionListener aksi) {
    JButton tombol = new JButton(teks);
    tombol.addActionListener(aksi);
    panelTombol.add(tombol);
  }

  // nomor baris yang di klik, -1 kalau belum ada
  protected int barisDipilih() {
    int baris = tabel.getSelectedRow();
    if (baris == -1) {
      Pesan.info(this, "Pilih dulu datanya di tabel!");
    }
    return baris;
  }
}
