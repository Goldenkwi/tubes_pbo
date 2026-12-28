package gymflow.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Uji preflight data legacy memakai database sementara. Dilewati bila MySQL/privilege tidak tersedia.
 */
public final class LegacyPreflightTest {
    private static boolean skipped;

    private LegacyPreflightTest() {
    }

    public static boolean wasSkipped() {
        return skipped;
    }

    public static void main(String[] args) throws Exception {
        skipped = false;
        String baseUrl = System.getenv().getOrDefault("GYMFLOW_DB_URL", "jdbc:mysql://localhost:3306/tubes_pbo");
        String user = System.getenv().getOrDefault("GYMFLOW_DB_USER", "root");
        String password = System.getenv().getOrDefault("GYMFLOW_DB_PASSWORD", "");

        int slash = baseUrl.lastIndexOf('/');
        if (slash < 0) {
            skipped = true;
            System.out.println("[SKIP] LegacyPreflightTest: format GYMFLOW_DB_URL tidak dikenali");
            return;
        }
        String hostPart = baseUrl.substring(0, slash + 1);
        String databaseAndQuery = baseUrl.substring(slash + 1);
        int question = databaseAndQuery.indexOf('?');
        String query = question < 0 ? "" : databaseAndQuery.substring(question);
        String database = "tubes_pbo_legacy_test_" + Long.toString(System.nanoTime(), 36);

        try (Connection server = DriverManager.getConnection(hostPart, user, password);
                Statement statement = server.createStatement()) {
            statement.executeUpdate("CREATE DATABASE `" + database + "` CHARACTER SET utf8mb4");
        } catch (SQLException e) {
            skipped = true;
            System.out.println("[SKIP] LegacyPreflightTest: tidak bisa membuat database uji (" + e.getMessage() + ")");
            return;
        }

        String testUrl = hostPart + database + query;
        try {
            Config config = new Config(testUrl, user, password);
            createLegacySchema(testUrl, user, password);
            seedInvalidLegacyData(testUrl, user, password);

            boolean failed = false;
            try {
                config.createTable();
            } catch (IllegalStateException e) {
                failed = true;
                String message = e.getMessage();
                assertContains(message, "membership_plans", "pesan menyebut tabel paket");
                assertContains(message, "p-bad", "pesan menyebut ID paket invalid");
                assertContains(message, "1000.50", "pesan menyebut nilai harga invalid");
                assertContains(message, "duration_months=0", "pesan menyebut durasi invalid");
                assertContains(message, "memberships", "pesan menyebut tabel membership");
                assertContains(message, "ms-bad", "pesan menyebut ID membership invalid");
                assertContains(message, "invoices", "pesan menyebut tabel invoice");
                assertContains(message, "inv-orphan", "pesan menyebut referensi invoice hilang");
                assertContains(message, "payments", "pesan menyebut tabel payment");
                assertContains(message, "pay-bad", "pesan menyebut ID payment invalid");
                assertContains(message, "email tidak valid", "pesan memeriksa format email");
                assertContains(message, "email duplikat", "pesan memeriksa email duplikat case-insensitive");
                assertContains(message, "berbeda dari amount invoice", "pesan memeriksa kecocokan amount payment/invoice");
                assertContains(message, "tidak valid sebagai order_id", "pesan memeriksa format ID payment");
                assertContains(message, "DELETE FROM", "pesan berisi langkah SQL perbaikan");
                assertContains(message, "backup database", "pesan menyarankan backup");
                assertContains(message, "urutan foreign key", "pesan memberi catatan urutan hapus FK");
                assertContains(message, "Data legacy tidak kompatibel", "pesan jelas bukan error generik");
            }
            if (!failed) {
                throw new AssertionError("Preflight seharusnya gagal untuk seed legacy invalid");
            }

            assertEquals(512L, queryLong(testUrl, user, password, """
                    SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments'
                        AND COLUMN_NAME = 'provider_reference'
                    """), "provider_reference sudah dilebarkan ke VARCHAR(512)");

            try (Connection connection = DriverManager.getConnection(testUrl, user, password);
                    Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM payments");
                statement.executeUpdate("DELETE FROM invoices");
                statement.executeUpdate("DELETE FROM memberships WHERE id = 'ms-bad'");
                statement.executeUpdate("DELETE FROM membership_plans WHERE id = 'p-bad'");
                statement.executeUpdate("DELETE FROM users WHERE id IN ('u-bademail', 'u-dupa', 'u-dupb')");
            }

            // Hash admin/member legacy hanya warning dan tidak menggagalkan startup setelah data invalid dibereskan.
            // Dua startup bersamaan menguji migrasi indeks/CHECK yang idempoten saat race duplicate name.
            CountDownLatch start = new CountDownLatch(1);
            List<Thread> threads = new ArrayList<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            for (int i = 0; i < 2; i++) {
                Thread thread = new Thread(() -> {
                    try {
                        start.await();
                        config.createTable();
                    } catch (Throwable error) {
                        failure.compareAndSet(null, error);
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
                throw new AssertionError("Migrasi bersamaan gagal: " + failure.get(), failure.get());
            }
            config.createTable(); // idempoten setelah migrasi selesai

            long checkCount = queryLong(testUrl, user, password, """
                    SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                    WHERE CONSTRAINT_SCHEMA = DATABASE() AND CONSTRAINT_TYPE = 'CHECK'
                        AND TABLE_NAME IN ('membership_plans', 'memberships', 'invoices', 'payments')
                    """);
            assertEquals(9L, checkCount, "seluruh CHECK constraint terpasang");
            boolean checkEnforced = false;
            try (Connection connection = DriverManager.getConnection(testUrl, user, password);
                    Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                        INSERT INTO membership_plans (id, name, type, price, duration_months, is_active)
                        VALUES ('p-check', 'Check Plan', 'Bulanan', 100.50, 1, 1)
                        """);
            } catch (SQLException expected) {
                checkEnforced = true;
            }
            if (!checkEnforced) {
                throw new AssertionError("CHECK harga paket bulat tidak ditegakkan MySQL");
            }

            long paymentIndex = queryLong(testUrl, user, password, """
                    SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payments'
                        AND INDEX_NAME = 'idx_payments_status_method'
                    """);
            long invoiceIndex = queryLong(testUrl, user, password, """
                    SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'invoices'
                        AND INDEX_NAME = 'idx_invoices_status_due'
                    """);
            long membershipIndex = queryLong(testUrl, user, password, """
                    SELECT COUNT(*) FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'memberships'
                        AND INDEX_NAME = 'idx_memberships_status_end'
                    """);
            if (paymentIndex == 0 || invoiceIndex == 0 || membershipIndex == 0) {
                throw new AssertionError("Indeks migrasi tidak lengkap: payments=" + paymentIndex
                        + ", invoices=" + invoiceIndex + ", memberships=" + membershipIndex);
            }
            System.out.println("[OK] LegacyPreflightTest (preflight gagal jelas + migrasi + warning hash legacy)");
        } finally {
            try (Connection server = DriverManager.getConnection(hostPart, user, password);
                    Statement statement = server.createStatement()) {
                statement.executeUpdate("DROP DATABASE IF EXISTS `" + database + "`");
            } catch (SQLException ignored) {
                // best effort cleanup
            }
        }
    }

    private static void createLegacySchema(String url, String user, String password) throws SQLException {
        try (Connection connection = DriverManager.getConnection(url, user, password);
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE users (
                        id VARCHAR(36) PRIMARY KEY,
                        email VARCHAR(100) COLLATE utf8mb4_bin NOT NULL UNIQUE,
                        name VARCHAR(100) NOT NULL,
                        password_hash VARCHAR(255) NOT NULL,
                        role ENUM('admin', 'user') NOT NULL
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE membership_plans (
                        id VARCHAR(36) PRIMARY KEY,
                        name VARCHAR(100) NOT NULL UNIQUE,
                        type VARCHAR(50) NOT NULL,
                        price DECIMAL(14, 2) NOT NULL,
                        duration_months INT NOT NULL,
                        is_active BOOLEAN NOT NULL
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE members (
                        id VARCHAR(36) PRIMARY KEY,
                        user_id VARCHAR(36) NOT NULL UNIQUE,
                        joined_at DATE NOT NULL
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE memberships (
                        id VARCHAR(36) PRIMARY KEY,
                        member_id VARCHAR(36) NOT NULL UNIQUE,
                        membership_plan_id VARCHAR(36) NOT NULL,
                        start_date DATE NOT NULL,
                        end_date DATE NOT NULL,
                        status VARCHAR(50) NOT NULL
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE invoices (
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
                        paid_at TIMESTAMP(6) NULL
                    ) ENGINE=InnoDB
                    """);
            statement.executeUpdate("""
                    CREATE TABLE payments (
                        id VARCHAR(36) PRIMARY KEY,
                        invoice_id VARCHAR(36) NOT NULL UNIQUE,
                        recorded_by_user_id VARCHAR(36),
                        method VARCHAR(20) NOT NULL,
                        provider VARCHAR(50),
                        provider_reference VARCHAR(100),
                        amount DECIMAL(14, 2) NOT NULL,
                        status VARCHAR(50) NOT NULL,
                        paid_at TIMESTAMP(6) NULL
                    ) ENGINE=InnoDB
                    """);
        }
    }

    private static void seedInvalidLegacyData(String url, String user, String password) throws SQLException {
        try (Connection connection = DriverManager.getConnection(url, user, password);
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO users (id, email, name, password_hash, role) VALUES
                    ('u-admin', 'legacy.admin@example.test', 'Legacy Admin', 'legacy-md5-hash', 'admin'),
                    ('u-member', 'legacy.member@example.test', 'Legacy Member', 'legacy-md5-hash', 'user'),
                    ('u-bademail', 'bukan-email', 'Bad Email', 'legacy-md5-hash', 'user'),
                    ('u-dupa', 'Dup@Example.Test', 'Dup A', 'legacy-md5-hash', 'user'),
                    ('u-dupb', 'dup@example.test', 'Dup B', 'legacy-md5-hash', 'user')
                    """);
            statement.executeUpdate("""
                    INSERT INTO members (id, user_id, joined_at) VALUES
                    ('m1', 'u-member', '2024-01-01')
                    """);
            statement.executeUpdate("""
                    INSERT INTO membership_plans (id, name, type, price, duration_months, is_active) VALUES
                    ('p-ok', 'Valid Plan', 'Bulanan', 150000.00, 1, 1),
                    ('p-bad', 'Bad Plan', 'Bulanan', 1000.50, 0, 1)
                    """);
            statement.executeUpdate("""
                    INSERT INTO memberships (id, member_id, membership_plan_id, start_date, end_date, status)
                    VALUES ('ms-bad', 'm1', 'p-bad', '2024-01-01', '2023-12-01', 'BROKEN')
                    """);
            statement.executeUpdate("""
                    INSERT INTO invoices (id, member_id, membership_plan_id, invoice_number, plan_name_snapshot,
                        amount, duration_months_snapshot, status, issued_at, due_at, paid_at) VALUES
                    ('inv-bad', 'm1', 'p-bad', 'INV-BAD', 'Bad Plan', 0, 0, 'WEIRD',
                        '2024-01-01 00:00:00', '2024-01-02 00:00:00', NULL),
                    ('inv-orphan', 'member-hilang', 'p-ok', 'INV-ORPHAN', 'Valid Plan', 150000, 1, 'UNPAID',
                        '2024-01-01 00:00:00', '2024-01-02 00:00:00', NULL),
                    ('inv-mismatch', 'm1', 'p-ok', 'INV-MISMATCH', 'Valid Plan', 150000, 1, 'UNPAID',
                        '2024-01-01 00:00:00', '2024-01-02 00:00:00', NULL),
                    ('inv-badid', 'm1', 'p-ok', 'INV-BADID', 'Valid Plan', 150000, 1, 'UNPAID',
                        '2024-01-01 00:00:00', '2024-01-02 00:00:00', NULL)
                    """);
            statement.executeUpdate("""
                    INSERT INTO payments (id, invoice_id, recorded_by_user_id, method, provider,
                        provider_reference, amount, status, paid_at) VALUES
                    ('pay-bad', 'inv-bad', NULL, 'BITCOIN', NULL, NULL, 0, 'MAYBE', NULL),
                    ('pay-mismatch', 'inv-mismatch', NULL, 'QRIS', 'MIDTRANS', 'https://pay.test/m', 140000,
                        'PENDING', NULL),
                    ('pay id bad!', 'inv-badid', NULL, 'QRIS', 'MIDTRANS', NULL, 150000, 'EXPIRED', NULL)
                    """);
        }
    }

    private static long queryLong(String url, String user, String password, String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(url, user, password);
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new AssertionError("Query tidak mengembalikan baris: " + sql);
            }
            return result.getLong(1);
        }
    }

    private static void assertContains(String haystack, String needle, String message) {
        if (haystack == null || !haystack.contains(needle)) {
            throw new AssertionError(message + " (tidak menemukan '" + needle + "' pada: " + haystack + ")");
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }
}
