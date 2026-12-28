package gymflow.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

import gymflow.user.AdminGym;

public class CashPayment extends Payment {
    private final AdminGym recordedBy;

    public CashPayment(BigDecimal amount, AdminGym recordedBy) {
        super(amount);
        this.recordedBy = Objects.requireNonNull(recordedBy, "Pembayaran tunai harus dicatat admin.");
    }

    public CashPayment(String id, BigDecimal amount, String status, LocalDateTime paidAt, AdminGym recordedBy) {
        super(id, amount, status, paidAt);
        this.recordedBy = Objects.requireNonNull(recordedBy, "Pembayaran tunai harus dicatat admin.");
    }

    @Override
    synchronized boolean process() {
        if (PAID.equals(status)) {
            return true;
        }
        if (!PENDING.equals(status)) {
            return false;
        }
        completePayment();
        return true;
    }

    public AdminGym getRecordedBy() {
        return recordedBy;
    }

    @Override
    public String getMethod() {
        return "CASH";
    }

    @Override
    public String getRecordedByUserId() {
        return recordedBy.getId();
    }
}
