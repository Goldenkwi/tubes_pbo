package gymflow.persistence;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import gymflow.config.Config;
import gymflow.membership.Membership;
import gymflow.membership.MembershipPlan;
import gymflow.payment.CashPayment;
import gymflow.payment.Invoice;
import gymflow.payment.MidtransService;
import gymflow.payment.Payment;
import gymflow.payment.PaymentGateway;
import gymflow.payment.QrisPayment;
import gymflow.user.AdminGym;
import gymflow.user.Member;
import gymflow.user.User;
import gymflow.util.Money;

public class GymFlowStore {
    private static final long QRIS_POLL_INTERVAL_MILLIS = 2_000L;
    private static final long QRIS_POLL_TIMEOUT_MILLIS = 300_000L;
    private static final long QRIS_MAX_RETRY_DELAY_MILLIS = 10_000L;
    private static final int MAX_PROVIDER_REFERENCE_LENGTH = 512;
    private static final int TRANSACTION_MAX_ATTEMPTS = 3;

    public enum QrisCheckOutcome {
        PAID, PENDING, FAILED, NOT_FOUND, NOT_APPLICABLE, ALREADY_PAID, CANCELLED, ERROR
    }

    public record QrisCheckResult(QrisCheckOutcome outcome, String message) {
        public boolean isPaid() {
            return outcome == QrisCheckOutcome.PAID || outcome == QrisCheckOutcome.ALREADY_PAID;
        }
    }

    private final Config config;
    private final PaymentGateway gateway;

    public GymFlowStore(Config config) {
        this(config, new MidtransService());
    }

    public GymFlowStore(Config config, PaymentGateway gateway) {
        this.config = config;
        this.gateway = Objects.requireNonNull(gateway, "Payment gateway wajib ada.");
    }

    public PaymentGateway getGateway() {
        return gateway;
    }

    public Snapshot load() throws SQLException {
        synchronizeStatuses();
        return inTransaction(connection -> load(connection));
    }

    /**
     * Sinkronisasi status kedaluwarsa dalam transaksi pendek tersendiri, tanpa row lock member.
     */
    public void synchronizeStatuses() throws SQLException {
        inTransaction(connection -> {
            // Urutan global: invoices -> payments -> memberships.
            executeUpdate(connection,
                    "UPDATE invoices SET status = 'EXPIRED' WHERE status = 'UNPAID' AND due_at <= ?",
                    LocalDateTime.now());
            executeUpdate(connection, """
                    UPDATE payments p JOIN invoices i ON p.invoice_id = i.id
                    SET p.status = 'EXPIRED'
                    WHERE p.status = 'PENDING' AND p.method = 'QRIS' AND i.status = 'EXPIRED'
                    """);
            executeUpdate(connection,
                    "UPDATE memberships SET status = 'EXPIRED' WHERE status = 'ACTIVE' AND end_date <= ?",
                    LocalDate.now());
            return null;
        });
    }

    public void register(Member member) throws SQLException {
        inTransaction(connection -> {
            insertUser(connection, member, "user");
            execute(connection, "INSERT INTO members (id, user_id, joined_at) VALUES (?, ?, ?)",
                    member.getMemberId(), member.getId(), member.getJoinedAt());
            return null;
        });
    }

