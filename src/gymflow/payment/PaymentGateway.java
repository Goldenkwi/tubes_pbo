package gymflow.payment;

import java.io.IOException;
import java.math.BigDecimal;

public interface PaymentGateway {
    enum Outcome {
        PAID, PENDING, FAILED, NOT_FOUND
    }

    record Status(String transactionStatus, String fraudStatus, Outcome outcome) {
    }

    class GatewayException extends IOException {
        private static final long serialVersionUID = 1L;
        private final boolean retryable;

        public GatewayException(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        public boolean isRetryable() {
            return retryable;
        }
    }

    String createPayment(String orderId, BigDecimal amount) throws IOException, InterruptedException;

    Status checkStatus(String orderId) throws IOException, InterruptedException;

    /**
     * Membatalkan transaksi di sisi gateway. Idempoten bila order tidak ditemukan.
     */
    void cancelPayment(String orderId) throws IOException, InterruptedException;

    boolean isSimulation();

    void validateConfiguration();
}
