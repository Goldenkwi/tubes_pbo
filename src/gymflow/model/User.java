package gymflow.model;

// Petugas gym yang bisa login
public class User implements IsiTabel {
  public static final int MIN_PASSWORD = 8;

  private int id;
  private String nama;
  private String email;

  // petugas baru, id nya nanti dibuat database
  public User(String nama, String email) {
    this(0, nama, email);
  }

  public User(int id, String nama, String email) {
    this.id = id;
    setNama(nama);
    setEmail(email);
  }

  public static void cekPassword(String password) {
    if (password.length() < MIN_PASSWORD) {
      throw new InputException("Password minimal " + MIN_PASSWORD + " karakter!");
    }
  }

  public int getId() {
    return id;
  }

  public String getNama() {
    return nama;
  }

  public void setNama(String nama) {
    if (nama.isBlank()) {
      throw new InputException("Nama wajib di isi!");
    }
    this.nama = nama.trim();
  }

  public String getEmail() {
    return email;
  }

  public void setEmail(String email) {
    if (!email.contains("@") || !email.contains(".")) {
      throw new InputException("Format email salah! Contoh: nama@mail.com");
    }
    this.email = email.trim();
  }

  @Override
  public Object[] keBaris() {
    return new Object[] { id, nama, email };
  }
}
