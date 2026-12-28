package gymflow.model;

public abstract class User {
  protected int id;
  protected String nama;
  protected String email;

  public User(int id, String nama, String email) {
    if (nama.isBlank() || email.isBlank()) {
      throw new IllegalArgumentException("Nama dan email wajib di isi!");
    }
    if (!email.contains("@") || !email.contains(".")) {
      throw new IllegalArgumentException("Format email salah! Contoh: nama@mail.com");
    }
    this.id = id;
    this.nama = nama.trim();
    this.email = email.trim();
  }

  // admin dan member punya role masing-masing
  public abstract String getRole();

  public static void cekPassword(String password) {
    if (password.length() < 8) {
      throw new IllegalArgumentException("Password kurang dari 8 karakter!");
    }
  }

  public int getId() {
    return id;
  }

  public String getNama() {
    return nama;
  }

  public String getEmail() {
    return email;
  }

  @Override
  public String toString() {
    return nama + " (" + email + ")";
  }
}
