package gymflow.payment;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;

import gymflow.util.Money;

public class MidtransService implements PaymentGateway {
    public static final String SIMULATION_REFERENCE_PREFIX = "SIM-";
    private static final Set<String> FAILED_STATUSES = Set.of("deny", "cancel", "expire", "failure");

    private final String serverKey;
    private final boolean production;
    private final boolean simulation;

    private final String snapUrl;
    private final String apiUrl;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public MidtransService() {
        this.serverKey = blankToNull(System.getenv("SERVER_KEY"));
        this.production = readBooleanFlag("MIDTRANS_IS_PRODUCTION", false);
        this.simulation = readBooleanFlag("MIDTRANS_SIMULATION", false);
        this.snapUrl = production
                ? "https://app.midtrans.com/snap/v1/transactions"
                : "https://app.sandbox.midtrans.com/snap/v1/transactions";
        this.apiUrl = production
                ? "https://api.midtrans.com/v2"
                : "https://api.sandbox.midtrans.com/v2";
    }

    @Override
    public boolean isSimulation() {
        return simulation;
    }

    @Override
    public void validateConfiguration() {
        if (production && simulation) {
            throw new IllegalStateException(
                    "MIDTRANS_SIMULATION tidak boleh aktif ketika MIDTRANS_IS_PRODUCTION=true.");
        }
        if (production && serverKey == null) {
            throw new IllegalStateException(
                    "SERVER_KEY wajib diisi ketika MIDTRANS_IS_PRODUCTION=true.");
        }
        if (!simulation && serverKey == null) {
            throw new IllegalStateException("SERVER_KEY belum dikonfigurasi. Isi SERVER_KEY untuk memakai Midtrans, "
                    + "atau aktifkan MIDTRANS_SIMULATION=true secara eksplisit untuk mode simulasi lokal.");
        }
    }

    private String authorization() {
        validateConfiguration();
        String credentials = serverKey + ":";
        return "Basic " + Base64.getEncoder().encodeToString(
                credentials.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String createPayment(String paymentId, BigDecimal amount)
            throws IOException, InterruptedException {
        validatePaymentId(paymentId);
        BigDecimal nominal = validateAmount(amount);
        validateConfiguration();

        if (simulation) {
            return SIMULATION_REFERENCE_PREFIX + paymentId;
        }

        String body = """
                {
                    "transaction_details": {
                        "order_id": "%s",
                        "gross_amount": %s
                    },
                    "enabled_payments": ["other_qris"]
                }
                """.formatted(paymentId, nominal.toPlainString());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(snapUrl))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Authorization", authorization())
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = client.send(
                request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            boolean retryable = isRetryableHttpCode(response.statusCode());
            throw new GatewayException(
                    "Gagal membuat transaksi Midtrans (" + response.statusCode() + "): " + response.body(),
                    retryable);
        }

        String redirectUrl = getJsonValue(response.body(), "redirect_url");
        if (redirectUrl == null || redirectUrl.isBlank()) {
            throw new GatewayException(
                    "Redirect URL tidak ditemukan pada respons pembuatan transaksi Midtrans: " + response.body(),
                    false);
        }
        return redirectUrl;
    }

    @Override
    public Status checkStatus(String paymentId)
            throws IOException, InterruptedException {
        validatePaymentId(paymentId);
        validateConfiguration();

        if (simulation) {
            return new Status("settlement", "accept", Outcome.PAID);
        }

        String encodedId = URLEncoder.encode(paymentId, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl + "/" + encodedId + "/status"))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Authorization", authorization())
                .GET()
                .build();

        HttpResponse<String> response = client.send(
                request, HttpResponse.BodyHandlers.ofString());

        int code = response.statusCode();
        if (code == 404) {
            return new Status("not_found", null, Outcome.NOT_FOUND);
        }
        if (isRetryableHttpCode(code)) {
            throw new GatewayException(
                    "Gagal mengecek status (" + code + "): " + response.body(), true);
        }
        if (code != 200) {
            throw new GatewayException(
                    "Gagal mengecek status (" + code + "): " + response.body(), false);
        }

        String body = response.body();
        String status = getJsonValue(body, "transaction_status");
        String statusCode = getJsonValue(body, "status_code");
        String fraudStatus = getJsonValue(body, "fraud_status");
        String statusMessage = getJsonValue(body, "status_message");
        if (status != null) {
            Outcome outcome = outcomeOf(status, fraudStatus);
            return new Status(status, fraudStatus, outcome);
        }
        if ("404".equals(statusCode)) {
            return new Status("not_found", null, Outcome.NOT_FOUND);
        }
        if (statusCode != null) {
            boolean retryable = statusCode.startsWith("5") || "408".equals(statusCode)
                    || "429".equals(statusCode);
            throw new GatewayException(
                    "Midtrans mengembalikan status_code=" + statusCode
                            + (statusMessage == null ? "" : " (" + statusMessage + ")")
                            + " tanpa transaction_status: " + body,
                    retryable);
        }
        throw new GatewayException(
                "Respons status Midtrans tidak memuat transaction_status maupun status_code: " + body, false);
    }

