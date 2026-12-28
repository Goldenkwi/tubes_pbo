package gymflow.model;

import java.util.Locale;

public class Rupiah {
  // 150000 jadi Rp150.000
  public static String format(int angka) {
    return String.format(new Locale("id", "ID"), "Rp%,d", angka);
  }
}
