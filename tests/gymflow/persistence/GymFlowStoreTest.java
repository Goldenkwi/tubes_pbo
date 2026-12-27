package gymflow.persistence;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import gymflow.config.Config;
import gymflow.membership.Membership;
import gymflow.membership.MembershipPlan;
import gymflow.payment.Invoice;
import gymflow.payment.MidtransService;
import gymflow.payment.Payment;
import gymflow.payment.PaymentGateway;
import gymflow.payment.PaymentGateway.GatewayException;
import gymflow.payment.PaymentGateway.Outcome;
import gymflow.payment.PaymentGateway.Status;
import gymflow.user.AdminGym;
import gymflow.user.Member;
import gymflow.user.User;

/**
 * Uji integrasi alur QRIS dengan fake PaymentGateway dan MySQL dari environment memakai
 * database sementara per run (dibuat lalu dihapus) sehingga tidak mengotori tubes_pbo.
 */
public final class GymFlowStoreTest {
    private static boolean skipped;

    private GymFlowStoreTest() {
    }

    public static boolean wasSkipped() {
        return skipped;
    }

    public static void main(String[] args) throws Exception {
        skipped = false;
        String baseUrl = System.getenv().getOrDefault("GYMFLOW_DB_URL",
                "jdbc:mysql://localhost:3306/tubes_pbo");
        String user = System.getenv().getOrDefault("GYMFLOW_DB_USER", "root");
        String password = System.getenv().getOrDefault("GYMFLOW_DB_PASSWORD", "");

        int slash = baseUrl.lastIndexOf('/');
        if (slash < 0) {
            skipped = true;
            System.out.println("[SKIP] GymFlowStoreTest: format GYMFLOW_DB_URL tidak dikenali");
            return;
        }
        String hostPart = baseUrl.substring(0, slash + 1);
        String databaseAndQuery = baseUrl.substring(slash + 1);
        int question = databaseAndQuery.indexOf('?');
        String query = question < 0 ? "" : databaseAndQuery.substring(question);
        String suffix = Long.toString(System.nanoTime(), 36);
        String database = "tubes_pbo_store_test_" + suffix;

        try (Connection server = DriverManager.getConnection(hostPart, user, password);
                Statement statement = server.createStatement()) {
            statement.executeUpdate("CREATE DATABASE `" + database + "` CHARACTER SET utf8mb4");
        } catch (SQLException e) {
            skipped = true;
            System.out.println("[SKIP] GymFlowStoreTest: tidak bisa membuat database uji (" + e.getMessage() + ")");
            return;
        }

        Config config = new Config(hostPart + database + query, user, password);
        try {
            config.createTable();
            runTests(config, suffix);
            System.out.println("[OK] GymFlowStoreTest (fake gateway, database sementara)");
        } finally {
            try (Connection server = DriverManager.getConnection(hostPart, user, password);
                    Statement statement = server.createStatement()) {
                statement.executeUpdate("DROP DATABASE IF EXISTS `" + database + "`");
            } catch (SQLException ignored) {
                // best effort cleanup
            }
        }
    }

