package gymflow.model;

public abstract class Payment implements IsiTabel {
  protected int id;
  protected Invoice invoice;
  protected int jumlah;
  protected String status;
  protected String tanggalBayar;

  // pembayaran baru
  public Payment(Invoice invoice, int jumlah) {
    if (jumlah != invoice.getJumlah()) {
      throw new IllegalArgumentException("Nominal harus pas " + Rupiah.format(invoice.getJumlah()) + "!");
    }
    this.invoice = invoice;
    this.jumlah = jumlah;
    this.status = "PENDING";
  }

  // dari database
  public Payment(int id, Invoice invoice, int jumlah, String status, String tanggalBayar) {
    this.id = id;
    this.invoice = invoice;
    this.jumlah = jumlah;
    this.status = status;
    this.tanggalBayar = tanggalBayar;
  }

  public abstract String getMetode();

  // tunai langsung lunas, kalau QRIS harus di cek admin dulu
  public abstract boolean isLangsungLunas();

  public abstract String getKeterangan();

  public int getId() {
    return id;
  }

  public Invoice getInvoice() {
    return invoice;
  }

  public int getJumlah() {
    return jumlah;
  }

  public String getStatus() {
    return status;
  }

  public String getTanggalBayar() {
    return tanggalBayar;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { invoice.getNomor(), invoice.getMember().getNama(), getMetode(), Rupiah.format(jumlah),
        status, tanggalBayar, getKeterangan() };
  }
}
