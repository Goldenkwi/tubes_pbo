package gymflow.model;

// Eksepsi buatan sendiri, dilempar kalau isian dari petugas salah
public class InputException extends RuntimeException {
  public InputException(String message) {
    super(message);
  }
}