    private static void runTests(Config config, String suffix) throws Exception {
        FakeGateway gateway = new FakeGateway();
        GymFlowStore store = new GymFlowStore(config, gateway);

        String adminEmail = "admin.test." + suffix + "@example.test";
        store.ensureAdmin(adminEmail, "password123");
        AdminGym admin = findAdmin(store.load(), adminEmail);
        MembershipPlan plan = new MembershipPlan("Plan Test " + suffix, "Bulanan",
                new BigDecimal("150000"), 1, true);
        store.addPlan(plan);

        // 1) Alur QRIS normal lewat fake gateway (probe NOT_FOUND -> create -> PAID).
        Member member1 = newMember(suffix + "a");
        store.register(member1);
        Invoice invoice1 = store.buyMembership(member1.getMemberId(), plan.getId());
        assertTrue(store.payByQris(member1.getMemberId(), invoice1.getId()), "QRIS normal lunas");
        GymFlowStore.Snapshot after1 = store.load();
        Member loaded1 = findMember(after1, member1.getMemberId());
        Invoice loadedInvoice1 = findInvoice(loaded1, invoice1.getId());
        assertEquals(Invoice.PAID, loadedInvoice1.getStatus(), "invoice1 PAID");
        assertEquals(Payment.PAID, loadedInvoice1.getPayment().getStatus(), "payment1 PAID");
        assertTrue(loadedInvoice1.getPayment().getProviderReference().startsWith("https://pay.test/"),
                "provider_reference tersimpan");
        assertEquals(Membership.ACTIVE, loaded1.getMembership().getStatus(), "membership1 aktif");
        assertEquals(LocalDate.now().plusMonths(1), loaded1.getMembership().getEndDate(), "end date 1 bulan");

        // 2) Rekonsiliasi QRIS setelah invoice & payment EXPIRED (settlement pasca-expired).
        Member member2 = newMember(suffix + "b");
        store.register(member2);
        Invoice invoice2 = store.buyMembership(member2.getMemberId(), plan.getId());
        String payment2Id = UUID.randomUUID().toString();
        execute(config, "UPDATE invoices SET issued_at = ?, due_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(1)),
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(5)), invoice2.getId());
        insertQrisPayment(config, payment2Id, invoice2.getId(), "https://pay.test/old-" + payment2Id,
                invoice2.getAmount(), "PENDING");
        store.synchronizeStatuses();
        assertEquals("EXPIRED", queryString(config, "SELECT status FROM invoices WHERE id = ?", invoice2.getId()),
                "invoice2 expired");
        assertEquals("EXPIRED", queryString(config, "SELECT status FROM payments WHERE id = ?", payment2Id),
                "payment2 expired");
        gateway.created = true;
        gateway.statusOverride = new Status("settlement", "accept", Outcome.PAID);
        GymFlowStore.QrisCheckResult reconcile =
                store.reconcileQrisPayment(member2.getMemberId(), invoice2.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.PAID, reconcile.outcome(), "rekonsiliasi PAID pasca-expired");
        Member loaded2 = findMember(store.load(), member2.getMemberId());
        Invoice loadedInvoice2 = findInvoice(loaded2, invoice2.getId());
        assertEquals(Invoice.PAID, loadedInvoice2.getStatus(), "invoice2 PAID setelah rekonsiliasi");
        assertEquals(Payment.PAID, loadedInvoice2.getPayment().getStatus(), "payment2 PAID");
        LocalDate endAfterFirst = loaded2.getMembership().getEndDate();
        assertEquals(LocalDate.now().plusMonths(1), endAfterFirst, "membership2 aktif 1 bulan");
        GymFlowStore.QrisCheckResult repeat =
                store.reconcileQrisPayment(member2.getMemberId(), invoice2.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.ALREADY_PAID, repeat.outcome(), "rekonsiliasi idempoten");
        Member loaded2Again = findMember(store.load(), member2.getMemberId());
        assertEquals(endAfterFirst, loaded2Again.getMembership().getEndDate(),
                "membership tidak diperpanjang dua kali");

        // 2b) Rekonsiliasi PENDING tanpa URL tersimpan.
        Member memberMissingUrl = newMember(suffix + "u");
        store.register(memberMissingUrl);
        Invoice invoiceMissing = store.buyMembership(memberMissingUrl.getMemberId(), plan.getId());
        String missingPaymentId = UUID.randomUUID().toString();
        insertQrisPayment(config, missingPaymentId, invoiceMissing.getId(), null,
                invoiceMissing.getAmount(), "PENDING");
        gateway = new FakeGateway();
        gateway.created = true;
        gateway.statusOverride = new Status("settlement", "accept", Outcome.PAID);
        store = new GymFlowStore(config, gateway);
        GymFlowStore.QrisCheckResult missing =
                store.reconcileQrisPayment(memberMissingUrl.getMemberId(), invoiceMissing.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.PAID, missing.outcome(), "PENDING tanpa URL bisa direkonsiliasi");

