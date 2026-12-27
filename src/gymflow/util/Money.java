package gymflow.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

public final class Money {
    /** Batas atas DECIMAL(14,2): 12 digit bagian bulat + 2 digit desimal. */
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999.99");
    private static final Pattern INPUT = Pattern.compile("\\d{1,12}(?:\\.\\d{1,2})?");

    private Money() {
    }

    public static BigDecimal parse(String raw, String label) {
        if (raw == null) {
            throw new IllegalArgumentException(label + " wajib diisi.");
        }
        String value = raw.strip();
        if (!INPUT.matcher(value).matches()) {
            throw new IllegalArgumentException(label
                    + " harus berupa angka positif maksimal 999999999999.99 dengan maksimal dua desimal, "
                    + "tanpa pemisah ribuan atau notasi lain.");
        }
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " tidak valid.");
        }
        if (parsed.signum() <= 0 || parsed.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException(label
                    + " harus lebih dari nol dan paling besar " + MAX_AMOUNT.toPlainString() + ".");
        }
        return parsed;
    }

    /**
     * Validasi nominal yang berasal dari domain/DB (bukan input teks): positif,
     * maksimal dua desimal, dan tidak melebihi kapasitas DECIMAL(14,2).
     */
    public static BigDecimal requireValidAmount(BigDecimal amount, String label) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException(label + " harus lebih dari nol.");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException(label + " maksimal dua angka desimal.");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException(label + " paling besar " + MAX_AMOUNT.toPlainString() + ".");
        }
        return amount;
    }

    /** Harga paket wajib rupiah bulat (tanpa desimal) agar cocok dengan nominal QRIS Midtrans. */
    public static BigDecimal requireWholeRupiah(BigDecimal amount, String label) {
        requireValidAmount(amount, label);
        if (amount.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException(
                    label + " harus berupa rupiah bulat (tanpa desimal) karena QRIS Midtrans hanya menerima nominal bulat.");
        }
        return amount;
    }

    public static String format(BigDecimal amount) {
        return "Rp " + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
