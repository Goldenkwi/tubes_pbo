package gymflow.util;

import java.math.BigDecimal;

public final class MoneyTest {
    private MoneyTest() {
    }

    public static void main(String[] args) {
        assertEquals(new BigDecimal("100000"), Money.parse("100000", "Nominal"));
        assertEquals(new BigDecimal("100000.50"), Money.parse("100000.50", "Nominal"));
        assertEquals(new BigDecimal("999999999999.99"), Money.parse("999999999999.99", "Nominal"));
        assertEquals(new BigDecimal("999999999999.00"), Money.parse("999999999999.00", "Nominal"));

        assertThrows(() -> Money.parse("1000000000000", "Nominal"), "13 digit ditolak");
        assertThrows(() -> Money.parse("9999999999999", "Nominal"), "lebih dari kapasitas");
        assertThrows(() -> Money.parse("1000.123", "Nominal"), "tiga desimal ditolak");
        assertThrows(() -> Money.parse("1.000.000", "Nominal"), "pemisah ribuan ditolak");
        assertThrows(() -> Money.parse("0", "Nominal"), "nol ditolak");
        assertThrows(() -> Money.parse("-5", "Nominal"), "negatif ditolak");
        assertThrows(() -> Money.parse("abc", "Nominal"), "teks ditolak");
        assertThrows(() -> Money.parse(null, "Nominal"), "null ditolak");

        Money.requireWholeRupiah(new BigDecimal("999999999999"), "Harga");
        assertThrows(() -> Money.requireWholeRupiah(new BigDecimal("100.50"), "Harga"), "harga desimal ditolak");
        assertThrows(() -> Money.requireValidAmount(new BigDecimal("1000000000000"), "Amount"),
                "amount melebihi DECIMAL(14,2) ditolak");
        System.out.println("[OK] MoneyTest");
    }

    private static void assertEquals(BigDecimal expected, BigDecimal actual) {
        if (expected.compareTo(actual) != 0) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void assertThrows(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException e) {
            return;
        }
        throw new AssertionError("Seharusnya gagal: " + message);
    }
}
