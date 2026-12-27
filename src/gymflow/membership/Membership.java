package gymflow.membership;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;

import gymflow.payment.Invoice;
import gymflow.payment.Payment;

public class Membership {
    public static final String INACTIVE = "INACTIVE";
    public static final String ACTIVE = "ACTIVE";
    public static final String EXPIRED = "EXPIRED";
    private static final Set<String> ALLOWED_STATUSES = Set.of(INACTIVE, ACTIVE, EXPIRED);

    private final String id;
    private LocalDate startDate;
    private LocalDate endDate;
    private String status;
    private MembershipPlan plan;

    public Membership() {
        this(java.util.UUID.randomUUID().toString(), null, null, INACTIVE, null);
    }

    public Membership(String id, LocalDate startDate, LocalDate endDate, String status, MembershipPlan plan) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("ID membership wajib diisi.");
        }
        if (status == null || !ALLOWED_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Status membership tidak dikenal: " + status);
        }
        if (!INACTIVE.equals(status)) {
            if (startDate == null || endDate == null || plan == null) {
                throw new IllegalArgumentException(
                        "Membership " + status + " harus memiliki tanggal mulai, tanggal akhir, dan paket.");
            }
            if (endDate.isBefore(startDate)) {
                throw new IllegalArgumentException("Tanggal akhir membership tidak boleh sebelum tanggal mulai.");
            }
        }
        this.id = id;
        this.startDate = startDate;
        this.endDate = endDate;
        this.status = status;
        this.plan = plan;
    }

    /**
     * Satu-satunya jalur aktivasi/perpanjangan membership. Metode ini menolak invoice yang
     * belum berstatus PAID dan belum memiliki pembayaran PAID dengan nominal yang cocok.
     */
    public void activateFromPaidInvoice(Invoice invoice) {
        if (invoice == null || !Invoice.PAID.equals(invoice.getStatus()) || invoice.getPayment() == null
                || !Payment.PAID.equals(invoice.getPayment().getStatus())
                || invoice.getAmount().compareTo(invoice.getPayment().getAmount()) != 0
                || invoice.getPlan() == null) {
            throw new IllegalArgumentException("Membership hanya dapat diaktifkan dari invoice yang sudah PAID.");
        }
        int durationMonths = invoice.getDurationMonthsSnapshot();
        if (durationMonths <= 0 || durationMonths > MembershipPlan.MAX_DURATION_MONTHS) {
            throw new IllegalArgumentException("Durasi invoice di luar batas yang diizinkan (1–"
                    + MembershipPlan.MAX_DURATION_MONTHS + " bulan).");
        }
        MembershipPlan paidPlan = Objects.requireNonNull(invoice.getPlan(), "Paket membership wajib ada.");
        LocalDate today = LocalDate.now();
        boolean extending = ACTIVE.equals(status) && startDate != null && endDate != null
                && !today.isBefore(startDate) && today.isBefore(endDate);
        LocalDate base = extending ? endDate : today;
        LocalDate newEndDate;
        try {
            newEndDate = base.plusMonths(durationMonths);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Tanggal akhir membership tidak valid.", e);
        }
        if (newEndDate.getYear() > 9999) {
            throw new IllegalArgumentException("Tanggal akhir membership terlalu jauh.");
        }
        if (!extending) {
            startDate = today;
        }
        endDate = newEndDate;
        this.plan = paidPlan;
        status = ACTIVE;
    }

    public String getId() {
        return id;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public MembershipPlan getPlan() {
        return plan;
    }

    public String getStatus() {
        if (ACTIVE.equals(status) && endDate != null && !LocalDate.now().isBefore(endDate)) {
            return EXPIRED;
        }
        return status;
    }
}
