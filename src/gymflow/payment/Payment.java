package gymflow.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

import gymflow.util.Money;

public abstract class Payment {
    public static final String PENDING = "PENDING";
    public static final String PAID = "PAID";
    public static final String FAILED = "FAILED";
    public static final String EXPIRED = "EXPIRED";
    private static final Set<String> ALLOWED_STATUSES = Set.of(PENDING, PAID, FAILED, EXPIRED);

    protected final String id;
    protected final BigDecimal amount;
    protected String status;
    protected LocalDateTime paidAt;
    private String invoiceId;

    protected Payment(BigDecimal amount) {
        this(UUID.randomUUID().toString(), amount, PENDING, null);
    }

    protected Payment(String id, BigDecimal amount, String status, LocalDateTime paidAt) {
        if (id == null || !id.matches("[A-Za-z0-9._~-]{1,50}")) {
            throw new IllegalArgumentException(
                    "ID pembayaran harus 1–50 karakter dan hanya memakai huruf, angka, titik, garis bawah, tilde, atau tanda hubung.");
        }
        Money.requireValidAmount(amount, "Nominal pembayaran");
        if (status == null || !ALLOWED_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Status pembayaran tidak dikenal: " + status);
        }
        if (PAID.equals(status) && paidAt == null) {
            throw new IllegalArgumentException("Pembayaran PAID harus memiliki paid_at.");
        }
        if (!PAID.equals(status) && paidAt != null) {
            throw new IllegalArgumentException("Pembayaran berstatus " + status + " tidak boleh memiliki paid_at.");
        }
        this.id = id;
        this.amount = amount;
        this.status = status;
        this.paidAt = paidAt;
    }

    public String getId() {
        return id;
    }

    public String getStatus() {
        return status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    protected void completePayment() {
        paidAt = LocalDateTime.now();
        status = PAID;
    }

    synchronized boolean processFor(String invoiceId) {
        if (this.invoiceId != null || !process() || !PAID.equals(status)) {
            return false;
        }
        attachTo(invoiceId);
        return true;
    }

    void attachTo(String invoiceId) {
        if (invoiceId == null || invoiceId.isBlank()) {
            throw new IllegalArgumentException("ID invoice wajib diisi saat memasang pembayaran.");
        }
        if (this.invoiceId != null && !this.invoiceId.equals(invoiceId)) {
            throw new IllegalStateException("Pembayaran sudah terpasang pada invoice lain.");
        }
        this.invoiceId = invoiceId;
    }

    abstract boolean process();

    public abstract String getMethod();

    public String getProvider() {
        return null;
    }

    public String getProviderReference() {
        return null;
    }

    public String getRecordedByUserId() {
        return null;
    }
}
