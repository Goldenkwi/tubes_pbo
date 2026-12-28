package gymflow.gui;

import gymflow.database.DbPayment;
import gymflow.model.Member;
import gymflow.model.Payment;
import java.sql.SQLException;

public class PanelRiwayat extends PanelData {
  private Member member;
  private DbPayment dbPayment = new DbPayment();

  public PanelRiwayat(Member member) {
    super(new String[] { "Invoice", "Member", "Metode", "Jumlah", "Status", "Tanggal Bayar", "Keterangan" });
    this.member = member;
  }

  @Override
  public void muatData() {
    try {
      model.setRowCount(0);
      for (Payment p : dbPayment.getPayment(member.getMemberId())) {
        tambahBaris(p);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
