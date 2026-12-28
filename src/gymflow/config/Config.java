package gymflow.config;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import gymflow.user.User;
import gymflow.util.Money;

public class Config {
    private static final int PROVIDER_REFERENCE_LENGTH = 512;
    private static final Set<String> PAYMENT_METHODS = Set.of("CASH", "QRIS");
    private static final Set<String> PAYMENT_STATUSES = Set.of("PENDING", "PAID", "FAILED", "EXPIRED");
    private static final Set<String> INVOICE_STATUSES = Set.of("UNPAID", "PAID", "EXPIRED");
    private static final Set<String> MEMBERSHIP_STATUSES = Set.of("INACTIVE", "ACTIVE", "EXPIRED");
    private static final Set<String> ROLES = Set.of("admin", "user");
    private static final String PASSWORD_HASH_PREFIX = "pbkdf2-sha256-v1$";

    private final String url;
    private final String user;
    private final String password;

    public Config() {
        this(System.getenv().getOrDefault("GYMFLOW_DB_URL", "jdbc:mysql://localhost:3306/tubes_pbo"),
                System.getenv().getOrDefault("GYMFLOW_DB_USER", "root"),
                System.getenv().getOrDefault("GYMFLOW_DB_PASSWORD", ""));
    }

    public Config(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void createTable() throws SQLException {
        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS users (
                        id VARCHAR(36) PRIMARY KEY,
                        email VARCHAR(100) NOT NULL UNIQUE,
                        name VARCHAR(100) NOT NULL,
                        password_hash VARCHAR(255) NOT NULL,
                        role ENUM('admin', 'user') NOT NULL
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS membership_plans (
                        id VARCHAR(36) PRIMARY KEY,
                        name VARCHAR(100) NOT NULL UNIQUE,
                        type VARCHAR(50) NOT NULL,
                        price DECIMAL(14, 2) NOT NULL,
                        duration_months INT NOT NULL,
                        is_active BOOLEAN NOT NULL,
                        CONSTRAINT chk_membership_plans_price
                            CHECK (price > 0 AND price = FLOOR(price)),
                        CONSTRAINT chk_membership_plans_duration
                            CHECK (duration_months > 0 AND duration_months <= 120)
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS members (
                        id VARCHAR(36) PRIMARY KEY,
                        user_id VARCHAR(36) NOT NULL UNIQUE,
                        joined_at DATE NOT NULL,
                        CONSTRAINT fk_members_user FOREIGN KEY (user_id) REFERENCES users(id)
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS memberships (
                        id VARCHAR(36) PRIMARY KEY,
                        member_id VARCHAR(36) NOT NULL UNIQUE,
                        membership_plan_id VARCHAR(36) NOT NULL,
                        start_date DATE NOT NULL,
                        end_date DATE NOT NULL,
                        status VARCHAR(50) NOT NULL,
                        CONSTRAINT chk_memberships_status
                            CHECK (status IN ('INACTIVE', 'ACTIVE', 'EXPIRED')),
                        CONSTRAINT fk_memberships_member FOREIGN KEY (member_id) REFERENCES members(id),
                        CONSTRAINT fk_memberships_plan
                            FOREIGN KEY (membership_plan_id) REFERENCES membership_plans(id)
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS invoices (
                        id VARCHAR(36) PRIMARY KEY,
                        member_id VARCHAR(36) NOT NULL,
                        membership_plan_id VARCHAR(36) NOT NULL,
                        invoice_number VARCHAR(50) NOT NULL UNIQUE,
                        plan_name_snapshot VARCHAR(100) NOT NULL,
                        amount DECIMAL(14, 2) NOT NULL,
                        duration_months_snapshot INT NOT NULL,
                        status VARCHAR(50) NOT NULL,
                        issued_at TIMESTAMP(6) NOT NULL,
                        due_at TIMESTAMP(6) NOT NULL,
                        paid_at TIMESTAMP(6) NULL,
                        CONSTRAINT chk_invoices_amount CHECK (amount > 0),
                        CONSTRAINT chk_invoices_duration
                            CHECK (duration_months_snapshot > 0 AND duration_months_snapshot <= 120),
                        CONSTRAINT chk_invoices_status
                            CHECK (status IN ('UNPAID', 'PAID', 'EXPIRED')),
                        CONSTRAINT fk_invoices_member FOREIGN KEY (member_id) REFERENCES members(id),
                        CONSTRAINT fk_invoices_plan
                            FOREIGN KEY (membership_plan_id) REFERENCES membership_plans(id)
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS payments (
                        id VARCHAR(36) PRIMARY KEY,
                        invoice_id VARCHAR(36) NOT NULL UNIQUE,
                        recorded_by_user_id VARCHAR(36),
                        method VARCHAR(20) NOT NULL,
                        provider VARCHAR(50),
                        provider_reference VARCHAR(512),
                        amount DECIMAL(14, 2) NOT NULL,
                        status VARCHAR(50) NOT NULL,
                        paid_at TIMESTAMP(6) NULL,
                        CONSTRAINT chk_payments_amount CHECK (amount > 0),
                        CONSTRAINT chk_payments_method CHECK (method IN ('CASH', 'QRIS')),
                        CONSTRAINT chk_payments_status
                            CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED')),
                        CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id) REFERENCES invoices(id),
                        CONSTRAINT fk_payments_recorded_by
                            FOREIGN KEY (recorded_by_user_id) REFERENCES users(id)
                    ) ENGINE=InnoDB
                    """);
            migrateSchema(connection);
            validateLegacyData(connection);
            ensureCheckConstraints(connection);
        }
    }

    private void migrateSchema(Connection connection) throws SQLException {
        ensureProviderReferenceWidth(connection);
        ensureIndex(connection, "invoices", "idx_invoices_status_due",
                "CREATE INDEX idx_invoices_status_due ON invoices (status, due_at)");
        ensureIndex(connection, "memberships", "idx_memberships_status_end",
                "CREATE INDEX idx_memberships_status_end ON memberships (status, end_date)");
        ensureIndex(connection, "payments", "idx_payments_status_method",
                "CREATE INDEX idx_payments_status_method ON payments (status, method)");
    }

    private static void ensureCheckConstraints(Connection connection) throws SQLException {
        ensureCheckConstraint(connection, "membership_plans", "chk_membership_plans_price",
                "ALTER TABLE membership_plans ADD CONSTRAINT chk_membership_plans_price "
                        + "CHECK (price > 0 AND price = FLOOR(price))");
        ensureCheckConstraint(connection, "membership_plans", "chk_membership_plans_duration",
                "ALTER TABLE membership_plans ADD CONSTRAINT chk_membership_plans_duration "
                        + "CHECK (duration_months > 0 AND duration_months <= 120)");
        ensureCheckConstraint(connection, "memberships", "chk_memberships_status",
                "ALTER TABLE memberships ADD CONSTRAINT chk_memberships_status "
                        + "CHECK (status IN ('INACTIVE', 'ACTIVE', 'EXPIRED'))");
        ensureCheckConstraint(connection, "invoices", "chk_invoices_amount",
                "ALTER TABLE invoices ADD CONSTRAINT chk_invoices_amount CHECK (amount > 0)");
        ensureCheckConstraint(connection, "invoices", "chk_invoices_duration",
                "ALTER TABLE invoices ADD CONSTRAINT chk_invoices_duration "
                        + "CHECK (duration_months_snapshot > 0 AND duration_months_snapshot <= 120)");
        ensureCheckConstraint(connection, "invoices", "chk_invoices_status",
                "ALTER TABLE invoices ADD CONSTRAINT chk_invoices_status "
                        + "CHECK (status IN ('UNPAID', 'PAID', 'EXPIRED'))");
        ensureCheckConstraint(connection, "payments", "chk_payments_amount",
                "ALTER TABLE payments ADD CONSTRAINT chk_payments_amount CHECK (amount > 0)");
        ensureCheckConstraint(connection, "payments", "chk_payments_method",
                "ALTER TABLE payments ADD CONSTRAINT chk_payments_method CHECK (method IN ('CASH', 'QRIS'))");
        ensureCheckConstraint(connection, "payments", "chk_payments_status",
                "ALTER TABLE payments ADD CONSTRAINT chk_payments_status "
                        + "CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED'))");
    }

    private static void ensureProviderReferenceWidth(Connection connection) throws SQLException {
        String sql = """
                SELECT CHARACTER_MAXIMUM_LENGTH
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments'
                    AND COLUMN_NAME = 'provider_reference'
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                try (Statement alter = connection.createStatement()) {
                    alter.executeUpdate("ALTER TABLE payments ADD COLUMN provider_reference VARCHAR("
                            + PROVIDER_REFERENCE_LENGTH + ") NULL");
                } catch (SQLException e) {
                    throw new IllegalStateException("Migrasi kolom payments.provider_reference gagal; "
                            + "tambahkan kolom tersebut secara manual dengan VARCHAR(512) NULL.", e);
                }
                return;
            }
            long length = result.getLong(1);
            if (!result.wasNull() && length >= PROVIDER_REFERENCE_LENGTH) {
                return;
            }
            try (Statement alter = connection.createStatement()) {
                alter.executeUpdate("ALTER TABLE payments MODIFY COLUMN provider_reference VARCHAR("
                        + PROVIDER_REFERENCE_LENGTH + ") NULL");
            } catch (SQLException e) {
                throw new IllegalStateException("Migrasi kolom payments.provider_reference ke VARCHAR(512) gagal: "
                        + e.getMessage() + ". Jalankan manual: ALTER TABLE payments MODIFY COLUMN "
                        + "provider_reference VARCHAR(512) NULL;", e);
            }
        }
    }

    private static void ensureIndex(Connection connection, String table, String indexName, String ddl)
            throws SQLException {
        if (indexExists(connection, table, indexName)) {
            return;
        }
        try (Statement alter = connection.createStatement()) {
            alter.executeUpdate(ddl);
        } catch (SQLException e) {
            // Proses startup lain bisa saja membuat indeks yang sama lebih dulu.
            if (isDuplicateKeyName(e) && indexExists(connection, table, indexName)) {
                return;
            }
            throw new IllegalStateException("Migrasi indeks " + indexName + " pada " + table + " gagal: "
                    + e.getMessage() + ". Jalankan manual: " + ddl, e);
        }
        if (!indexExists(connection, table, indexName)) {
            throw new IllegalStateException("Migrasi indeks " + indexName + " pada " + table
                    + " tidak terverifikasi. Jalankan manual: " + ddl);
        }
    }

    private static boolean indexExists(Connection connection, String table, String indexName)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT INDEX_NAME
                FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?
                LIMIT 1
                """)) {
            statement.setString(1, table);
            statement.setString(2, indexName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static boolean checkConstraintExists(Connection connection, String table, String constraint)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT CONSTRAINT_NAME
                FROM information_schema.TABLE_CONSTRAINTS
                WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = ? AND CONSTRAINT_NAME = ?
                    AND CONSTRAINT_TYPE = 'CHECK'
                """)) {
            statement.setString(1, table);
            statement.setString(2, constraint);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static void ensureCheckConstraint(Connection connection, String table, String constraint, String ddl)
            throws SQLException {
        if (checkConstraintExists(connection, table, constraint)) {
            return;
        }
        try (Statement alter = connection.createStatement()) {
            alter.executeUpdate(ddl);
        } catch (SQLException e) {
            if (isDuplicateConstraint(e) && checkConstraintExists(connection, table, constraint)) {
                return;
            }
            throw new IllegalStateException("Migrasi CHECK constraint " + constraint + " pada " + table
                    + " gagal: " + e.getMessage() + ". Pastikan data lama sudah valid lalu jalankan manual: " + ddl, e);
        }
        if (!checkConstraintExists(connection, table, constraint)) {
            throw new IllegalStateException("CHECK constraint " + constraint + " pada " + table
                    + " tidak terpasang setelah migrasi. Jalankan manual: " + ddl);
        }
    }

    private static boolean isDuplicateKeyName(SQLException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return e.getErrorCode() == 1061 || message.contains("duplicate key name");
    }

    private static boolean isDuplicateConstraint(SQLException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return isDuplicateKeyName(e) || message.contains("duplicate check constraint")
                || message.contains("duplicate constraint");
    }

    /**
     * Preflight setelah migrasi: data legacy yang melanggar invariant domain dihentikan
     * dengan pesan berisi tabel/ID/nilai dan langkah perbaikan, bukan error generik saat load.
     * Hash password lama hanya diperingatkan karena aman ditangani loader dan punya jalur reset.
     */
    private static void validateLegacyData(Connection connection) throws SQLException {
        List<String> issues = new ArrayList<>();
        List<String> hashWarnings = new ArrayList<>();

        Map<String, String> userRoles = new HashMap<>();
        Set<String> seenEmails = new HashSet<>();
        query(connection, "SELECT id, email, name, password_hash, role FROM users", row -> {
            String id = row.getString("id");
            String email = row.getString("email");
            String name = row.getString("name");
            String hash = row.getString("password_hash");
            String role = row.getString("role");
            if (isBlank(id)) {
                issue(issues, "users", id, "id kosong");
            }
            if (isBlank(email) || email.length() > 100) {
                issue(issues, "users", id, "email kosong atau lebih dari 100 karakter: " + display(email));
            } else {
                try {
                    String normalizedEmail = User.normalizeEmail(email);
                    if (!seenEmails.add(normalizedEmail)) {
                        issue(issues, "users", id,
                                "email duplikat (tidak membedakan huruf besar/kecil): " + display(email));
                    }
                } catch (IllegalArgumentException e) {
                    issue(issues, "users", id,
                            "email tidak valid (" + e.getMessage() + "): " + display(email));
                }
            }
            if (isBlank(name) || name.length() > 100) {
                issue(issues, "users", id, "name kosong atau lebih dari 100 karakter: " + display(name));
            }
            if (role == null || !ROLES.contains(role)) {
                issue(issues, "users", id, "role tidak dikenal: " + display(role));
            }
            if (!isBlank(id)) {
                userRoles.put(id, role == null ? "" : role);
            }
            if (hash == null || !hash.startsWith(PASSWORD_HASH_PREFIX)) {
                String reset = "admin".equals(role)
                        ? "Jalankan ulang dengan GYMFLOW_ADMIN_EMAIL, GYMFLOW_ADMIN_PASSWORD, dan "
                                + "GYMFLOW_ADMIN_RESET_PASSWORD=true."
                        : "Login sebagai admin lalu pakai menu Reset password member, atau perbarui hash-nya.";
                hashWarnings.add("users[id=" + id + ", email=" + display(email) + ", role=" + display(role)
                        + "] memakai format hash password lama/tidak dikenal; login akan ditolak. " + reset);
            }
        });

        Set<String> adminIds = new HashSet<>();
        for (Map.Entry<String, String> entry : userRoles.entrySet()) {
            if ("admin".equals(entry.getValue())) {
                adminIds.add(entry.getKey());
            }
        }

        Set<String> planIds = new HashSet<>();
        query(connection, "SELECT id, name, type, price, duration_months, is_active FROM membership_plans", row -> {
            String id = row.getString("id");
            String name = row.getString("name");
            String type = row.getString("type");
            BigDecimal price = row.getBigDecimal("price");
            int duration = row.getInt("duration_months");
            if (isBlank(id)) {
                issue(issues, "membership_plans", id, "id kosong");
            }
            if (isBlank(name) || name.length() > 100) {
                issue(issues, "membership_plans", id, "name kosong atau lebih dari 100 karakter: " + display(name));
            }
            if (isBlank(type) || type.length() > 50) {
                issue(issues, "membership_plans", id, "type kosong atau lebih dari 50 karakter: " + display(type));
            }
            try {
                Money.requireWholeRupiah(price, "Harga paket");
            } catch (IllegalArgumentException e) {
                issue(issues, "membership_plans", id,
                        "price=" + display(price) + " tidak valid: " + e.getMessage());
            }
            if (duration <= 0 || duration > 120) {
                issue(issues, "membership_plans", id, "duration_months=" + duration + " di luar 1–120");
            }
            if (row.getObject("is_active") == null) {
                issue(issues, "membership_plans", id, "is_active NULL");
            }
            if (!isBlank(id)) {
                planIds.add(id);
            }
        });

        Set<String> memberIds = new HashSet<>();
        Set<String> seenMemberUsers = new HashSet<>();
        query(connection, "SELECT id, user_id, joined_at FROM members", row -> {
            String id = row.getString("id");
            String userId = row.getString("user_id");
            if (isBlank(id)) {
                issue(issues, "members", id, "id kosong");
            }
            if (isBlank(userId) || !userRoles.containsKey(userId)) {
                issue(issues, "members", id, "user_id tidak ditemukan di users: " + display(userId));
            } else {
                if (!"user".equals(userRoles.get(userId))) {
                    issue(issues, "members", id, "user_id=" + userId + " bukan akun ber-role user");
                }
                if (!seenMemberUsers.add(userId)) {
                    issue(issues, "members", id, "user_id duplikat: " + userId);
                }
            }
            if (row.getObject("joined_at", LocalDate.class) == null) {
                issue(issues, "members", id, "joined_at NULL");
            }
            if (!isBlank(id)) {
                memberIds.add(id);
            }
        });

        Set<String> seenMembershipMembers = new HashSet<>();
        query(connection, """
                SELECT id, member_id, membership_plan_id, start_date, end_date, status
                FROM memberships
                """, row -> {
            String id = row.getString("id");
            String memberId = row.getString("member_id");
            String planId = row.getString("membership_plan_id");
            LocalDate startDate = row.getObject("start_date", LocalDate.class);
            LocalDate endDate = row.getObject("end_date", LocalDate.class);
            String status = row.getString("status");
            if (isBlank(id)) {
                issue(issues, "memberships", id, "id kosong");
            }
            if (isBlank(memberId) || !memberIds.contains(memberId)) {
                issue(issues, "memberships", id, "member_id referensi hilang: " + display(memberId));
            } else if (!seenMembershipMembers.add(memberId)) {
                issue(issues, "memberships", id, "member_id duplikat: " + memberId);
            }
            if (isBlank(planId) || !planIds.contains(planId)) {
                issue(issues, "memberships", id, "membership_plan_id referensi hilang: " + display(planId));
            }
            if (status == null || !MEMBERSHIP_STATUSES.contains(status)) {
                issue(issues, "memberships", id, "status tidak dikenal: " + display(status));
            } else if (!"INACTIVE".equals(status)
                    && (startDate == null || endDate == null || isBlank(planId))) {
                issue(issues, "memberships", id,
                        "status " + status + " harus punya start_date, end_date, dan paket");
            }
            if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
                issue(issues, "memberships", id,
                        "end_date=" + endDate + " sebelum start_date=" + startDate);
            }
        });

        Map<String, InvoiceRow> invoices = new HashMap<>();
        Set<String> seenInvoiceNumbers = new HashSet<>();
        query(connection, """
                SELECT id, member_id, membership_plan_id, invoice_number, plan_name_snapshot, amount,
                    duration_months_snapshot, status, issued_at, due_at, paid_at
                FROM invoices
                """, row -> {
            String id = row.getString("id");
            String memberId = row.getString("member_id");
            String planId = row.getString("membership_plan_id");
            String invoiceNumber = row.getString("invoice_number");
            String planName = row.getString("plan_name_snapshot");
            BigDecimal amount = row.getBigDecimal("amount");
            int duration = row.getInt("duration_months_snapshot");
            String status = row.getString("status");
            LocalDateTime issuedAt = row.getObject("issued_at", LocalDateTime.class);
            LocalDateTime dueAt = row.getObject("due_at", LocalDateTime.class);
            LocalDateTime paidAt = row.getObject("paid_at", LocalDateTime.class);
            if (isBlank(id)) {
                issue(issues, "invoices", id, "id kosong");
            }
            if (isBlank(memberId) || !memberIds.contains(memberId)) {
                issue(issues, "invoices", id, "member_id referensi hilang: " + display(memberId));
            }
            if (isBlank(planId) || !planIds.contains(planId)) {
                issue(issues, "invoices", id, "membership_plan_id referensi hilang: " + display(planId));
            }
            if (isBlank(invoiceNumber) || invoiceNumber.length() > 50) {
                issue(issues, "invoices", id,
                        "invoice_number kosong atau lebih dari 50 karakter: " + display(invoiceNumber));
            } else if (!seenInvoiceNumbers.add(invoiceNumber)) {
                issue(issues, "invoices", id, "invoice_number duplikat: " + display(invoiceNumber));
            }
            if (isBlank(planName) || planName.length() > 100) {
                issue(issues, "invoices", id,
                        "plan_name_snapshot kosong atau lebih dari 100 karakter: " + display(planName));
            }
            try {
                Money.requireValidAmount(amount, "Nominal invoice");
            } catch (IllegalArgumentException e) {
                issue(issues, "invoices", id, "amount=" + display(amount) + " tidak valid: " + e.getMessage());
            }
            if (duration <= 0 || duration > 120) {
                issue(issues, "invoices", id, "duration_months_snapshot=" + duration + " di luar 1–120");
            }
            if (status == null || !INVOICE_STATUSES.contains(status)) {
                issue(issues, "invoices", id, "status tidak dikenal: " + display(status));
            }
            if (issuedAt == null || dueAt == null) {
                issue(issues, "invoices", id, "issued_at/due_at NULL");
            } else if (dueAt.isBefore(issuedAt)) {
                issue(issues, "invoices", id, "due_at=" + dueAt + " sebelum issued_at=" + issuedAt);
            }
            if ("PAID".equals(status) && paidAt == null) {
                issue(issues, "invoices", id, "status PAID tetapi paid_at NULL");
            }
            if (!"PAID".equals(status) && paidAt != null) {
                issue(issues, "invoices", id, "status " + display(status) + " tetapi paid_at terisi: " + paidAt);
            }
            InvoiceRow invoice = new InvoiceRow(id, memberId, amount, status);
            if (!isBlank(id)) {
                invoices.put(id, invoice);
            }
        });

        Map<String, PaymentRow> paymentsByInvoice = new HashMap<>();
        query(connection, """
                SELECT id, invoice_id, recorded_by_user_id, method, provider, provider_reference,
                    amount, status, paid_at
                FROM payments
                """, row -> {
            String id = row.getString("id");
            String invoiceId = row.getString("invoice_id");
            String recordedBy = row.getString("recorded_by_user_id");
            String method = row.getString("method");
            String providerReference = row.getString("provider_reference");
            BigDecimal amount = row.getBigDecimal("amount");
            String status = row.getString("status");
            LocalDateTime paidAt = row.getObject("paid_at", LocalDateTime.class);
            if (isBlank(id)) {
                issue(issues, "payments", id, "id kosong");
            } else if (!isValidPaymentId(id)) {
                issue(issues, "payments", id,
                        "id tidak valid sebagai order_id (harus 1–50 karakter huruf/angka/titik/garis bawah/tilde/tanda hubung)");
            }
            if (isBlank(invoiceId) || !invoices.containsKey(invoiceId)) {
                issue(issues, "payments", id, "invoice_id referensi hilang: " + display(invoiceId));
            }
            if (method == null || !PAYMENT_METHODS.contains(method)) {
                issue(issues, "payments", id, "method tidak dikenal: " + display(method));
            }
            if (status == null || !PAYMENT_STATUSES.contains(status)) {
                issue(issues, "payments", id, "status tidak dikenal: " + display(status));
            }
            try {
                Money.requireValidAmount(amount, "Nominal pembayaran");
            } catch (IllegalArgumentException e) {
                issue(issues, "payments", id, "amount=" + display(amount) + " tidak valid: " + e.getMessage());
            }
            if ("PAID".equals(status) && paidAt == null) {
                issue(issues, "payments", id, "status PAID tetapi paid_at NULL");
            }
            if (!"PAID".equals(status) && paidAt != null) {
                issue(issues, "payments", id,
                        "status " + display(status) + " tetapi paid_at terisi: " + paidAt);
            }
            if ("CASH".equals(method)) {
                if (isBlank(recordedBy) || !adminIds.contains(recordedBy)) {
                    issue(issues, "payments", id,
                            "pembayaran CASH tanpa recorded_by_user_id admin yang valid: " + display(recordedBy));
                }
            }
            if ("QRIS".equals(method) && providerReference != null
                    && providerReference.length() > PROVIDER_REFERENCE_LENGTH) {
                issue(issues, "payments", id, "provider_reference lebih dari 512 karakter");
            }
            PaymentRow payment = new PaymentRow(id, invoiceId, method, amount, status);
            if (!isBlank(invoiceId)) {
                if (paymentsByInvoice.containsKey(invoiceId)) {
                    issue(issues, "payments", id, "invoice_id duplikat: " + invoiceId);
                } else {
                    paymentsByInvoice.put(invoiceId, payment);
                }
            }
        });

        for (PaymentRow payment : paymentsByInvoice.values()) {
            InvoiceRow invoice = invoices.get(payment.invoiceId());
            if (invoice == null) {
                continue;
            }
            if (invoice.amount() == null || payment.amount() == null
                    || invoice.amount().compareTo(payment.amount()) != 0) {
                issue(issues, "payments", payment.id(),
                        "amount=" + display(payment.amount()) + " berbeda dari amount invoice="
                                + display(invoice.amount()) + " (invoice " + invoice.id() + ", status "
                                + display(payment.status()) + "); samakan nominal atau hapus dengan urutan FK");
            }
        }

        for (InvoiceRow invoice : invoices.values()) {
            PaymentRow payment = paymentsByInvoice.get(invoice.id());
            if ("PAID".equals(invoice.status())) {
                if (payment == null) {
                    issue(issues, "invoices", invoice.id(), "status PAID tetapi tidak memiliki baris payments");
                } else if (!"PAID".equals(payment.status())) {
                    issue(issues, "invoices", invoice.id(),
                            "status PAID tetapi payment status=" + display(payment.status()));
                }
            } else if (payment != null && "PAID".equals(payment.status())) {
                issue(issues, "invoices", invoice.id(),
                        "status " + display(invoice.status()) + " tetapi payment berstatus PAID");
            }
        }

        for (String warning : hashWarnings) {
            System.err.println("Peringatan data legacy: " + warning);
        }
        if (!issues.isEmpty()) {
            StringBuilder message = new StringBuilder();
            message.append("Data legacy tidak kompatibel dengan aplikasi (")
                    .append(issues.size())
                    .append(" masalah). Aplikasi dihentikan sebelum memuat data.\n");
            for (String item : issues) {
                message.append("- ").append(item).append('\n');
            }
            message.append("Buat backup database terlebih dahulu. Perbaiki nilai atau hapus baris bermasalah sesuai ")
                    .append("contoh SQL di atas dengan urutan foreign key (payments -> invoices -> memberships -> ")
                    .append("members -> membership_plans/users), lalu jalankan ulang aplikasi.");
            throw new IllegalStateException(message.toString());
        }
    }

    private static boolean isValidPaymentId(String id) {
        return id != null && id.matches("[A-Za-z0-9._~-]{1,50}");
    }

    private static void issue(List<String> issues, String table, String id, String detail) {
        String safeId = id == null ? ""
                : id.replace("\\", "\\\\").replace("'", "''");
        issues.add(table + " [id=" + display(id) + "] " + detail
                + " | Perbaikan: UPDATE nilainya atau hapus: DELETE FROM " + table
                + " WHERE id = '" + safeId + "';");
    }

    private static String display(Object value) {
        if (value == null) {
            return "NULL";
        }
        String text = String.valueOf(value).replace('\n', ' ').replace('\r', ' ');
        return text.length() > 120 ? text.substring(0, 117) + "..." : text;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static void query(Connection connection, String sql, RowHandler handler) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                handler.handle(rows);
            }
        }
    }

    private record InvoiceRow(String id, String memberId, BigDecimal amount, String status) {
    }

    private record PaymentRow(String id, String invoiceId, String method, BigDecimal amount, String status) {
    }

    @FunctionalInterface
    private interface RowHandler {
        void handle(ResultSet row) throws SQLException;
    }
}
