package gymflow.membership;

import java.math.BigDecimal;
import java.util.UUID;

import gymflow.util.Money;

public class MembershipPlan {
    public static final int MAX_DURATION_MONTHS = 120;

    private final String id;
    private final String name;
    private final String type;
    private final BigDecimal price;
    private final int durationMonths;
    private final boolean active;

    public MembershipPlan(String name, String type, BigDecimal price, int durationMonths, boolean active) {
        this(UUID.randomUUID().toString(), name, type, price, durationMonths, active);
    }

    public MembershipPlan(String id, String name, String type, BigDecimal price, int durationMonths, boolean active) {
        if (id == null || id.isBlank() || id.length() > 36) {
            throw new IllegalArgumentException("ID paket harus berisi 1–36 karakter.");
        }
        this.id = id;
        this.name = requiredText(name, 100, "Nama paket");
        this.type = requiredText(type, 50, "Tipe paket");
        if (durationMonths <= 0 || durationMonths > MAX_DURATION_MONTHS) {
            throw new IllegalArgumentException("Durasi paket harus 1–" + MAX_DURATION_MONTHS + " bulan.");
        }
        this.durationMonths = durationMonths;
        this.price = Money.requireWholeRupiah(price, "Harga paket");
        this.active = active;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public int getDurationMonths() {
        return durationMonths;
    }

    public boolean isAvailable() {
        return active;
    }

    public MembershipPlan withPriceAndActive(BigDecimal newPrice, boolean newActive) {
        return new MembershipPlan(id, name, type, newPrice, durationMonths, newActive);
    }

    private static String requiredText(String value, int maxLength, String label) {
        if (value == null || value.isBlank() || value.strip().length() > maxLength) {
            throw new IllegalArgumentException(label + " harus berisi 1–" + maxLength + " karakter.");
        }
        return value.strip();
    }
}