        // 3) Error ambigu/auth/konfigurasi/lokal tidak boleh menandai FAILED dan tunai tetap terblokir.
        Member member3 = newMember(suffix + "c");
        store = new GymFlowStore(config, new FakeGateway());
        store.register(member3);
        Invoice invoice3 = store.buyMembership(member3.getMemberId(), plan.getId());
        gateway = new FakeGateway();
        gateway.statusOverride = new Status("not_found", null, Outcome.NOT_FOUND);
        gateway.createFailure = new GatewayException("401 auth gagal", false);
        store = new GymFlowStore(config, gateway);
        assertTrue(!store.payByQris(member3.getMemberId(), invoice3.getId()), "create 401 ambigu gagal");
        assertEquals("PENDING", queryString(config, "SELECT status FROM payments WHERE invoice_id = ?",
                invoice3.getId()), "error non-retryable ambigu mempertahankan PENDING");
        assertTrue(!store.recordCashPayment(admin.getId(), member3.getMemberId(), invoice3.getId(),
                invoice3.getAmount()), "tunai tetap terblokir selama QRIS belum final gagal");
        GymFlowStore.QrisCheckResult cancelledAfterError =
                store.cancelQrisPayment(member3.getMemberId(), invoice3.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.CANCELLED, cancelledAfterError.outcome(),
                "pembatalan eksplisit setelah error");
        assertTrue(store.recordCashPayment(admin.getId(), member3.getMemberId(), invoice3.getId(),
                invoice3.getAmount()), "tunai bisa dicatat setelah pembatalan eksplisit");

        Member memberConfig = newMember(suffix + "cfg");
        store = new GymFlowStore(config, new FakeGateway());
        store.register(memberConfig);
        Invoice invoiceConfig = store.buyMembership(memberConfig.getMemberId(), plan.getId());
        String configPaymentId = UUID.randomUUID().toString();
        insertQrisPayment(config, configPaymentId, invoiceConfig.getId(), "https://pay.test/cfg-" + configPaymentId,
                invoiceConfig.getAmount(), "PENDING");
        gateway = new FakeGateway();
        gateway.configFailure = new IllegalStateException("SERVER_KEY belum dikonfigurasi");
        store = new GymFlowStore(config, gateway);
        assertTrue(!store.payByQris(memberConfig.getMemberId(), invoiceConfig.getId()),
                "error konfigurasi saat bayar QRIS");
        assertEquals("PENDING", queryString(config, "SELECT status FROM payments WHERE id = ?", configPaymentId),
                "error konfigurasi tidak mengubah status");
        GymFlowStore.QrisCheckResult configReconcile =
                store.reconcileQrisPayment(memberConfig.getMemberId(), invoiceConfig.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.ERROR, configReconcile.outcome(),
                "rekonsiliasi error konfigurasi menjadi ERROR");
        GymFlowStore.QrisCheckResult configCancel =
                store.cancelQrisPayment(memberConfig.getMemberId(), invoiceConfig.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.ERROR, configCancel.outcome(),
                "cancel error konfigurasi menjadi ERROR");
        assertEquals("PENDING", queryString(config, "SELECT status FROM payments WHERE id = ?", configPaymentId),
                "status tetap PENDING setelah seluruh error konfigurasi");
        assertTrue(!store.recordCashPayment(admin.getId(), memberConfig.getMemberId(), invoiceConfig.getId(),
                invoiceConfig.getAmount()), "tunai tetap terblokir pada error konfigurasi");

        gateway = new FakeGateway();
        gateway.checkFailure = new IllegalArgumentException("validasi lokal gagal");
        store = new GymFlowStore(config, gateway);
        GymFlowStore.QrisCheckResult runtimeReconcile =
                store.reconcileQrisPayment(memberConfig.getMemberId(), invoiceConfig.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.ERROR, runtimeReconcile.outcome(),
                "IllegalArgumentException saat cek status menjadi ERROR");
        assertEquals("PENDING", queryString(config, "SELECT status FROM payments WHERE id = ?", configPaymentId),
                "IllegalArgumentException tidak menandai FAILED");

        // Status final eksplisit dari gateway menjadi FAILED dan membuka jalur tunai.
        gateway = new FakeGateway();
        gateway.statusOverride = new Status("expire", null, Outcome.FAILED);
        store = new GymFlowStore(config, gateway);
        GymFlowStore.QrisCheckResult explicitFail =
                store.reconcileQrisPayment(memberConfig.getMemberId(), invoiceConfig.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.FAILED, explicitFail.outcome(),
                "status final eksplisit gateway menjadi FAILED");
        assertEquals("FAILED", queryString(config, "SELECT status FROM payments WHERE id = ?", configPaymentId),
                "payment FAILED setelah status final gateway");
        assertTrue(store.recordCashPayment(admin.getId(), memberConfig.getMemberId(), invoiceConfig.getId(),
                invoiceConfig.getAmount()), "tunai dapat dicatat setelah gateway final gagal");

