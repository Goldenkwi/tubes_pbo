package gymflow.tests;

import java.util.LinkedHashMap;
import java.util.Map;

import gymflow.GymFlowAppTest;
import gymflow.config.LegacyPreflightTest;
import gymflow.membership.MembershipPlanTest;
import gymflow.payment.MidtransServiceTest;
import gymflow.persistence.GymFlowStoreTest;
import gymflow.util.MoneyTest;

public final class TestSuite {
    private TestSuite() {
    }

    public static void main(String[] args) {
        Map<String, ThrowingRunnable> tests = new LinkedHashMap<>();
        tests.put("MoneyTest", () -> MoneyTest.main(new String[0]));
        tests.put("MembershipPlanTest", () -> MembershipPlanTest.main(new String[0]));
        tests.put("MidtransServiceTest", () -> MidtransServiceTest.main(new String[0]));
        tests.put("GymFlowAppTest", () -> GymFlowAppTest.main(new String[0]));
        tests.put("LegacyPreflightTest", () -> LegacyPreflightTest.main(new String[0]));
        tests.put("GymFlowStoreTest", () -> GymFlowStoreTest.main(new String[0]));

        int passed = 0;
        int failed = 0;
        int skipped = 0;
        for (Map.Entry<String, ThrowingRunnable> test : tests.entrySet()) {
            try {
                test.getValue().run();
                boolean wasSkipped = switch (test.getKey()) {
                    case "LegacyPreflightTest" -> LegacyPreflightTest.wasSkipped();
                    case "GymFlowStoreTest" -> GymFlowStoreTest.wasSkipped();
                    default -> false;
                };
                if (wasSkipped) {
                    skipped++;
                } else {
                    passed++;
                }
            } catch (Throwable error) {
                failed++;
                System.err.println("[FAIL] " + test.getKey() + ": " + error);
                error.printStackTrace(System.err);
            }
        }
        System.out.println("Ringkasan test: lulus=" + passed + ", gagal=" + failed + ", dilewati=" + skipped);
        boolean allowSkip = "true".equalsIgnoreCase(
                System.getenv().getOrDefault("ALLOW_SKIP_DB_TESTS", "false").strip());
        String configuredDbUrl = System.getenv("GYMFLOW_DB_URL");
        boolean dbUrlProvided = configuredDbUrl != null && !configuredDbUrl.isBlank();
        if (failed > 0) {
            System.err.println(failed + " test gagal.");
            System.exit(1);
        }
        if (skipped > 0 && (!allowSkip || dbUrlProvided)) {
            System.err.println(skipped + " test database dilewati. Sediakan MySQL yang dapat diakses atau set "
                    + "ALLOW_SKIP_DB_TESTS=true secara eksplisit (tanpa GYMFLOW_DB_URL) untuk mengizinkan skip.");
            System.exit(1);
        }
        System.out.println("Semua test suite lulus"
                + (skipped > 0 ? " (" + skipped + " test database dilewati karena ALLOW_SKIP_DB_TESTS=true)." : "."));
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
