package gymflow.membership;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import gymflow.payment.CashPayment;
import gymflow.payment.Invoice;
import gymflow.payment.Payment;
import gymflow.payment.QrisPayment;
import gymflow.user.AdminGym;
import gymflow.user.Member;

public final class MembershipPlanTest {
    private MembershipPlanTest() {
    }

    public static void main(String[] args) {
        MembershipPlan plan = new MembershipPlan("Gold", "Bulanan", new BigDecimal("250000"), 1, true);
        assertEquals(1, plan.getDurationMonths(), "durasi");
        assertThrows(() -> new MembershipPlan("X", "Y", new BigDecimal("100.50"), 1, true), "harga desimal");
        assertThrows(() -> new MembershipPlan("X", "Y", new BigDecimal("1000000000000"), 1, true),
                "harga di atas batas");
        assertThrows(() -> new MembershipPlan("X", "Y", new BigDecimal("1000"), 0, true), "durasi 0");
        assertThrows(() -> new MembershipPlan("X", "Y", new BigDecimal("1000"), 121, true), "durasi 121");
        assertThrows(() -> plan.withPriceAndActive(BigDecimal.ZERO, true), "harga nol");

        Membership inactive = new Membership();
        assertEquals(Membership.INACTIVE, inactive.getStatus(), "status awal");
        LocalDate today = LocalDate.now();
        Membership active = new Membership("m1", today.minusDays(1), today.plusDays(10), Membership.ACTIVE, plan);
        assertEquals(Membership.ACTIVE, active.getStatus(), "aktif");
        assertThrows(() -> new Membership("m2", today.minusDays(1), today.plusDays(1), Membership.ACTIVE, null),
                "ACTIVE tanpa paket");
        assertThrows(() -> new Membership("m3", today.plusDays(2), today.plusDays(1), Membership.ACTIVE, plan),
                "end sebelum start");
        assertThrows(() -> new Membership("m4", null, null, "BROKEN", null), "status tak dikenal");

        AdminGym admin = new AdminGym("Admin", "admin@test.local", "password123");
        Invoice invoice = new Invoice(plan);
        Payment qrisPending = new QrisPayment(invoice.getAmount());
        assertTrue(invoice.pay(qrisPending) == false, "QRIS pending tidak bisa melunasi invoice");

        CashPayment cash = new CashPayment(invoice.getAmount(), admin);
        Invoice paid = new Invoice("i1", "INV-1", plan.getName(), plan.getPrice(), plan.getDurationMonths(),
                Invoice.UNPAID, LocalDateTime.now(), LocalDateTime.now().plusHours(1), null, plan, null);
        assertTrue(paid.pay(cash), "cash melunasi invoice");
        assertEquals(Invoice.PAID, paid.getStatus(), "invoice PAID");
        assertTrue(paid.getPaidAt() != null, "paidAt terisi");
        active.activateFromPaidInvoice(paid);
        assertEquals(Membership.ACTIVE, active.getStatus(), "aktivasi dari paid invoice");
        assertTrue(active.getEndDate().isAfter(today), "end date diperpanjang");

        assertThrows(() -> new Invoice("i2", "INV-2", plan.getName(), plan.getPrice(), 1, Invoice.PAID,
                LocalDateTime.now(), LocalDateTime.now().plusHours(1), null, plan, null),
                "invoice PAID tanpa paidAt/payment");
        assertThrows(() -> new Invoice("i3", "INV-3", plan.getName(), new BigDecimal("1000"), 0, Invoice.UNPAID,
                LocalDateTime.now(), LocalDateTime.now(), null, plan, null), "durasi 0");
        assertThrows(() -> new Invoice("i4", "INV-4", plan.getName(), BigDecimal.ZERO, 1, Invoice.UNPAID,
                LocalDateTime.now(), LocalDateTime.now(), null, plan, null), "amount nol");
        assertThrows(() -> new QrisPayment("q1", new BigDecimal("1000"), Payment.PAID, null,
                "MIDTRANS", null), "payment PAID tanpa paidAt");
        assertThrows(() -> new QrisPayment("q id invalid", new BigDecimal("1000"), Payment.PENDING, null,
                "MIDTRANS", null), "payment id di luar pola order_id");
        assertThrows(() -> new Invoice("i-due", "INV-DUE", plan.getName(), plan.getPrice(), 1, Invoice.UNPAID,
                LocalDateTime.now(), LocalDateTime.now().minusMinutes(1), null, plan, null),
                "dueAt sebelum issuedAt");

        QrisPayment attachedPending = new QrisPayment(plan.getPrice());
        new Invoice("i-a", "INV-A", plan.getName(), plan.getPrice(), 1, Invoice.UNPAID,
                LocalDateTime.now(), LocalDateTime.now().plusHours(1), null, plan, attachedPending);
        assertThrowsState(() -> new Invoice("i-b", "INV-B", plan.getName(), plan.getPrice(), 1, Invoice.UNPAID,
                LocalDateTime.now(), LocalDateTime.now().plusHours(1), null, plan, attachedPending),
                "payment tidak boleh dipasang ke invoice kedua");

        assertThrows(() -> new AdminGym("a-invalid", "Admin", "bukan-email", "legacy-hash"),
                "email loaded invalid");
        assertThrows(() -> new AdminGym("a-hash", "Admin", "admin.valid@example.test", " "),
                "hash loaded kosong");
        assertThrows(() -> new Member("m-invalid", "Nama", "member.valid@example.test", "legacy-hash",
                null, LocalDate.now(), null, List.of()), "memberId loaded kosong");
        assertThrows(() -> new Member("m-invalid2", "Nama", "member.valid@example.test", "legacy-hash",
                "member-id", null, null, List.of()), "joinedAt loaded null");
        assertThrows(() -> new Member("m-invalid3", "Nama", "member.valid@example.test", "legacy-hash",
                "member-id", LocalDate.now(), null, null), "invoices loaded null");
        System.out.println("[OK] MembershipPlanTest");
    }

    private static void assertEquals(Object expected, Object actual, String label) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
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

    private static void assertThrowsState(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalStateException e) {
            return;
        }
        throw new AssertionError("Seharusnya gagal dengan IllegalStateException: " + message);
    }
}