        // 4) Rekonsiliasi PENDING -> cancel di gateway -> tunai bisa dicatat (idempoten).
        Member member5 = newMember(suffix + "e");
        store = new GymFlowStore(config, new FakeGateway());
        store.register(member5);
        Invoice invoice5 = store.buyMembership(member5.getMemberId(), plan.getId());
        String payment5Id = UUID.randomUUID().toString();
        insertQrisPayment(config, payment5Id, invoice5.getId(), "https://pay.test/hold-" + payment5Id,
                invoice5.getAmount(), "PENDING");
        gateway = new FakeGateway();
        gateway.statusOverride = new Status("pending", null, Outcome.PENDING);
        store = new GymFlowStore(config, gateway);
        GymFlowStore.QrisCheckResult pending =
                store.reconcileQrisPayment(member5.getMemberId(), invoice5.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.PENDING, pending.outcome(), "masih PENDING");
        GymFlowStore.QrisCheckResult cancelled =
                store.cancelQrisPayment(member5.getMemberId(), invoice5.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.CANCELLED, cancelled.outcome(), "pembatalan berhasil");
        assertTrue(gateway.cancelCalls == 1, "gateway.cancel dipanggil sekali");
        assertEquals("FAILED", queryString(config, "SELECT status FROM payments WHERE id = ?", payment5Id),
                "payment5 FAILED setelah cancel");
        GymFlowStore.QrisCheckResult cancelAgain =
                store.cancelQrisPayment(member5.getMemberId(), invoice5.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.CANCELLED, cancelAgain.outcome(), "cancel idempoten");
        assertTrue(gateway.cancelCalls == 1, "cancel tidak memanggil gateway dua kali");
        assertTrue(store.recordCashPayment(admin.getId(), member5.getMemberId(), invoice5.getId(),
                invoice5.getAmount()), "tunai bisa dicatat setelah cancel");

