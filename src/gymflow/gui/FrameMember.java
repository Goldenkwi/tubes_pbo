package gymflow.gui;

import gymflow.database.DbMembership;
import gymflow.model.Member;
import gymflow.model.Membership;
import java.sql.SQLException;

public class FrameMember extends FrameUtama {
  private Member member;
  private DbMembership dbMembership = new DbMembership();

  public FrameMember(Member member) {
    super(member);
    this.member = member;
    tab.addTab("Beli Paket", new PanelBeli(member));
    tab.addTab("Invoice Saya", new PanelInvoiceSaya(member));
    tab.addTab("Riwayat Pembayaran", new PanelRiwayat(member));
  }

  @Override
  protected void muatUlang() {
    super.muatUlang();
    tampilStatus();
  }

  private void tampilStatus() {
    try {
      Membership ms = dbMembership.cariMembership(member.getMemberId());
      if (ms == null) {
        lblJudul.setText("Halo " + member.getNama() + ", kamu belum punya membership");
      } else {
        lblJudul.setText("Halo " + member.getNama() + " | " + ms.getPlan().getNama() + " | " + ms.getStatus()
            + " sampai " + ms.getBerakhir());
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }
}
