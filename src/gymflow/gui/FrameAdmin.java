package gymflow.gui;

import gymflow.model.AdminGym;

public class FrameAdmin extends FrameUtama {

  public FrameAdmin(AdminGym admin) {
    super(admin);
    lblJudul.setText("Halo admin " + admin.getNama());
    tab.addTab("Member", new PanelMember());
    tab.addTab("Paket", new PanelPlan());
    tab.addTab("Invoice", new PanelInvoice(admin));
    tab.addTab("Pembayaran", new PanelPayment());
    tab.addTab("Membership", new PanelMembership());
  }
}
