package gymflow.user;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import gymflow.membership.Membership;
import gymflow.membership.MembershipPlan;
import gymflow.payment.Invoice;
import gymflow.payment.Payment;
import gymflow.util.Money;

public class Member extends User {
    private final String memberId;
    private final LocalDate joinedAt;
    private Membership membership;
    private final ArrayList<Invoice> invoices;

    public Member(String name, String email, String password) {
        super(name, email, password);
        memberId = UUID.randomUUID().toString();
        joinedAt = LocalDate.now();
        invoices = new ArrayList<>();
    }

    public Member(String id, String name, String email, String passwordHash, String memberId,
            LocalDate joinedAt, Membership membership, List<Invoice> invoices) {
        super(id, name, email, passwordHash);
        if (memberId == null || memberId.isBlank() || memberId.length() > 36) {
            throw new IllegalArgumentException("ID member harus berisi 1–36 karakter.");
        }
        if (joinedAt == null) {
            throw new IllegalArgumentException("Tanggal bergabung member wajib diisi.");
        }
        if (invoices == null) {
            throw new IllegalArgumentException("Daftar invoice member wajib ada.");
        }
        for (Invoice invoice : invoices) {
            if (invoice == null) {
                throw new IllegalArgumentException("Daftar invoice member tidak boleh memuat null.");
            }
        }
        this.memberId = memberId;
        this.joinedAt = joinedAt;
        this.membership = membership;
        this.invoices = new ArrayList<>(invoices);
    }

    public String getMemberId() {
        return memberId;
    }

    public LocalDate getJoinedAt() {
        return joinedAt;
    }

    public synchronized Invoice buyMembership(MembershipPlan plan) {
        if (plan == null || !plan.isAvailable()) {
            throw new IllegalArgumentException("Paket membership sedang tidak tersedia.");
        }
        Invoice invoice = new Invoice(plan);
        invoices.add(invoice);
        return invoice;
    }

    public synchronized boolean payInvoice(Invoice invoice, Payment payment) {
        if (!invoices.contains(invoice) || !Invoice.UNPAID.equals(invoice.getStatus())
                || payment == null || invoice.getAmount().compareTo(payment.getAmount()) != 0) {
            return false;
        }
        if (!invoice.pay(payment)) {
            return false;
        }
        Membership updated = nextMembership();
        updated.activateFromPaidInvoice(invoice);
        membership = updated;
        return true;
    }

    /**
     * Finalisasi pembayaran QRIS yang sebelumnya tersimpan PENDING di DB.
     */
    public synchronized boolean settleQrisPayment(Invoice invoice, Payment confirmedPayment) {
        if (!invoices.contains(invoice) || !invoice.completePendingPayment(confirmedPayment)) {
            return false;
        }
        Membership updated = nextMembership();
        updated.activateFromPaidInvoice(invoice);
        membership = updated;
        return true;
    }

    private Membership nextMembership() {
        if (membership == null) {
            return new Membership();
        }
        return new Membership(membership.getId(), membership.getStartDate(), membership.getEndDate(),
                membership.getStatus(), membership.getPlan());
    }

    public Membership getMembership() {
        return membership;
    }

    public synchronized ArrayList<Invoice> getInvoices() {
        return new ArrayList<>(invoices);
    }

    @Override
    public void showDashboard() {
        System.out.println("\nMember: " + getName());
        if (membership == null) {
            System.out.println("Belum memiliki membership.");
        } else {
            System.out.printf("Membership %s: %s (tanggal berakhir %s)%n",
                    membership.getStatus(), membership.getPlan().getName(), membership.getEndDate());
        }
        for (Invoice invoice : getInvoices()) {
            System.out.printf("%s | %s | %s | %s%n", invoice.getInvoiceNumber(),
                    invoice.getPlanNameSnapshot(), Money.format(invoice.getAmount()), invoice.getStatus());
        }
    }
}
