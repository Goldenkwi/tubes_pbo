package gymflow;

import java.sql.SQLException;
import java.util.Locale;

import gymflow.config.Config;
import gymflow.payment.MidtransService;
import gymflow.persistence.GymFlowStore;

public class App {
    public static void main(String[] args) {
        try {
            MidtransService gateway = new MidtransService();
            gateway.validateConfiguration();
            Config config = new Config();
            GymFlowStore store = new GymFlowStore(config, gateway);
            String adminEmail = System.getenv("GYMFLOW_ADMIN_EMAIL");
            String adminPassword = System.getenv("GYMFLOW_ADMIN_PASSWORD");
            if ((adminEmail == null) != (adminPassword == null)) {
                throw new IllegalArgumentException("Isi GYMFLOW_ADMIN_EMAIL dan GYMFLOW_ADMIN_PASSWORD bersamaan.");
            }
            if (gateway.isSimulation()) {
                System.out.println("[MODE SIMULASI] QRIS disimulasikan tanpa menghubungi Midtrans "
                        + "(MIDTRANS_SIMULATION=true).");
            }
            config.createTable();
            if (adminEmail != null) {
                store.ensureAdmin(adminEmail, adminPassword);
            }
            new GymFlowApp(store, gateway).start();
        } catch (SQLException e) {
            if (isConnectionError(e)) {
                System.err.println("GymFlow tidak bisa mengakses MySQL: " + e.getMessage());
            } else {
                System.err.println("Operasi database gagal: " + e.getMessage());
            }
            System.exit(1);
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    private static boolean isConnectionError(SQLException e) {
        String state = e.getSQLState();
        int code = e.getErrorCode();
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        return (state != null && state.startsWith("08"))
                || code == 1045 || code == 1049 || code == 2002 || code == 2003
                || message.contains("communications link failure")
                || message.contains("connection refused")
                || message.contains("access denied")
                || message.contains("unknown database");
    }
}
