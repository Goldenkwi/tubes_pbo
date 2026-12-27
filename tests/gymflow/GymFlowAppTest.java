package gymflow;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;

import gymflow.config.Config;
import gymflow.payment.PaymentGateway;
import gymflow.payment.PaymentGateway.Status;
import gymflow.persistence.GymFlowStore;
import gymflow.user.AdminGym;
import gymflow.user.User;

public final class GymFlowAppTest {
    private GymFlowAppTest() {
    }

    public static void main(String[] args) throws Exception {
        testRefreshFailureDoesNotCrash();
        testActionErrorPreservedWhenRefreshFails();
        testEofSkipsFinallyRefresh();
        testLoginLegacyIsGeneric();
        testLoginUnknownEmailDummyGeneric();
        System.out.println("[OK] GymFlowAppTest");
    }

    private static void testActionErrorPreservedWhenRefreshFails() throws Exception {
        FakeGateway gateway = new FakeGateway();
        Config dummy = new Config("jdbc:mysql://127.0.0.1:1/tidak_ada", "x", "x");
        GymFlowStore store = new GymFlowStore(dummy, gateway) {
            private int loadCalls;

            @Override
            public Snapshot load() throws SQLException {
                loadCalls++;
                if (loadCalls == 1) {
                    return new Snapshot(List.of(), List.of());
                }
                throw new SQLException("refresh gagal setelah aksi");
            }

            @Override
            public void register(gymflow.user.Member member) throws SQLException {
                throw new SQLException("aksi daftar gagal");
            }
        };
        String output = runWithInput("1\nNama Uji\nuji@example.test\npassword123\n", () -> new GymFlowApp(store, gateway).start());
        assertTrue(output.contains("aksi daftar gagal"), "exception aksi asli tetap dilaporkan: " + output);
        assertTrue(output.contains("Gagal menyegarkan data"), "error refresh juga dilaporkan: " + output);
    }

    private static void testRefreshFailureDoesNotCrash() throws Exception {
        FakeGateway gateway = new FakeGateway();
        Config dummy = new Config("jdbc:mysql://127.0.0.1:1/tidak_ada", "x", "x");
        GymFlowStore store = new GymFlowStore(dummy, gateway) {
            private int loadCalls;

            @Override
            public Snapshot load() throws SQLException {
                loadCalls++;
                if (loadCalls == 1) {
                    return new Snapshot(List.of(), List.of());
                }
                throw new SQLException("refresh gagal simulasi");
            }
        };
        String output = runWithInput("3\n", () -> new GymFlowApp(store, gateway).start());
        assertTrue(output.contains("Gagal menyegarkan data"), "refresh error ditampilkan: " + output);
        assertTrue(output.contains("refresh gagal simulasi"), "pesan SQLException refresh terlihat");
    }

    private static void testEofSkipsFinallyRefresh() throws Exception {
        FakeGateway gateway = new FakeGateway();
        Config dummy = new Config("jdbc:mysql://127.0.0.1:1/tidak_ada", "x", "x");
        int[] loadCalls = new int[1];
        GymFlowStore store = new GymFlowStore(dummy, gateway) {
            @Override
            public Snapshot load() {
                loadCalls[0]++;
                return new Snapshot(List.of(), List.of());
            }
        };
        runWithInput("", () -> new GymFlowApp(store, gateway).start());
        assertEquals(1, loadCalls[0], "EOF (input benar-benar habis) tidak memicu refresh di finally");
    }

    private static void testLoginLegacyIsGeneric() throws Exception {
        FakeGateway gateway = new FakeGateway();
        Config dummy = new Config("jdbc:mysql://127.0.0.1:1/tidak_ada", "x", "x");
        User legacyAdmin = new AdminGym("admin-id", "Admin Legacy", "legacy@example.test", "legacy-md5-hash");
        GymFlowStore store = new GymFlowStore(dummy, gateway) {
            @Override
            public Snapshot load() {
                return new Snapshot(List.of(legacyAdmin), List.of());
            }
        };
        InputStream originalIn = System.in;
        PrintStream originalOut = System.out;
        try {
            System.setIn(new ByteArrayInputStream(new byte[0]));
            System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
            GymFlowApp app = new GymFlowApp(store, gateway);
            if (app.login("legacy@example.test", "salah-password") != null) {
                throw new AssertionError("Akun legacy seharusnya gagal login");
            }
            if (app.login("email-tidak-valid", "apa-saja") != null) {
                throw new AssertionError("Email invalid login harus mengembalikan null");
            }
        } finally {
            System.setIn(originalIn);
            System.setOut(originalOut);
        }
    }

    private static void testLoginUnknownEmailDummyGeneric() throws Exception {
        FakeGateway gateway = new FakeGateway();
        Config dummy = new Config("jdbc:mysql://127.0.0.1:1/tidak_ada", "x", "x");
        User admin = new AdminGym("admin-dummy", "Admin Dummy", "dummy@example.test", "legacy-md5-hash");
        GymFlowStore store = new GymFlowStore(dummy, gateway) {
            @Override
            public Snapshot load() {
                return new Snapshot(List.of(admin), List.of());
            }
        };
        GymFlowApp app = new GymFlowApp(store, gateway);
        assertTrue(app.login("tidak-ada@example.test", "password-salah") == null,
                "email tidak ditemukan tetap null");
        assertTrue(app.login("dummy@example.test", "password-salah") == null,
                "hash legacy tetap null");
        assertTrue(app.login("dummy@example.test", "x") == null,
                "password terlalu pendek tetap null");
    }

    private static String runWithInput(String input, ThrowingRunnable action) throws Exception {
        InputStream originalIn = System.in;
        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            action.run();
        } finally {
            System.setIn(originalIn);
            System.setOut(originalOut);
        }
        return buffer.toString(StandardCharsets.UTF_8);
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

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static final class FakeGateway implements PaymentGateway {
        @Override
        public String createPayment(String orderId, BigDecimal amount) {
            return "https://pay.test/" + orderId;
        }

        @Override
        public Status checkStatus(String orderId) {
            return new Status("settlement", "accept", Outcome.PAID);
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
