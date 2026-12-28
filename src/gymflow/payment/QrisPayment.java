package gymflow.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Data pembayaran QRIS. Status PENDING/PAID/FAILED/EXPIRED disinkronkan oleh
 * GymFlowStore berdasarkan status dari PaymentGateway; objek ini tidak memanggil
 * jaringan dan tidak bergantung pada konfigurasi Midtrans saat dimuat dari DB.
 */
public class QrisPayment extends Payment {
    public static final String PROVIDER_MIDTRANS = "MIDTRANS";

    private final String provider;
    private final String providerReference;

    public QrisPayment(BigDecimal amount) {
        this(java.util.UUID.randomUUID().toString(), amount, PENDING, null, PROVIDER_MIDTRANS, null);
    }

    public QrisPayment(String id, BigDecimal amount, String status, LocalDateTime paidAt,
            String provider, String providerReference) {
        super(id, amount, status, paidAt);
        this.provider = provider == null || provider.isBlank() ? PROVIDER_MIDTRANS : provider;
        this.providerReference = providerReference;
    }

    @Override
    synchronized boolean process() {
        return PAID.equals(status);
    }

    @Override
    public String getMethod() {
        return "QRIS";
    }

    @Override
    public String getProvider() {
        return provider;
    }

    @Override
    public String getProviderReference() {
        return providerReference;
    }
}
