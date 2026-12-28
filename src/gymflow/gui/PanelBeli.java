package gymflow.gui;

import gymflow.database.DbInvoice;
import gymflow.database.DbPlan;
import gymflow.model.Invoice;
import gymflow.model.Member;
import gymflow.model.MembershipPlan;
import java.sql.SQLException;
import java.util.ArrayList;

public class PanelBeli extends PanelData {
  private Member member;
  private DbPlan dbPlan = new DbPlan();
  private DbInvoice dbInvoice = new DbInvoice();
  private ArrayList<MembershipPlan> daftar = new ArrayList<>();

  public PanelBeli(Member member) {
    super(new String[] { "ID", "Nama", "Tipe", "Harga", "Durasi", "Aktif" });
    this.member = member;
    tambahTombol("Beli Paket", e -> beli());
  }

  @Override
  public void muatData() {
    try {
      daftar = dbPlan.getPlanAktif();
      model.setRowCount(0);
      for (MembershipPlan p : daftar) {
        tambahBaris(p);
      }
    } catch (SQLException ex) {
      Pesan.error(this, ex);
    }
  }

  private void beli() {
    int baris = barisDipilih();
    if (baris == -1 || !Pesan.tanya(this, "Beli paket " + daftar.get(baris) + "?")) {
      return;
    }
    try {
      dbInvoice.tambahInvoice(new Invoice(member, daftar.get(baris)));
      Pesan.info(this, "Invoice dibuat! Bayar di tab Invoice Saya sebelum 24 jam.");
    } catch (SQLException | IllegalArgumentException ex) {
      Pesan.error(this, ex);
    }
  }
}
