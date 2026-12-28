package gymflow.payment;

public final class MidtransServiceTest {
    private MidtransServiceTest() {
    }

    public static void main(String[] args) {
        assertEquals(PaymentGateway.Outcome.PAID, MidtransService.outcomeOf("settlement", null), "settlement");
        assertEquals(PaymentGateway.Outcome.PAID, MidtransService.outcomeOf("capture", "accept"), "capture accept");
        assertEquals(PaymentGateway.Outcome.PENDING, MidtransService.outcomeOf("capture", "challenge"),
                "capture challenge");
        assertEquals(PaymentGateway.Outcome.FAILED, MidtransService.outcomeOf("capture", "deny"), "capture deny");
        assertEquals(PaymentGateway.Outcome.PENDING, MidtransService.outcomeOf("pending", null), "pending");
        assertEquals(PaymentGateway.Outcome.FAILED, MidtransService.outcomeOf("expire", null), "expire");
        assertEquals(PaymentGateway.Outcome.FAILED, MidtransService.outcomeOf("cancel", null), "cancel");
        assertEquals(PaymentGateway.Outcome.PENDING, MidtransService.outcomeOf("challenge", null), "challenge");

        String nested = """
                {
                  "wrapper": {"transaction_status": "settlement", "status_code": "200"},
                  "arr": [{"status_code": "500"}],
                  "transaction_status": "pending",
                  "status_code": "200",
                  "redirect_url": "https://app.sandbox.midtrans.com/snap/v3/redirection/abc?x=1\\u0026y=2"
                }
                """;
        assertEquals("pending", MidtransService.getJsonValue(nested, "transaction_status"),
                "hanya key top-level");
        assertEquals("200", MidtransService.getJsonValue(nested, "status_code"), "status_code top-level");
        assertEquals("https://app.sandbox.midtrans.com/snap/v3/redirection/abc?x=1&y=2",
                MidtransService.getJsonValue(nested, "redirect_url"), "unescape string");
        assertEquals(null, MidtransService.getJsonValue(nested, "tidak_ada"), "key tidak ada");

        String onlyNested = "{\"data\":{\"redirect_url\":\"https://nested\"},\"status\":\"ok\"}";
        assertEquals(null, MidtransService.getJsonValue(onlyNested, "redirect_url"),
                "key nested tidak boleh ditemukan");
        assertEquals(null, MidtransService.getJsonValue("bukan json", "transaction_status"),
                "json tidak valid");
        assertEquals(null, MidtransService.getJsonValue("{\"a\":null}", "a"), "null json");
        assertEquals("123.45", MidtransService.getJsonValue("{\"a\": 123.45 }", "a"), "angka");
        System.out.println("[OK] MidtransServiceTest");
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }
}