    public void ensureAdmin(String email, String password) throws SQLException {
        String normalizedEmail = User.normalizeEmail(email);
        boolean resetRequested = "true".equalsIgnoreCase(
                System.getenv().getOrDefault("GYMFLOW_ADMIN_RESET_PASSWORD", "false").strip());
        for (int attempt = 0; attempt < TRANSACTION_MAX_ATTEMPTS; attempt++) {
            try {
                // Setiap percobaan memakai transaksi/connection baru, bukan melanjutkan transaksi gagal.
                inTransaction(connection -> {
                    String role;
                    String existingId = null;
                    String existingName = null;
                    String existingHash = null;
                    try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT id, name, role, password_hash FROM users WHERE email = ? FOR UPDATE")) {
                        statement.setString(1, normalizedEmail);
                        try (ResultSet row = statement.executeQuery()) {
                            if (row.next()) {
                                role = row.getString("role");
                                existingId = row.getString("id");
                                existingName = row.getString("name");
                                existingHash = row.getString("password_hash");
                            } else {
                                role = null;
                            }
                        }
                    }
                    if (role == null) {
                        insertUser(connection, new AdminGym("Admin Gym", normalizedEmail, password), "admin");
                        return null;
                    }
                    if (!"admin".equals(role)) {
                        throw new IllegalArgumentException("Email admin sudah digunakan oleh akun member.");
                    }
                    AdminGym existing = new AdminGym(existingId, existingName, normalizedEmail, existingHash);
                    if (resetRequested && !existing.verifyPassword(password)) {
                        String freshHash = User.hashNewPassword(password);
                        int updated = executeUpdate(connection,
                                "UPDATE users SET password_hash = ? WHERE id = ? AND role = 'admin'",
                                freshHash, existingId);
                        if (updated != 1) {
                            throw new SQLException("Gagal mereset password admin.");
                        }
                        System.out.println("Password admin " + normalizedEmail
                                + " direset dari lingkungan GYMFLOW_ADMIN_PASSWORD.");
                    } else if (!existing.supportsCurrentPasswordFormat()) {
                        System.out.println("Peringatan: akun admin " + normalizedEmail
                                + " memakai format hash password lama dan tidak dapat login. Jalankan ulang dengan "
                                + "GYMFLOW_ADMIN_RESET_PASSWORD=true untuk mereset password dari GYMFLOW_ADMIN_PASSWORD.");
                    }
                    return null;
                });
                return;
            } catch (SQLException e) {
                if (!isRetryableConflict(e) || attempt == TRANSACTION_MAX_ATTEMPTS - 1) {
                    throw e;
                }
            }
        }
    }

    public void addPlan(MembershipPlan plan) throws SQLException {
        try (Connection connection = config.openConnection()) {
            execute(connection, """
                    INSERT INTO membership_plans (id, name, type, price, duration_months, is_active)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, plan.getId(), plan.getName(), plan.getType(), plan.getPrice(),
                    plan.getDurationMonths(), plan.isAvailable());
        }
    }

    public void updatePlan(String planId, String adminId, BigDecimal price, boolean active) throws SQLException {
        inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM membership_plans WHERE id = ? FOR UPDATE", planId);
            Snapshot data = load(connection);
            MembershipPlan plan = data.plan(planId);
            MembershipPlan updated = data.admin(adminId).managePlan(plan, price, active);
            execute(connection, "UPDATE membership_plans SET price = ?, is_active = ? WHERE id = ?",
                    updated.getPrice(), updated.isAvailable(), updated.getId());
            return null;
        });
    }

    public Invoice buyMembership(String memberId, String planId) throws SQLException {
        return inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM members WHERE id = ? FOR UPDATE", memberId);
            lockRow(connection, "SELECT id FROM membership_plans WHERE id = ? FOR UPDATE", planId);
            Snapshot data = load(connection);
            Invoice invoice = data.member(memberId).buyMembership(data.plan(planId));
            execute(connection, """
                    INSERT INTO invoices (id, member_id, membership_plan_id, invoice_number, plan_name_snapshot,
                        amount, duration_months_snapshot, status, issued_at, due_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, invoice.getId(), memberId, planId, invoice.getInvoiceNumber(), invoice.getPlanNameSnapshot(),
                    invoice.getAmount(), invoice.getDurationMonthsSnapshot(), invoice.getStatus(),
                    invoice.getIssuedAt(), invoice.getDueAt());
            return invoice;
        });
    }

    public boolean recordCashPayment(String adminId, String memberId, String invoiceId, BigDecimal amount)
            throws SQLException {
        return inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM members WHERE id = ? FOR UPDATE", memberId);
            Snapshot data = load(connection);
            Member member = data.member(memberId);
            Invoice invoice = findInvoice(member, invoiceId);
            if (!Invoice.UNPAID.equals(invoice.getStatus())) {
                return false;
            }
            Payment existing = invoice.getPayment();
            if (existing != null && !(Payment.FAILED.equals(existing.getStatus())
                    || Payment.EXPIRED.equals(existing.getStatus()))) {
                // Ada QRIS pending atau pembayaran lain yang masih aktif.
                return false;
            }
            boolean newMembership = member.getMembership() == null;
            Payment payment = data.admin(adminId).recordCashPayment(member, invoice, amount);
            if (payment == null) {
                return false;
            }
            // Urutan global: invoices -> payments -> memberships.
            int updated = executeUpdate(connection,
                    "UPDATE invoices SET status = ?, paid_at = ? WHERE id = ? AND status = 'UNPAID'",
                    invoice.getStatus(), invoice.getPaidAt(), invoiceId);
            if (updated != 1) {
                throw new SQLException("Invoice berubah saat pencatatan pembayaran tunai.");
            }
            if (existing == null) {
                insertPayment(connection, invoiceId, payment);
            } else {
                updatePaymentRow(connection, invoiceId, payment);
            }
            saveMembership(connection, memberId, member.getMembership(), newMembership);
            return true;
        });
    }

    /**
     * Alur QRIS dua fase:
     * 1) transaksi pendek menyimpan/melanjutkan baris payments PENDING (order_id = payment id);
     * 2) panggilan Midtrans dan polling dilakukan di luar transaksi;
     * 3) finalisasi status PAID/FAILED/EXPIRED dilakukan di transaksi pendek dengan lock ulang.
     */
    public boolean payByQris(String memberId, String invoiceId) throws SQLException {
        try {
            gateway.validateConfiguration();
        } catch (RuntimeException e) {
            System.out.println("Konfigurasi pembayaran QRIS bermasalah: " + e.getMessage()
                    + " Status pembayaran tidak diubah/tetap PENDING.");
            return false;
        }
        PendingQris pending = beginQrisPayment(memberId, invoiceId);
        if (pending == null) {
            return false;
        }
        if (gateway.isSimulation() && pending.resumed()
                && !isSimulationReference(pending.reference())) {
            System.out.println("Mode simulasi tidak boleh memproses transaksi QRIS nyata/tanpa referensi SIM-. "
                    + "Status pembayaran tetap PENDING; jangan mencampur database simulasi dan nyata.");
            return false;
        }

        boolean hasUrl = pending.reference() != null && !pending.reference().isBlank();
        if (!hasUrl) {
            boolean skipCreate = false;
            if (!gateway.isSimulation()) {
                try {
                    PaymentGateway.Status probe = gateway.checkStatus(pending.paymentId());
                    if (probe.outcome() == PaymentGateway.Outcome.PAID) {
                        return finalizeQrisPaid(memberId, invoiceId, pending);
                    }
                    if (probe.outcome() == PaymentGateway.Outcome.FAILED) {
                        markQrisFailed(pending.paymentId(), probe.transactionStatus());
                        System.out.println("Pembayaran QRIS gagal: " + probe.transactionStatus());
                        return false;
                    }
                    if (probe.outcome() == PaymentGateway.Outcome.PENDING) {
                        // Order sebelumnya sudah ada (mis. crash sebelum URL sempat disimpan).
                        skipCreate = true;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    System.out.println("Pengecekan status QRIS terputus; pembayaran tetap PENDING.");
                    return false;
                } catch (IOException | RuntimeException e) {
                    System.out.println("Gagal mengecek status Midtrans: " + e.getMessage()
                            + " Pembayaran tetap PENDING; status tidak diubah.");
                    return false;
                }
            }
            if (!skipCreate) {
                String reference;
                try {
                    reference = gateway.createPayment(pending.paymentId(), pending.amount());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    System.out.println("Pembuatan transaksi QRIS terputus; pembayaran tetap PENDING.");
                    return false;
                } catch (IOException | RuntimeException e) {
                    return recoverAfterAmbiguousCreate(memberId, invoiceId, pending, e);
                }
                if (reference == null || reference.isBlank()) {
                    return recoverAfterAmbiguousCreate(memberId, invoiceId, pending,
                            new IOException("Midtrans tidak mengembalikan URL pembayaran."));
                }
                try {
                    if (!saveProviderReference(pending.paymentId(), reference)) {
                        System.out.println("Peringatan: referensi gagal disimpan karena URL melebihi "
                                + MAX_PROVIDER_REFERENCE_LENGTH + " karakter. URL tetap ditampilkan; pembayaran "
                                + "dapat direkonsiliasi atau dibatalkan lewat menu QRIS tertunda.");
                    }
                } catch (SQLException saveError) {
                    // URL tetap ditampilkan ke pengguna walau referensi gagal disimpan.
                    System.out.println("Peringatan: URL pembayaran berhasil dibuat tetapi referensi gagal disimpan ("
                            + saveError.getMessage() + "). URL tetap ditampilkan; pembayaran dapat "
                            + "direkonsiliasi atau dibatalkan lewat menu QRIS tertunda.");
                }
                pending = new PendingQris(pending.paymentId(), reference, pending.amount(), false);
                hasUrl = true;
            }
        }

        if (gateway.isSimulation()) {
            System.out.println("[MODE SIMULASI] Transaksi QRIS tidak dikirim ke Midtrans.");
        } else if (hasUrl) {
            System.out.println("Buka URL berikut untuk membayar QRIS:");
            System.out.println(pending.reference());
            System.out.println("Menunggu pembayaran...");
        } else {
            System.out.println("Transaksi QRIS PENDING sebelumnya ditemukan tanpa URL tersimpan; memantau status...");
        }

        long deadline = System.currentTimeMillis() + QRIS_POLL_TIMEOUT_MILLIS;
        long retryDelay = QRIS_POLL_INTERVAL_MILLIS;
        String lastReported = null;
        while (true) {
            if (gateway.isSimulation() && !isSimulationReference(pending.reference())) {
                System.out.println("Mode simulasi menolak memproses transaksi QRIS non-simulasi; status tetap PENDING.");
                return false;
            }
            PaymentGateway.Status status;
            try {
                status = gateway.checkStatus(pending.paymentId());
                retryDelay = QRIS_POLL_INTERVAL_MILLIS;
            } catch (PaymentGateway.GatewayException e) {
                if (!e.isRetryable()) {
                    System.out.println("Gagal mengecek status Midtrans: " + e.getMessage()
                            + " Pembayaran tetap PENDING; status tidak diubah.");
                    return false;
                }
                try {
                    if (!waitRetry(retryDelay, deadline)) {
                        System.out.println("Waktu tunggu pembayaran QRIS habis. Pembayaran tersimpan sebagai PENDING.");
                        return false;
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    System.out.println("Polling QRIS terputus; pembayaran tetap PENDING dan dapat dilanjutkan.");
                    return false;
                }
                retryDelay = Math.min(retryDelay * 2, QRIS_MAX_RETRY_DELAY_MILLIS);
                continue;
            } catch (IOException e) {
                if (System.currentTimeMillis() >= deadline) {
                    System.out.println("Gagal menghubungi Midtrans dan waktu tunggu habis. Pembayaran tetap PENDING.");
                    return false;
                }
                System.out.println("Gagal menghubungi Midtrans (" + e.getMessage() + "). Mencoba lagi...");
                try {
                    if (!waitRetry(retryDelay, deadline)) {
                        System.out.println("Waktu tunggu pembayaran QRIS habis. Pembayaran tersimpan sebagai PENDING.");
                        return false;
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    System.out.println("Polling QRIS terputus; pembayaran tetap PENDING dan dapat dilanjutkan.");
                    return false;
                }
                retryDelay = Math.min(retryDelay * 2, QRIS_MAX_RETRY_DELAY_MILLIS);
                continue;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.out.println("Polling QRIS terputus; pembayaran tetap PENDING dan dapat dilanjutkan.");
                return false;
            } catch (RuntimeException e) {
                System.out.println("Gagal mengecek status Midtrans: " + e.getMessage()
                        + " Pembayaran tetap PENDING; status tidak diubah.");
                return false;
            }

            switch (status.outcome()) {
                case PAID -> {
                    return finalizeQrisPaid(memberId, invoiceId, pending);
                }
                case FAILED -> {
                    markQrisFailed(pending.paymentId(), status.transactionStatus());
                    System.out.println("Pembayaran QRIS gagal: " + status.transactionStatus());
                    return false;
                }
                case NOT_FOUND, PENDING -> {
                    String label = status.outcome() == PaymentGateway.Outcome.NOT_FOUND
                            ? "not_found (menunggu transaksi tersedia)"
                            : status.transactionStatus();
                    if (!label.equals(lastReported)) {
                        System.out.println("Status pembayaran: " + label + ". Menunggu...");
                        lastReported = label;
                    }
                    if (System.currentTimeMillis() >= deadline) {
                        System.out.println("Waktu tunggu pembayaran QRIS habis. "
                                + "Pembayaran tersimpan sebagai PENDING dan dapat dilanjutkan.");
                        return false;
                    }
                    try {
                        if (!waitRetry(QRIS_POLL_INTERVAL_MILLIS, deadline)) {
                            System.out.println("Waktu tunggu pembayaran QRIS habis. "
                                    + "Pembayaran tersimpan sebagai PENDING dan dapat dilanjutkan.");
                            return false;
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        System.out.println("Polling QRIS terputus; pembayaran tetap PENDING dan dapat dilanjutkan.");
                        return false;
                    }
                }
            }
        }
    }

    /**
     * Kegagalan create bisa ambigu (mis. duplicate order_id karena proses lain sudah membuat order).
     * Probe status gateway di luar transaksi sebelum memutuskan; hanya status final eksplisit
     * yang boleh menandai FAILED. Error konfigurasi/4xx ambigu mempertahankan PENDING.
     */
    private boolean recoverAfterAmbiguousCreate(String memberId, String invoiceId, PendingQris pending,
            Exception cause) throws SQLException {
        if (gateway.isSimulation()) {
            System.out.println("Gagal membuat transaksi QRIS simulasi: " + cause.getMessage()
                    + " Pembayaran tetap PENDING.");
            return false;
        }
        System.out.println("Pembuatan transaksi QRIS tidak jelas berhasil/gagal (" + cause.getMessage()
                + "); mengecek ulang status gateway...");
        PaymentGateway.Status probe;
        try {
            probe = gateway.checkStatus(pending.paymentId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Pengecekan ulang status terputus; pembayaran tetap PENDING.");
            return false;
        } catch (IOException | RuntimeException e) {
            System.out.println("Pengecekan ulang status gagal: " + e.getMessage()
                    + " Pembayaran tetap PENDING; status tidak diubah.");
            return false;
        }
        if (probe.outcome() == PaymentGateway.Outcome.PAID) {
            return finalizeQrisPaid(memberId, invoiceId, pending);
        }
        if (probe.outcome() == PaymentGateway.Outcome.FAILED) {
            markQrisFailed(pending.paymentId(), probe.transactionStatus());
            System.out.println("Gateway mengonfirmasi pembayaran QRIS gagal: " + probe.transactionStatus());
            return false;
        }
        System.out.println("Status gateway: " + probe.transactionStatus()
                + ". Pembayaran tetap PENDING dan dapat dilanjutkan atau dibatalkan.");
        return false;
    }

    private boolean isSimulationReference(String reference) {
        return reference != null && reference.startsWith(MidtransService.SIMULATION_REFERENCE_PREFIX);
    }

    /**
     * Rekonsiliasi pembayaran QRIS PENDING/EXPIRED (termasuk invoice EXPIRED dan URL hilang).
     * Panggilan gateway dilakukan di luar transaksi DB; finalisasi memakai lock ulang dan idempoten.
     */
    public QrisCheckResult reconcileQrisPayment(String memberId, String invoiceId) throws SQLException {
        QrisContext context = readQrisContext(memberId, invoiceId);
        if (context.paymentId() == null || !"QRIS".equals(context.method())) {
            return new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                    "Invoice ini tidak memiliki pembayaran QRIS.");
        }
        if (Payment.PAID.equals(context.paymentStatus())
                && Invoice.PAID.equals(context.invoiceStatus())) {
            return new QrisCheckResult(QrisCheckOutcome.ALREADY_PAID,
                    "Pembayaran QRIS sudah PAID dan invoice sudah lunas.");
        }
        if (!(Payment.PENDING.equals(context.paymentStatus())
                || Payment.EXPIRED.equals(context.paymentStatus()))) {
            return new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                    "Status pembayaran QRIS " + context.paymentStatus() + " tidak menunggu rekonsiliasi.");
        }

        if (gateway.isSimulation() && !isSimulationReference(context.reference())) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Mode simulasi hanya boleh memfinalisasi transaksi simulasi (referensi SIM-). "
                            + "Transaksi QRIS ini bukan milik mode simulasi; status tidak diubah dan tetap PENDING. "
                            + "Jangan mencampur database simulasi dengan transaksi nyata.");
        }
        PendingQris pending = new PendingQris(context.paymentId(), context.reference(), context.amount(), true);
        PaymentGateway.Status status;
        try {
            gateway.validateConfiguration();
            status = gateway.checkStatus(pending.paymentId());
        } catch (PaymentGateway.GatewayException e) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Gagal mengecek status gateway: " + e.getMessage()
                            + (e.isRetryable() ? " Coba lagi." : " Status pembayaran tetap PENDING; tidak diubah."));
        } catch (IOException e) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Gagal menghubungi gateway: " + e.getMessage()
                            + " Pembayaran tetap PENDING; coba lagi.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Pengecekan status terputus; pembayaran tetap PENDING.");
        } catch (RuntimeException e) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Cek status gagal: " + e.getMessage()
                            + " Pembayaran tetap PENDING; status tidak diubah.");
        }

        return switch (status.outcome()) {
            case PAID -> {
                boolean finalized = finalizeQrisPaid(memberId, invoiceId, pending);
                yield finalized
                        ? new QrisCheckResult(QrisCheckOutcome.PAID,
                                "Pembayaran QRIS berhasil difinalisasi menjadi PAID.")
                        : new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                                "Pembayaran QRIS tidak dapat difinalisasi karena state berubah.");
            }
            case FAILED -> {
                markQrisFailed(pending.paymentId(), status.transactionStatus());
                yield new QrisCheckResult(QrisCheckOutcome.FAILED,
                        "Pembayaran QRIS gagal/kedaluwarsa: " + status.transactionStatus() + ".");
            }
            case NOT_FOUND -> new QrisCheckResult(QrisCheckOutcome.NOT_FOUND,
                    context.reference() == null
                            ? "Transaksi belum ditemukan di gateway dan URL tidak tersimpan; "
                                    + "Anda dapat membatalkannya untuk membuat order baru."
                            : "Transaksi belum ditemukan di gateway; coba lagi atau batalkan.");
            case PENDING -> new QrisCheckResult(QrisCheckOutcome.PENDING,
                    "Status gateway: " + status.transactionStatus()
                            + ". Pembayaran masih PENDING dan dapat dicek ulang atau dibatalkan.");
        };
    }

    /**
     * Membatalkan pembayaran QRIS setelah konfirmasi gateway (di luar transaksi DB),
     * lalu menandai payment FAILED/EXPIRED agar pembayaran tunai dapat dicatat.
     */
    public QrisCheckResult cancelQrisPayment(String memberId, String invoiceId) throws SQLException {
        QrisContext context = readQrisContext(memberId, invoiceId);
        if (context.paymentId() == null || !"QRIS".equals(context.method())) {
            return new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                    "Invoice ini tidak memiliki pembayaran QRIS.");
        }
        if (Payment.PAID.equals(context.paymentStatus())
                || Invoice.PAID.equals(context.invoiceStatus())) {
            return new QrisCheckResult(QrisCheckOutcome.ALREADY_PAID,
                    "Pembayaran QRIS sudah PAID dan tidak dapat dibatalkan.");
        }
        if (Payment.FAILED.equals(context.paymentStatus())) {
            return new QrisCheckResult(QrisCheckOutcome.CANCELLED,
                    "Pembayaran QRIS sudah dibatalkan/gagal.");
        }
        if (!(Payment.PENDING.equals(context.paymentStatus())
                || Payment.EXPIRED.equals(context.paymentStatus()))) {
            return new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                    "Status pembayaran QRIS " + context.paymentStatus() + " tidak dapat dibatalkan.");
        }
        if (gateway.isSimulation() && !isSimulationReference(context.reference())) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Mode simulasi hanya boleh membatalkan transaksi simulasi (referensi SIM-). "
                            + "Status pembayaran tidak diubah; jangan mencampur database simulasi dan nyata.");
        }
        try {
            gateway.validateConfiguration();
            gateway.cancelPayment(context.paymentId());
        } catch (PaymentGateway.GatewayException e) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Gagal membatalkan di gateway: " + e.getMessage()
                            + (e.isRetryable() ? " Coba lagi." : ""));
        } catch (IOException e) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Gagal menghubungi gateway untuk membatalkan: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Pembatalan terputus; pembayaran belum diubah.");
        } catch (RuntimeException e) {
            return new QrisCheckResult(QrisCheckOutcome.ERROR,
                    "Gagal membatalkan di gateway: " + e.getMessage());
        }
        return markQrisCancelled(memberId, invoiceId, context.paymentId());
    }

    public void resetMemberPassword(String adminId, String memberId, String newPassword) throws SQLException {
        inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM members WHERE id = ? FOR UPDATE", memberId);
            Snapshot data = load(connection);
            data.admin(adminId);
            Member member = data.member(memberId);
            lockRow(connection, "SELECT id FROM users WHERE id = ? AND role = 'user' FOR UPDATE", member.getId());
            String freshHash = User.hashNewPassword(newPassword);
            int updated = executeUpdate(connection,
                    "UPDATE users SET password_hash = ? WHERE id = ? AND role = 'user'",
                    freshHash, member.getId());
            if (updated != 1) {
                throw new SQLException("Gagal mereset password member.");
            }
            return null;
        });
    }

    private PendingQris beginQrisPayment(String memberId, String invoiceId) throws SQLException {
        return inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM members WHERE id = ? FOR UPDATE", memberId);
            Snapshot data = load(connection);
            Member member = data.member(memberId);
            Invoice invoice = findInvoice(member, invoiceId);
            if (!Invoice.UNPAID.equals(invoice.getStatus())) {
                return null;
            }
            // Validasi nominal sebelum baris PENDING dibuat/diubah.
            Money.requireWholeRupiah(invoice.getAmount(), "Nominal invoice QRIS");
            Payment existing = invoice.getPayment();
            if (existing != null) {
                if (!"QRIS".equals(existing.getMethod())) {
                    return null;
                }
                if (Payment.PAID.equals(existing.getStatus())) {
                    return null;
                }
                if (Payment.PENDING.equals(existing.getStatus())) {
                    return new PendingQris(existing.getId(), existing.getProviderReference(),
                            existing.getAmount(), true);
                }
                if (gateway.isSimulation() && !isSimulationReference(existing.getProviderReference())) {
                    throw new IllegalStateException("Mode simulasi menolak menimpa transaksi QRIS non-simulasi; "
                            + "status pembayaran tidak diubah. Jangan mencampur database simulasi dan nyata.");
                }
                // FAILED/EXPIRED: pakai ulang baris yang sama dengan order_id baru.
                String newId = UUID.randomUUID().toString();
                int updated = executeUpdate(connection, """
                        UPDATE payments
                        SET id = ?, method = 'QRIS', provider = ?, provider_reference = NULL,
                            recorded_by_user_id = NULL, amount = ?, status = 'PENDING', paid_at = NULL
                        WHERE invoice_id = ?
                        """, newId, QrisPayment.PROVIDER_MIDTRANS, invoice.getAmount(), invoiceId);
                if (updated != 1) {
                    throw new SQLException("Gagal menyiapkan ulang baris pembayaran QRIS.");
                }
                return new PendingQris(newId, null, invoice.getAmount(), false);
            }
            String newId = UUID.randomUUID().toString();
            execute(connection, """
                    INSERT INTO payments (id, invoice_id, recorded_by_user_id, method, provider,
                        provider_reference, amount, status, paid_at)
                    VALUES (?, ?, NULL, 'QRIS', ?, NULL, ?, 'PENDING', NULL)
                    """, newId, invoiceId, QrisPayment.PROVIDER_MIDTRANS, invoice.getAmount());
            return new PendingQris(newId, null, invoice.getAmount(), false);
        });
    }

    private boolean saveProviderReference(String paymentId, String reference) throws SQLException {
        String storable = storableReference(reference);
        if (storable == null) {
            return false;
        }
        inTransaction(connection -> {
            int updated = executeUpdate(connection,
                    "UPDATE payments SET provider_reference = ? WHERE id = ? AND status = 'PENDING'",
                    storable, paymentId);
            if (updated != 1) {
                throw new SQLException("Referensi tidak tersimpan: baris pembayaran PENDING tidak ditemukan.");
            }
            return null;
        });
        return true;
    }

    private static String storableReference(String reference) {
        if (reference == null || reference.isBlank()
                || reference.length() > MAX_PROVIDER_REFERENCE_LENGTH) {
            return null;
        }
        return reference;
    }

    private boolean finalizeQrisPaid(String memberId, String invoiceId, PendingQris pending) throws SQLException {
        return inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM members WHERE id = ? FOR UPDATE", memberId);
            Snapshot data = load(connection);
            Member member = data.member(memberId);
            Invoice invoice = findInvoice(member, invoiceId);
            Payment existing = invoice.getPayment();
            if (existing != null && existing.getId().equals(pending.paymentId())
                    && Payment.PAID.equals(existing.getStatus()) && Invoice.PAID.equals(invoice.getStatus())) {
                return true;
            }
            if (existing == null || !existing.getId().equals(pending.paymentId())
                    || !"QRIS".equals(existing.getMethod())
                    || !(Payment.PENDING.equals(existing.getStatus()) || Payment.EXPIRED.equals(existing.getStatus()))) {
                return false;
            }
            if (invoice.getAmount().compareTo(pending.amount()) != 0) {
                return false;
            }
            boolean newMembership = member.getMembership() == null;
            LocalDateTime paidAt = LocalDateTime.now();
            String reference = storableReference(pending.reference() != null && !pending.reference().isBlank()
                    ? pending.reference() : existing.getProviderReference());
            QrisPayment confirmed = new QrisPayment(pending.paymentId(), pending.amount(), Payment.PAID,
                    paidAt, existing.getProvider(), reference);
            if (!member.settleQrisPayment(invoice, confirmed)) {
                return false;
            }
            // Urutan global: invoices -> payments -> memberships; referensi panjang tidak menggagalkan finalisasi.
            int invoiceUpdated = executeUpdate(connection,
                    "UPDATE invoices SET status = ?, paid_at = ? WHERE id = ? AND status IN ('UNPAID', 'EXPIRED')",
                    Invoice.PAID, paidAt, invoiceId);
            if (invoiceUpdated != 1) {
                throw new SQLException("Gagal memperbarui invoice saat finalisasi QRIS.");
            }
            int paymentUpdated = executeUpdate(connection, """
                    UPDATE payments SET status = ?, paid_at = ?, provider_reference = ?
                    WHERE id = ? AND invoice_id = ? AND status IN ('PENDING', 'EXPIRED')
                    """, Payment.PAID, paidAt, reference, pending.paymentId(), invoiceId);
            if (paymentUpdated != 1) {
                throw new SQLException("Gagal memperbarui pembayaran QRIS saat finalisasi.");
            }
            saveMembership(connection, memberId, member.getMembership(), newMembership);
            return true;
        });
    }

    private QrisCheckResult markQrisCancelled(String memberId, String invoiceId, String paymentId)
            throws SQLException {
        return inTransaction(connection -> {
            lockRow(connection, "SELECT id FROM members WHERE id = ? FOR UPDATE", memberId);
            Snapshot data = load(connection);
            Member member = data.member(memberId);
            Invoice invoice = findInvoice(member, invoiceId);
            Payment existing = invoice.getPayment();
            if (existing == null || !existing.getId().equals(paymentId)
                    || !"QRIS".equals(existing.getMethod())) {
                return new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                        "Data pembayaran QRIS berubah sebelum pembatalan disimpan.");
            }
            if (Payment.PAID.equals(existing.getStatus()) || Invoice.PAID.equals(invoice.getStatus())) {
                return new QrisCheckResult(QrisCheckOutcome.ALREADY_PAID,
                        "Pembayaran QRIS ternyata sudah PAID; pembatalan tidak diterapkan.");
            }
            if (!(Payment.PENDING.equals(existing.getStatus()) || Payment.EXPIRED.equals(existing.getStatus()))) {
                return new QrisCheckResult(QrisCheckOutcome.CANCELLED,
                        "Pembayaran QRIS sudah dibatalkan/gagal.");
            }
            // Status terminal FAILED agar baris tidak dipilih lagi oleh menu QRIS tertunda.
            int updated = executeUpdate(connection, """
                    UPDATE payments SET status = ?
                    WHERE id = ? AND invoice_id = ? AND status IN ('PENDING', 'EXPIRED')
                    """, Payment.FAILED, paymentId, invoiceId);
            if (updated != 1) {
                return new QrisCheckResult(QrisCheckOutcome.NOT_APPLICABLE,
                        "Status pembayaran QRIS berubah sebelum pembatalan disimpan.");
            }
            return new QrisCheckResult(QrisCheckOutcome.CANCELLED,
                    "Pembayaran QRIS dibatalkan (status FAILED); pembayaran tunai dapat dicatat "
                            + "jika invoice masih UNPAID.");
        });
    }

    private void markQrisFailed(String paymentId, String transactionStatus) throws SQLException {
        // Status final eksplisit dari gateway selalu terminal FAILED (termasuk gateway "expire").
        markQrisStatus(paymentId, Payment.FAILED);
    }

    private void markQrisStatus(String paymentId, String newStatus) throws SQLException {
        inTransaction(connection -> {
            String currentStatus = null;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT status FROM payments WHERE id = ? FOR UPDATE")) {
                statement.setString(1, paymentId);
                try (ResultSet row = statement.executeQuery()) {
                    if (row.next()) {
                        currentStatus = row.getString("status");
                    }
                }
            }
            if (Payment.PENDING.equals(currentStatus) || Payment.EXPIRED.equals(currentStatus)) {
                executeUpdate(connection, """
                        UPDATE payments SET status = ?
                        WHERE id = ? AND status IN ('PENDING', 'EXPIRED')
                        """, newStatus, paymentId);
            }
            return null;
        });
    }

    private QrisContext readQrisContext(String memberId, String invoiceId) throws SQLException {
        // Satu query join yang konsisten: tidak ada snapshot payment/invoice yang tercampur antar query.
        try (Connection connection = config.openConnection();
                PreparedStatement statement = connection.prepareStatement("""
                        SELECT i.id, i.status AS invoice_status, i.due_at,
                            p.id AS payment_id, p.method, p.status AS payment_status,
                            p.provider_reference, p.amount AS payment_amount
                        FROM invoices i
                        JOIN members m ON m.id = i.member_id
                        LEFT JOIN payments p ON p.invoice_id = i.id
                        WHERE i.id = ? AND m.id = ?
                        """)) {
            statement.setString(1, invoiceId);
            statement.setString(2, memberId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    throw new IllegalArgumentException("Invoice tidak dimiliki member ini.");
                }
                String invoiceStatus = row.getString("invoice_status");
                LocalDateTime dueAt = row.getObject("due_at", LocalDateTime.class);
                if (Invoice.UNPAID.equals(invoiceStatus) && dueAt != null
                        && !LocalDateTime.now().isBefore(dueAt)) {
                    invoiceStatus = Invoice.EXPIRED;
                }
                String paymentId = row.getString("payment_id");
                if (paymentId == null) {
                    return new QrisContext(null, null, null, null, null, invoiceStatus);
                }
                return new QrisContext(paymentId, row.getString("method"), row.getString("payment_status"),
                        row.getString("provider_reference"), row.getBigDecimal("payment_amount"), invoiceStatus);
            }
        }
    }

    private static boolean waitRetry(long delayMillis, long deadline) throws InterruptedException {
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0) {
            return false;
        }
        Thread.sleep(Math.min(delayMillis, remaining));
        return System.currentTimeMillis() < deadline;
    }

    private static Payment updatePaymentRow(Connection connection, String invoiceId, Payment payment)
            throws SQLException {
        int updated = executeUpdate(connection, """
                UPDATE payments
                SET id = ?, recorded_by_user_id = ?, method = ?, provider = ?, provider_reference = ?,
                    amount = ?, status = ?, paid_at = ?
                WHERE invoice_id = ?
                """, payment.getId(), payment.getRecordedByUserId(), payment.getMethod(), payment.getProvider(),
                payment.getProviderReference(), payment.getAmount(), payment.getStatus(), payment.getPaidAt(),
                invoiceId);
        if (updated != 1) {
            throw new SQLException("Gagal memperbarui baris pembayaran tunai.");
        }
        return payment;
    }

    private static void insertPayment(Connection connection, String invoiceId, Payment payment) throws SQLException {
        execute(connection, """
                INSERT INTO payments (id, invoice_id, recorded_by_user_id, method, provider, provider_reference,
                    amount, status, paid_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, payment.getId(), invoiceId, payment.getRecordedByUserId(), payment.getMethod(),
                payment.getProvider(), payment.getProviderReference(), payment.getAmount(),
                payment.getStatus(), payment.getPaidAt());
    }

    private static void saveMembership(Connection connection, String memberId, Membership membership, boolean isNew)
            throws SQLException {
        if (isNew) {
            execute(connection, """
                    INSERT INTO memberships (membership_plan_id, start_date, end_date, status, id, member_id)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, membership.getPlan().getId(), membership.getStartDate(), membership.getEndDate(),
                    membership.getStatus(), membership.getId(), memberId);
        } else {
            int updated = executeUpdate(connection, """
                    UPDATE memberships SET membership_plan_id = ?, start_date = ?, end_date = ?, status = ?
                    WHERE id = ?
                    """, membership.getPlan().getId(), membership.getStartDate(), membership.getEndDate(),
                    membership.getStatus(), membership.getId());
            if (updated != 1) {
                throw new SQLException("Gagal memperbarui membership.");
            }
        }
    }

    private static Invoice findInvoice(Member member, String invoiceId) {
        return member.getInvoices().stream()
                .filter(item -> item.getId().equals(invoiceId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invoice tidak dimiliki member ini."));
    }

    private Snapshot load(Connection connection) throws SQLException {
        Map<String, MembershipPlan> plans = new LinkedHashMap<>();
        query(connection, "SELECT * FROM membership_plans ORDER BY name", row -> {
            MembershipPlan plan = new MembershipPlan(row.getString("id"), row.getString("name"), row.getString("type"),
                    row.getBigDecimal("price"), row.getInt("duration_months"), row.getBoolean("is_active"));
            plans.put(plan.getId(), plan);
        });

        Map<String, AdminGym> admins = new LinkedHashMap<>();
        query(connection, "SELECT id, name, email, password_hash FROM users WHERE role = 'admin' ORDER BY email", row -> {
            AdminGym admin = new AdminGym(row.getString("id"), row.getString("name"),
                    row.getString("email"), row.getString("password_hash"));
            admins.put(admin.getId(), admin);
        });

        Map<String, Membership> memberships = new HashMap<>();
        query(connection, "SELECT * FROM memberships", row -> {
            Membership membership = new Membership(row.getString("id"), row.getObject("start_date", LocalDate.class),
                    row.getObject("end_date", LocalDate.class), row.getString("status"),
                    plans.get(row.getString("membership_plan_id")));
            memberships.put(row.getString("member_id"), membership);
        });

        Map<String, Payment> payments = loadPayments(connection, admins);
        Map<String, List<Invoice>> invoices = new HashMap<>();
        query(connection, "SELECT * FROM invoices ORDER BY issued_at, invoice_number", row -> {
            String id = row.getString("id");
            Invoice invoice = new Invoice(id, row.getString("invoice_number"), row.getString("plan_name_snapshot"),
                    row.getBigDecimal("amount"), row.getInt("duration_months_snapshot"), row.getString("status"),
                    row.getObject("issued_at", LocalDateTime.class), row.getObject("due_at", LocalDateTime.class),
                    row.getObject("paid_at", LocalDateTime.class), plans.get(row.getString("membership_plan_id")),
                    payments.get(id));
            invoices.computeIfAbsent(row.getString("member_id"), unused -> new ArrayList<>()).add(invoice);
        });

        List<User> users = new ArrayList<>(admins.values());
        query(connection, """
                SELECT u.id, u.name, u.email, u.password_hash, m.id AS member_id, m.joined_at
                FROM members m JOIN users u ON m.user_id = u.id WHERE u.role = 'user' ORDER BY u.email
                """, row -> {
            String memberId = row.getString("member_id");
            users.add(new Member(row.getString("id"), row.getString("name"), row.getString("email"),
                    row.getString("password_hash"), memberId, row.getObject("joined_at", LocalDate.class),
                    memberships.get(memberId), invoices.getOrDefault(memberId, List.of())));
        });
        return new Snapshot(users, new ArrayList<>(plans.values()));
    }

    private static Map<String, Payment> loadPayments(Connection connection, Map<String, AdminGym> admins)
            throws SQLException {
        Map<String, Payment> payments = new HashMap<>();
        query(connection, "SELECT * FROM payments", row -> {
            String id = row.getString("id");
            BigDecimal amount = row.getBigDecimal("amount");
            String status = row.getString("status");
            LocalDateTime paidAt = row.getObject("paid_at", LocalDateTime.class);
            String method = row.getString("method");
            Payment payment;
            if ("CASH".equals(method)) {
                AdminGym admin = admins.get(row.getString("recorded_by_user_id"));
                if (admin == null) {
                    throw new SQLException("Pembayaran CASH " + id + " merujuk admin yang tidak ditemukan.");
                }
                CashPayment cash = new CashPayment(id, amount, status, paidAt, admin);
                admin.restoreCashPayment(cash);
                payment = cash;
            } else if ("QRIS".equals(method)) {
                payment = new QrisPayment(id, amount, status, paidAt,
                        row.getString("provider"), row.getString("provider_reference"));
            } else {
                throw new SQLException("Metode pembayaran tidak dikenal: " + method);
            }
            payments.put(row.getString("invoice_id"), payment);
        });
        return payments;
    }

    private static void insertUser(Connection connection, User user, String role) throws SQLException {
        // The original users table required a status value. Keep its columns and records intact.
        boolean legacy;
        try (ResultSet columns = connection.getMetaData().getColumns(connection.getCatalog(), null, "users", "status")) {
            legacy = columns.next();
        }
        String sql = legacy
                ? "INSERT INTO users (id, email, name, password_hash, role, status) VALUES (?, ?, ?, ?, ?, 'active')"
                : "INSERT INTO users (id, email, name, password_hash, role) VALUES (?, ?, ?, ?, ?)";
        execute(connection, sql, user.getId(), user.getEmail(), user.getName(), user.getPasswordHash(), role);
    }

    private static boolean isRetryableConflict(SQLException error) {
        return error.getErrorCode() == 1062 || error.getErrorCode() == 1213 || error.getErrorCode() == 1205;
    }

    private static boolean isDeadlockOrLockWait(SQLException error) {
        return error.getErrorCode() == 1213 || error.getErrorCode() == 1205;
    }

    private static void lockRow(Connection connection, String sql, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalArgumentException("Data yang dipilih tidak ditemukan.");
                }
            }
        }
    }

    private <T> T inTransaction(SqlWork<T> work) throws SQLException {
        SQLException lastError = null;
        for (int attempt = 0; attempt < TRANSACTION_MAX_ATTEMPTS; attempt++) {
            try (Connection connection = config.openConnection()) {
                connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                connection.setAutoCommit(false);
                try {
                    T result = work.run(connection);
                    connection.commit();
                    return result;
                } catch (SQLException | RuntimeException e) {
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackError) {
                        e.addSuppressed(rollbackError);
                    }
                    throw e;
                }
            } catch (SQLException e) {
                if (!isDeadlockOrLockWait(e)) {
                    throw e;
                }
                lastError = e;
                if (attempt == TRANSACTION_MAX_ATTEMPTS - 1) {
                    throw e;
                }
                try {
                    Thread.sleep(50L * (attempt + 1));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
        throw lastError;
    }

    private static int executeUpdate(Connection connection, String sql, Object... args) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < args.length; index++) {
                statement.setObject(index + 1, args[index]);
            }
            return statement.executeUpdate();
        }
    }

    private static void execute(Connection connection, String sql, Object... args) throws SQLException {
        executeUpdate(connection, sql, args);
    }

    private static void query(Connection connection, String sql, RowReader reader) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                reader.read(rows);
            }
        }
    }

    public record Snapshot(List<User> users, List<MembershipPlan> plans) {
        private MembershipPlan plan(String id) {
            return plans.stream().filter(plan -> plan.getId().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Paket tidak ditemukan."));
        }

        private Member member(String id) {
            return users.stream().filter(Member.class::isInstance).map(Member.class::cast)
                    .filter(member -> member.getMemberId().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Member tidak ditemukan."));
        }

        private AdminGym admin(String id) {
            return users.stream().filter(AdminGym.class::isInstance).map(AdminGym.class::cast)
                    .filter(admin -> admin.getId().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Admin tidak ditemukan."));
        }
    }

    private record PendingQris(String paymentId, String reference, BigDecimal amount, boolean resumed) {
    }

    private record QrisContext(String paymentId, String method, String paymentStatus,
            String reference, BigDecimal amount, String invoiceStatus) {
    }

    @FunctionalInterface
    private interface RowReader {
        void read(ResultSet row) throws SQLException;
    }

    @FunctionalInterface
    private interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }
}