    @Override
    public void cancelPayment(String paymentId) throws IOException, InterruptedException {
        validatePaymentId(paymentId);
        validateConfiguration();
        if (simulation) {
            return;
        }
        String encodedId = URLEncoder.encode(paymentId, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl + "/" + encodedId + "/cancel"))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Authorization", authorization())
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        if (code == 404) {
            // Order tidak ada di gateway: tidak ada transaksi yang perlu dibatalkan.
            return;
        }
        String transactionStatus = getJsonValue(response.body(), "transaction_status");
        if (transactionStatus != null
                && FAILED_STATUSES.contains(transactionStatus.toLowerCase(Locale.ROOT))) {
            // Gateway menyatakan transaksi sudah terminal (mis. sudah expire/cancel): idempoten.
            return;
        }
        if (isRetryableHttpCode(code)) {
            throw new GatewayException(
                    "Gagal membatalkan transaksi Midtrans (" + code + "): " + response.body(), true);
        }
        if (code < 200 || code >= 300) {
            throw new GatewayException(
                    "Gagal membatalkan transaksi Midtrans (" + code + "): " + response.body(), false);
        }
        String statusCode = getJsonValue(response.body(), "status_code");
        if (statusCode == null || "200".equals(statusCode) || "201".equals(statusCode)) {
            return;
        }
        if ("404".equals(statusCode)) {
            return;
        }
        boolean retryable = statusCode.startsWith("5") || "408".equals(statusCode) || "429".equals(statusCode);
        throw new GatewayException(
                "Pembatalan transaksi Midtrans ditolak (status_code=" + statusCode + "): " + response.body(),
                retryable);
    }

    private static boolean isRetryableHttpCode(int code) {
        return code >= 500 || code == 408 || code == 429;
    }

    static Outcome outcomeOf(String transactionStatus, String fraudStatus) {
        String status = transactionStatus == null ? "" : transactionStatus.toLowerCase(Locale.ROOT);
        String fraud = fraudStatus == null ? "" : fraudStatus.toLowerCase(Locale.ROOT);
        if ("settlement".equals(status)) {
            return Outcome.PAID;
        }
        if ("capture".equals(status)) {
            if ("accept".equals(fraud)) {
                return Outcome.PAID;
            }
            if ("deny".equals(fraud)) {
                return Outcome.FAILED;
            }
            return Outcome.PENDING;
        }
        if (FAILED_STATUSES.contains(status)) {
            return Outcome.FAILED;
        }
        if ("not_found".equals(status)) {
            return Outcome.NOT_FOUND;
        }
        return Outcome.PENDING;
    }

    private static void validatePaymentId(String paymentId) {
        if (paymentId == null || !paymentId.matches("[a-zA-Z0-9._~-]{1,50}")) {
            throw new IllegalArgumentException("Payment ID tidak valid.");
        }
    }

    private static BigDecimal validateAmount(BigDecimal amount) {
        Money.requireWholeRupiah(amount, "Nominal Midtrans");
        return amount.stripTrailingZeros().setScale(0);
    }

    private static boolean readBooleanFlag(String name, boolean defaultValue) {
        String raw = System.getenv(name);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        String value = raw.strip().toLowerCase(Locale.ROOT);
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        throw new IllegalArgumentException(name + " harus bernilai true atau false.");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /**
     * Membaca field string/scalar hanya dari objek JSON level teratas. Key yang sama di dalam
     * objek/array bersarang tidak ikut terambil.
     */
    static String getJsonValue(String json, String key) {
        if (json == null || key == null) {
            return null;
        }
        int length = json.length();
        int index = skipWhitespace(json, 0);
        if (index >= length || json.charAt(index) != '{') {
            return null;
        }
        index = skipWhitespace(json, index + 1);
        if (index < length && json.charAt(index) == '}') {
            return null;
        }
        while (index < length) {
            if (json.charAt(index) != '"') {
                return null;
            }
            int[] next = new int[1];
            String token = readJsonString(json, index, next);
            if (token == null) {
                return null;
            }
            index = skipWhitespace(json, next[0]);
            if (index >= length || json.charAt(index) != ':') {
                return null;
            }
            int valueStart = skipWhitespace(json, index + 1);
            if (valueStart >= length) {
                return null;
            }
            int valueEnd = skipJsonValue(json, valueStart);
            if (key.equals(token)) {
                return readScalar(json, valueStart, valueEnd);
            }
            index = skipWhitespace(json, valueEnd);
            if (index >= length) {
                return null;
            }
            char separator = json.charAt(index);
            if (separator == ',') {
                index = skipWhitespace(json, index + 1);
                continue;
            }
            return null;
        }
        return null;
    }

    private static String readScalar(String json, int start, int end) {
        char first = json.charAt(start);
        if (first == '"') {
            int[] next = new int[1];
            return readJsonString(json, start, next);
        }
        if (first == '{' || first == '[') {
            return null;
        }
        String raw = json.substring(start, end).strip();
        return "null".equals(raw) ? null : raw;
    }

    private static int skipJsonValue(String json, int start) {
        char first = json.charAt(start);
        if (first == '"') {
            int[] next = new int[1];
            readJsonString(json, start, next);
            return next[0] > 0 ? next[0] : start + 1;
        }
        if (first == '{' || first == '[') {
            int depth = 0;
            int index = start;
            while (index < json.length()) {
                char c = json.charAt(index);
                if (c == '"') {
                    int[] next = new int[1];
                    readJsonString(json, index, next);
                    index = next[0] > 0 ? next[0] : index + 1;
                    continue;
                }
                if (c == '{' || c == '[') {
                    depth++;
                } else if (c == '}' || c == ']') {
                    depth--;
                    if (depth == 0) {
                        return index + 1;
                    }
                }
                index++;
            }
            return index;
        }
        int index = start;
        while (index < json.length() && ",}] \t\r\n".indexOf(json.charAt(index)) < 0) {
            index++;
        }
        return index;
    }

    private static int skipWhitespace(String json, int index) {
        while (index < json.length() && Character.isWhitespace(json.charAt(index))) {
            index++;
        }
        return index;
    }

    private static String readJsonString(String json, int start, int[] next) {
        if (start >= json.length() || json.charAt(start) != '"') {
            return null;
        }
        StringBuilder result = new StringBuilder();
        int index = start + 1;
        while (index < json.length()) {
            char c = json.charAt(index++);
            if (c == '"') {
                next[0] = index;
                return result.toString();
            }
            if (c != '\\') {
                result.append(c);
                continue;
            }
            if (index >= json.length()) {
                return null;
            }
            char escaped = json.charAt(index++);
            switch (escaped) {
                case '"' -> result.append('"');
                case '\\' -> result.append('\\');
                case '/' -> result.append('/');
                case 'b' -> result.append('\b');
                case 'f' -> result.append('\f');
                case 'n' -> result.append('\n');
                case 'r' -> result.append('\r');
                case 't' -> result.append('\t');
                case 'u' -> {
                    if (index + 4 > json.length()) {
                        return null;
                    }
                    String hex = json.substring(index, index + 4);
                    try {
                        result.append((char) Integer.parseInt(hex, 16));
                    } catch (NumberFormatException e) {
                        return null;
                    }
                    index += 4;
                }
                default -> result.append(escaped);
            }
        }
        return null;
    }
}