        // 4b) Cancel invoice EXPIRED: idempoten, status terminal FAILED, gateway tidak dipanggil ulang.
        Member memberExpired = newMember(suffix + "x");
        store.register(memberExpired);
        Invoice invoiceExpired = store.buyMembership(memberExpired.getMemberId(), plan.getId());
        String expiredPaymentId = UUID.randomUUID().toString();
        execute(config, "UPDATE invoices SET issued_at = ?, due_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(1)),
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(10)), invoiceExpired.getId());
        insertQrisPayment(config, expiredPaymentId, invoiceExpired.getId(), "https://pay.test/exp-" + expiredPaymentId,
                invoiceExpired.getAmount(), "PENDING");
        store.synchronizeStatuses();
        assertEquals("EXPIRED", queryString(config, "SELECT status FROM payments WHERE id = ?", expiredPaymentId),
                "payment invoice expired tersinkron EXPIRED");
        gateway = new FakeGateway();
        gateway.statusOverride = new Status("pending", null, Outcome.PENDING);
        store = new GymFlowStore(config, gateway);
        GymFlowStore.QrisCheckResult expiredCancel1 =
                store.cancelQrisPayment(memberExpired.getMemberId(), invoiceExpired.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.CANCELLED, expiredCancel1.outcome(),
                "cancel invoice expired berhasil");
        assertEquals("FAILED", queryString(config, "SELECT status FROM payments WHERE id = ?", expiredPaymentId),
                "invoice expired dibatalkan menjadi FAILED terminal");
        GymFlowStore.QrisCheckResult expiredCancel2 =
                store.cancelQrisPayment(memberExpired.getMemberId(), invoiceExpired.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.CANCELLED, expiredCancel2.outcome(),
                "cancel invoice expired idempoten");
        assertTrue(gateway.cancelCalls == 1, "cancel invoice expired tidak memanggil gateway berulang");

        // Sinkronisasi membership ACTIVE yang melewati end_date menjadi EXPIRED.
        execute(config, """
                UPDATE memberships SET start_date = ?, end_date = ?, status = 'ACTIVE'
                WHERE member_id = ?
                """, java.sql.Date.valueOf(LocalDate.now().minusDays(30)),
                java.sql.Date.valueOf(LocalDate.now().minusDays(1)), member5.getMemberId());
        store.synchronizeStatuses();
        assertEquals("EXPIRED", queryString(config, "SELECT status FROM memberships WHERE member_id = ?",
                member5.getMemberId()), "membership expired tersinkron");

        // 5) URL panjang >512 + PAID tetap finalisasi + membership, referensi disimpan NULL.
        Member member6 = newMember(suffix + "f");
        store = new GymFlowStore(config, new FakeGateway());
        store.register(member6);
        Invoice invoice6 = store.buyMembership(member6.getMemberId(), plan.getId());
        gateway = new FakeGateway();
        String longUrl = "https://pay.test/" + "x".repeat(600);
        gateway.createResult = longUrl;
        store = new GymFlowStore(config, gateway);
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        boolean paid6;
        try {
            System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
            paid6 = store.payByQris(member6.getMemberId(), invoice6.getId());
        } finally {
            System.setOut(originalOut);
        }
        String output6 = captured.toString(StandardCharsets.UTF_8);
        assertTrue(paid6, "URL panjang + PAID tetap lunas");
        assertTrue(output6.contains(longUrl), "URL panjang tetap ditampilkan");
        assertEquals("PAID", queryString(config, "SELECT status FROM invoices WHERE id = ?", invoice6.getId()),
                "invoice PAID meski URL >512");
        assertEquals("PAID", queryString(config, "SELECT status FROM payments WHERE invoice_id = ?",
                invoice6.getId()), "payment PAID meski URL >512");
        assertTrue(queryString(config, "SELECT provider_reference FROM payments WHERE invoice_id = ?",
                invoice6.getId()) == null, "referensi terlalu panjang disimpan NULL");
        Member loaded6 = findMember(store.load(), member6.getMemberId());
        assertEquals(Membership.ACTIVE, loaded6.getMembership().getStatus(),
                "membership aktif setelah finalisasi URL panjang");

        // 6) Mode simulasi hanya memproses transaksi SIM-; transaksi nyata dibiarkan PENDING.
        Member memberSim = newMember(suffix + "s");
        store = new GymFlowStore(config, new FakeGateway());
        store.register(memberSim);
        Invoice invoiceRealInSim = store.buyMembership(memberSim.getMemberId(), plan.getId());
        String realForSimId = UUID.randomUUID().toString();
        insertQrisPayment(config, realForSimId, invoiceRealInSim.getId(), "https://real-midtrans.example/pay",
                invoiceRealInSim.getAmount(), "PENDING");
        FakeGateway simGateway = new FakeGateway();
        simGateway.simulation = true;
        store = new GymFlowStore(config, simGateway);
        GymFlowStore.QrisCheckResult simReject =
                store.reconcileQrisPayment(memberSim.getMemberId(), invoiceRealInSim.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.ERROR, simReject.outcome(),
                "simulasi menolak transaksi QRIS nyata");
        assertEquals("PENDING", queryString(config, "SELECT status FROM payments WHERE id = ?", realForSimId),
                "transaksi nyata tidak diubah oleh mode simulasi");
        assertTrue(!store.payByQris(memberSim.getMemberId(), invoiceRealInSim.getId()),
                "mode simulasi tidak memproses PENDING nyata");
        GymFlowStore.QrisCheckResult simCancelReject =
                store.cancelQrisPayment(memberSim.getMemberId(), invoiceRealInSim.getId());
        assertEquals(GymFlowStore.QrisCheckOutcome.ERROR, simCancelReject.outcome(),
                "mode simulasi menolak cancel transaksi nyata");
        assertTrue(simGateway.cancelCalls == 0, "gateway simulasi tidak dipanggil untuk transaksi nyata");
        assertEquals("PENDING", queryString(config, "SELECT status FROM payments WHERE id = ?", realForSimId),
                "status transaksi nyata tetap PENDING");
        Member memberSimNew = newMember(suffix + "t");
        store.register(memberSimNew);
        Invoice invoiceSimNew = store.buyMembership(memberSimNew.getMemberId(), plan.getId());
        assertTrue(store.payByQris(memberSimNew.getMemberId(), invoiceSimNew.getId()),
                "transaksi baru milik simulasi (SIM-) boleh lunas");
        assertEquals("PAID", queryString(config, "SELECT status FROM invoices WHERE id = ?", invoiceSimNew.getId()),
                "invoice transaksi SIM- lunas");

        // 7) Race pembuatan order QRIS: create kedua duplicate 4xx, probe menemukan order pertama.
        Member memberRace = newMember(suffix + "r");
        store = new GymFlowStore(config, new FakeGateway());
        store.register(memberRace);
        Invoice invoiceRace = store.buyMembership(memberRace.getMemberId(), plan.getId());
        RaceGateway raceGateway = new RaceGateway();
        GymFlowStore raceStore = new GymFlowStore(config, raceGateway);
        CountDownLatch raceStart = new CountDownLatch(1);
        AtomicReference<Throwable> raceFailure = new AtomicReference<>();
        List<Boolean> raceResults = java.util.Collections.synchronizedList(new ArrayList<>());
        List<Thread> raceThreads = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Thread thread = new Thread(() -> {
                try {
                    raceStart.await();
                    boolean result = raceStore.payByQris(memberRace.getMemberId(), invoiceRace.getId());
                    raceResults.add(result);
                } catch (Throwable error) {
                    raceFailure.compareAndSet(null, error);
                }
            });
            raceThreads.add(thread);
            thread.start();
        }
        raceStart.countDown();
        for (Thread thread : raceThreads) {
            thread.join();
        }
        if (raceFailure.get() != null) {
            throw new AssertionError("Race create QRIS gagal: " + raceFailure.get(), raceFailure.get());
        }
        assertEquals(2, raceGateway.createCalls.get(), "dua proses sempat memanggil create");
        assertEquals("PAID", queryString(config, "SELECT status FROM invoices WHERE id = ?", invoiceRace.getId()),
                "invoice race PAID");
        assertEquals("PAID", queryString(config, "SELECT status FROM payments WHERE invoice_id = ?",
                invoiceRace.getId()), "payment race PAID (tidak FAILED)");
        Member loadedRace = findMember(store.load(), memberRace.getMemberId());
        assertEquals(Membership.ACTIVE, loadedRace.getMembership().getStatus(), "membership race aktif");

        // 8) ensureAdmin aman untuk pemanggilan bersamaan dan email member.
        String raceEmail = "race.admin." + suffix + "@example.test";
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                    new GymFlowStore(config, new FakeGateway()).ensureAdmin(raceEmail, "password123");
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                }
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (Thread thread : threads) {
            thread.join();
        }
        if (failure.get() != null) {
            throw new AssertionError("ensureAdmin race gagal: " + failure.get(), failure.get());
        }
        GymFlowStore.Snapshot raceSnapshot = store.load();
        long adminCount = raceSnapshot.users().stream()
                .filter(AdminGym.class::isInstance).map(AdminGym.class::cast)
                .filter(user -> raceEmail.equals(user.getEmail())).count();
        assertEquals(1L, adminCount, "hanya satu admin dibuat");
        AdminGym raceAdmin = findAdmin(raceSnapshot, raceEmail);
        assertTrue(raceAdmin.verifyPassword("password123"), "password admin tersimpan benar");
        boolean rejected = false;
        try {
            store.ensureAdmin(member1.getEmail(), "password123");
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        assertTrue(rejected, "email member ditolak untuk admin");

        // 9) Reset password member (termasuk untuk hash legacy).
        String resetEmail = "reset." + suffix + "@example.test";
        Member resetMember = new Member("Reset " + suffix, resetEmail, "password123");
        store.register(resetMember);
        execute(config, "UPDATE users SET password_hash = 'legacy-md5-hash' WHERE id = ?", resetMember.getId());
        User legacyLoaded = store.load().users().stream()
                .filter(user -> resetMember.getId().equals(user.getId())).findFirst().orElseThrow();
        assertTrue(!legacyLoaded.verifyPassword("password123"), "hash legacy tidak bisa login");
        store.resetMemberPassword(admin.getId(), resetMember.getMemberId(), "password456");
        User resetLoaded = store.load().users().stream()
                .filter(user -> resetMember.getId().equals(user.getId())).findFirst().orElseThrow();
        assertTrue(resetLoaded.verifyPassword("password456"), "password member bisa direset admin");
    }

    private static Member newMember(String suffix) {
        return new Member("Member " + suffix, "member." + suffix + "@example.test", "password123");
    }

    private static void insertQrisPayment(Config config, String paymentId, String invoiceId, String reference,
            BigDecimal amount, String status) throws SQLException {
        execute(config, """
                INSERT INTO payments (id, invoice_id, recorded_by_user_id, method, provider,
                    provider_reference, amount, status, paid_at)
                VALUES (?, ?, NULL, 'QRIS', 'MIDTRANS', ?, ?, ?, NULL)
                """, paymentId, invoiceId, reference, amount, status);
    }

    private static AdminGym findAdmin(GymFlowStore.Snapshot snapshot, String email) {
        return snapshot.users().stream().filter(AdminGym.class::isInstance).map(AdminGym.class::cast)
                .filter(admin -> email.equals(admin.getEmail())).findFirst().orElseThrow();
    }

    private static Member findMember(GymFlowStore.Snapshot snapshot, String memberId) {
        return snapshot.users().stream().filter(Member.class::isInstance).map(Member.class::cast)
                .filter(member -> memberId.equals(member.getMemberId())).findFirst().orElseThrow();
    }

    private static Invoice findInvoice(Member member, String invoiceId) {
        return member.getInvoices().stream().filter(invoice -> invoiceId.equals(invoice.getId()))
                .findFirst().orElseThrow();
    }

    private static void execute(Config config, String sql, Object... args) throws SQLException {
        try (Connection connection = config.openConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            statement.executeUpdate();
        }
    }

    private static String queryString(Config config, String sql, Object... args) throws SQLException {
        try (Connection connection = config.openConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return null;
                }
                return result.getString(1);
            }
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FakeGateway implements PaymentGateway {
        boolean created;
        boolean simulation;
        Exception createFailure;
        Exception checkFailure;
        RuntimeException configFailure;
        String createResult;
        Status statusOverride;
        int checkCalls;
        int cancelCalls;

        @Override
        public String createPayment(String orderId, BigDecimal amount) throws IOException {
            if (createFailure instanceof IOException io) {
                throw io;
            }
            if (createFailure instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (createFailure != null) {
                throw new IOException(createFailure);
            }
            created = true;
            if (createResult != null) {
                return createResult;
            }
            if (simulation) {
                return MidtransService.SIMULATION_REFERENCE_PREFIX + orderId;
            }
            return "https://pay.test/" + orderId;
        }

        @Override
        public Status checkStatus(String orderId) throws IOException {
            checkCalls++;
            if (checkFailure instanceof IOException io) {
                throw io;
            }
            if (checkFailure instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (checkFailure != null) {
                throw new IOException(checkFailure);
            }
            if (statusOverride != null) {
                return statusOverride;
            }
            if (created) {
                return new Status("settlement", "accept", Outcome.PAID);
            }
            return new Status("not_found", null, Outcome.NOT_FOUND);
        }

        @Override
        public void cancelPayment(String orderId) {
            cancelCalls++;
        }

        @Override
        public boolean isSimulation() {
            return simulation;
        }

        @Override
        public void validateConfiguration() {
            if (configFailure != null) {
                throw configFailure;
            }
        }
    }

    private static final class RaceGateway implements PaymentGateway {
        final CountDownLatch bothInCreate = new CountDownLatch(2);
        final AtomicInteger createCalls = new AtomicInteger();
        volatile boolean created;

        @Override
        public String createPayment(String orderId, BigDecimal amount) throws IOException, InterruptedException {
            int index = createCalls.getAndIncrement();
            bothInCreate.countDown();
            if (!bothInCreate.await(5, TimeUnit.SECONDS)) {
                throw new IOException("test race tidak sinkron");
            }
            if (index == 0) {
                created = true;
                return "https://pay.test/race-" + orderId;
            }
            throw new GatewayException("400 duplicate order_id", false);
        }

        @Override
        public Status checkStatus(String orderId) {
            if (created) {
                return new Status("settlement", "accept", Outcome.PAID);
            }
            return new Status("not_found", null, Outcome.NOT_FOUND);
        }

        @Override
        public void cancelPayment(String orderId) {
        }

        @Override
        public boolean isSimulation() {
            return false;
        }

        @Override
        public void validateConfiguration() {
        }
    }
}
