package gymflow.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import gymflow.membership.MembershipPlan;
import gymflow.util.Money;

public class Invoice {
    public static final String UNPAID = "UNPAID";
    public static final String PAID = "PAID";
    public static final String EXPIRED = "EXPIRED";
    private static final Set<String> ALLOWED_STATUSES = Set.of(UNPAID, PAID, EXPIRED);

    private final String id;
    private final String invoiceNumber;
    private final String planNameSnapshot;
    private final BigDecimal amount;
    private final int durationMonthsSnapshot;
    private String status;
    private final LocalDateTime issuedAt;
    private final LocalDateTime dueAt;
    private LocalDateTime paidAt;
    private final MembershipPlan plan;
    private Payment payment;

    public Invoice(MembershipPlan plan) {
        this(UUID.randomUUID().toString(), Objects.requireNonNull(plan, "Paket invoice wajib ada."),
                LocalDateTime.now());
    }

    private Invoice(String id, MembershipPlan plan, LocalDateTime issuedAt) {
        this(id, "INV-" + id, plan.getName(), plan.getPrice(), plan.getDurationMonths(),
                UNPAID, issuedAt, issuedAt.plusHours(24), null, plan, null);
    }

    public Invoice(String id, String invoiceNumber, String planNameSnapshot, BigDecimal amount,
            int durationMonthsSnapshot, String status, LocalDateTime issuedAt, LocalDateTime dueAt,
            LocalDateTime paidAt, MembershipPlan plan, Payment payment) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("ID invoice wajib diisi.");
        }
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new IllegalArgumentException("Nomor invoice wajib diisi.");
        }
        if (planNameSnapshot == null || planNameSnapshot.isBlank()) {
            throw new IllegalArgumentException("Nama paket pada invoice wajib diisi.");
        }
        Money.requireValidAmount(amount, "Nominal invoice");
        if (durationMonthsSnapshot <= 0 || durationMonthsSnapshot > MembershipPlan.MAX_DURATION_MONTHS) {
            throw new IllegalArgumentException("Durasi invoice harus 1–"
                    + MembershipPlan.MAX_DURATION_MONTHS + " bulan.");
        }
        if (status == null || !ALLOWED_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Status invoice tidak dikenal: " + status);
        }
        if (issuedAt == null || dueAt == null) {
            throw new IllegalArgumentException("Tanggal terbit dan jatuh tempo invoice wajib diisi.");
        }
        if (dueAt.isBefore(issuedAt)) {
            throw new IllegalArgumentException("Jatuh tempo invoice tidak boleh sebelum tanggal terbit.");
        }
        this.plan = Objects.requireNonNull(plan, "Paket invoice wajib ada.");
        if (PAID.equals(status)) {
            if (paidAt == null || payment == null || !Payment.PAID.equals(payment.getStatus())
                    || amount.compareTo(payment.getAmount()) != 0) {
                throw new IllegalArgumentException(
                        "Invoice PAID harus memiliki payment PAID yang nominalnya cocok dan paid_at.");
            }
        } else if (paidAt != null) {
            throw new IllegalArgumentException("Invoice berstatus " + status + " tidak boleh memiliki paid_at.");
        }
        if (payment != null && Payment.PAID.equals(payment.getStatus()) && !PAID.equals(status)) {
            throw new IllegalArgumentException("Payment PAID hanya boleh terpasang pada invoice PAID.");
        }
        this.id = id;
        this.invoiceNumber = invoiceNumber;
        this.planNameSnapshot = planNameSnapshot;
        this.amount = amount;
        this.durationMonthsSnapshot = durationMonthsSnapshot;
        this.status = status;
        this.issuedAt = issuedAt;
        this.dueAt = dueAt;
        this.paidAt = paidAt;
        this.payment = payment;
        if (payment != null) {
            payment.attachTo(id);
        }
    }

    public synchronized boolean pay(Payment payment) {
        if (!UNPAID.equals(getStatus()) || payment == null
                || amount.compareTo(payment.getAmount()) != 0) {
            return false;
        }
        if (this.payment != null && !(Payment.FAILED.equals(this.payment.getStatus())
                || Payment.EXPIRED.equals(this.payment.getStatus()))) {
            return false;
        }
        if (!payment.processFor(id)) {
            return false;
        }
        this.payment = payment;
        markAsPaid();
        return true;
    }

    /**
     * Menyelesaikan pembayaran QRIS yang sudah tercatat PENDING di DB setelah gateway
     * mengonfirmasi pembayaran. Tidak bisa dipakai tanpa baris pembayaran pending yang cocok.
     */
    public synchronized boolean completePendingPayment(Payment confirmedPayment) {
        if (confirmedPayment == null || payment == null
                || !payment.getId().equals(confirmedPayment.getId())
                || !(Payment.PENDING.equals(payment.getStatus()) || Payment.EXPIRED.equals(payment.getStatus()))
                || !(UNPAID.equals(status) || EXPIRED.equals(status))
                || amount.compareTo(confirmedPayment.getAmount()) != 0
                || !PAID.equals(confirmedPayment.getStatus())
                || confirmedPayment.getPaidAt() == null) {
            return false;
        }
        this.payment = confirmedPayment;
        confirmedPayment.attachTo(id);
        this.status = PAID;
        this.paidAt = confirmedPayment.getPaidAt();
        return true;
    }

    private void markAsPaid() {
        if (payment == null || !Payment.PAID.equals(payment.getStatus()) || payment.getPaidAt() == null) {
            throw new IllegalStateException("Invoice belum memiliki pembayaran yang berhasil.");
        }
        status = PAID;
        paidAt = payment.getPaidAt();
    }

    public boolean isExpired() {
        return EXPIRED.equals(status) || (UNPAID.equals(status) && !LocalDateTime.now().isBefore(dueAt));
    }

    public String getId() {
        return id;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public String getPlanNameSnapshot() {
        return planNameSnapshot;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDateTime getIssuedAt() {
        return issuedAt;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public MembershipPlan getPlan() {
        return plan;
    }

    public int getDurationMonthsSnapshot() {
        return durationMonthsSnapshot;
    }

    public Payment getPayment() {
        return payment;
    }

    public String getStatus() {
        return isExpired() ? EXPIRED : status;
    }
}
