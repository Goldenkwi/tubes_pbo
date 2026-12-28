package gymflow.model;

public class QrisPayment extends Payment {
  private String provider;
  private String referensi;

  public QrisPayment(Invoice invoice, int jumlah, String provider, String referensi) {
    super(invoice, jumlah);
    if (referensi.isBlank()) {
      throw new IllegalArgumentException("Nomor referensi wajib di isi!");
    }
    this.provider = provider;
    this.referensi = referensi.trim();
  }

  public QrisPayment(int id, Invoice invoice, int jumlah, String status, String tanggalBayar, String provider,
      String referensi) {
    super(id, invoice, jumlah, status, tanggalBayar);
    this.provider = provider;
    this.referensi = referensi;
  }

  public String getProvider() {
    return provider;
  }

  public String getReferensi() {
    return referensi;
  }

  @Override
  public String getMetode() {
    return "QRIS";
  }

  @Override
  public boolean isLangsungLunas() {
    return false;
  }

  @Override
  public String getKeterangan() {
    return provider + ", ref: " + referensi;
  }
}
