package gymflow.model;

import java.util.Locale;

// final = gak bisa diwariskan, isinya cuma method bantuan
public final class Rupiah {

  // 150000 jadi Rp150.000
  public static String format(int angka) {
    return String.format(new Locale("id", "ID"), "Rp%,d", angka);
  }
}
