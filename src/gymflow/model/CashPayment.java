package gymflow.model;

public class CashPayment extends Payment {
  private AdminGym admin;

  public CashPayment(Invoice invoice, int jumlah, AdminGym admin) {
    super(invoice, jumlah);
    this.admin = admin;
  }

  public CashPayment(int id, Invoice invoice, int jumlah, String status, String tanggalBayar, AdminGym admin) {
    super(id, invoice, jumlah, status, tanggalBayar);
    this.admin = admin;
  }

  public AdminGym getAdmin() {
    return admin;
  }

  @Override
  public String getMetode() {
    return "CASH";
  }

  @Override
  public boolean isLangsungLunas() {
    return true;
  }

  @Override
  public String getKeterangan() {
    return "Dicatat oleh " + admin.getNama();
  }
}
