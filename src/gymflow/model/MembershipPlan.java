package gymflow.model;

public class MembershipPlan implements IsiTabel {
  private int id;
  private String nama;
  private String tipe;
  private int harga;
  private int durasiBulan;
  private boolean aktif;

  // paket baru, id nya nanti dibuat database
  public MembershipPlan(String nama, String tipe, int harga, int durasiBulan, boolean aktif) {
    this(0, nama, tipe, harga, durasiBulan, aktif);
  }

  public MembershipPlan(int id, String nama, String tipe, int harga, int durasiBulan, boolean aktif) {
    if (nama.isBlank() || tipe.isBlank()) {
      throw new InputException("Nama dan tipe paket wajib di isi!");
    }
    if (harga <= 0) {
      throw new InputException("Harga harus lebih dari 0!");
    }
    if (durasiBulan < 1 || durasiBulan > 120) {
      throw new InputException("Durasi harus 1 sampai 120 bulan!");
    }
    this.id = id;
    this.nama = nama.trim();
    this.tipe = tipe.trim();
    this.harga = harga;
    this.durasiBulan = durasiBulan;
    this.aktif = aktif;
  }

  public int getId() {
    return id;
  }

  public String getNama() {
    return nama;
  }

  public String getTipe() {
    return tipe;
  }

  public int getHarga() {
    return harga;
  }

  public int getDurasiBulan() {
    return durasiBulan;
  }

  public boolean isAktif() {
    return aktif;
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { id, nama, tipe, Rupiah.format(harga), durasiBulan + " bulan", aktif ? "Ya" : "Tidak" };
  }

  @Override
  public String toString() {
    return nama + " - " + Rupiah.format(harga);
  }
}
