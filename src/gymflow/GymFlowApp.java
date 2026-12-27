package gymflow;

import java.io.Console;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Scanner;
import java.util.function.Function;

import gymflow.membership.MembershipPlan;
import gymflow.payment.Invoice;
import gymflow.payment.Payment;
import gymflow.payment.PaymentGateway;
import gymflow.persistence.GymFlowStore;
import gymflow.user.AdminGym;
import gymflow.user.Member;
import gymflow.user.User;
import gymflow.util.Money;

public class GymFlowApp {
    private final ArrayList<User> users = new ArrayList<>();
    private final ArrayList<MembershipPlan> plans = new ArrayList<>();
    private User currentUser;

    private final GymFlowStore store;
    private final PaymentGateway gateway;
    private final Console console = System.console();
    private final Scanner input = console == null ? new Scanner(System.in) : null;
    private boolean warnedInsecureInput;

    public GymFlowApp(GymFlowStore store) {
        this(store, store.getGateway());
    }

    public GymFlowApp(GymFlowStore store, PaymentGateway gateway) {
        this.store = store;
        this.gateway = gateway;
    }

    private boolean isSimulation() {
        return gateway.isSimulation();
    }

    private String qrisModeLabel() {
        return isSimulation() ? "SIMULASI (opt-in, tanpa Midtrans)" : "MIDTRANS";
    }

    public void start() throws SQLException {
        if (console == null && !warnedInsecureInput) {
            warnedInsecureInput = true;
            System.err.println("Peringatan: console terminal tidak tersedia; password yang diketik melalui "
                    + "input standar dapat terlihat. Jalankan dari terminal interaktif agar input password tersamar.");
        }
        refresh();
        try {
            while (true) {
                boolean exit = false;
                Throwable actionFailure = null;
                try {
                    if (currentUser == null) {
                        if (!guestMenu()) {
                            exit = true;
                        }
                    } else if (currentUser instanceof Member member) {
                        memberMenu(member);
                    } else if (currentUser instanceof AdminGym admin) {
                        adminMenu(admin);
                    }
                } catch (IllegalArgumentException | IllegalStateException e) {
                    actionFailure = e;
                    System.out.println(e.getMessage());
                } catch (SQLException e) {
                    actionFailure = e;
                    System.out.println(describeSqlError(e));
                } catch (NoSuchElementException e) {
                    exit = true;
                    throw e;
                } finally {
                    if (!exit) {
                        try {
                            refresh();
                        } catch (SQLException | RuntimeException refreshError) {
                            if (actionFailure != null && actionFailure != refreshError) {
                                actionFailure.addSuppressed(refreshError);
                            }
                            String message = refreshError instanceof SQLException se
                                    ? describeSqlError(se)
                                    : refreshError.getMessage();
                            System.out.println("Gagal menyegarkan data: " + message);
                        }
                    }
                }
                if (exit) {
                    return;
                }
            }
        } catch (NoSuchElementException e) {
            // End of input exits the terminal app without an extra refresh.
        }
    }

    public User login(String email, String password) throws SQLException {
        currentUser = null;
        refresh();
        String normalizedEmail;
        try {
            normalizedEmail = User.normalizeEmail(email);
        } catch (IllegalArgumentException e) {
            User.verifyDummyPassword(password);
            return null;
        }
        User matched = users.stream()
                .filter(user -> normalizedEmail.equalsIgnoreCase(user.getEmail()))
                .findFirst().orElse(null);
        // Pesan kegagalan login sengaja generik; status/format akun tidak dibocorkan.
        // Email tidak ditemukan tetap menjalankan PBKDF2 dummy agar waktu respons tidak membedakan akun.
        if (matched == null) {
            User.verifyDummyPassword(password);
            return null;
        }
        if (matched.verifyPassword(password)) {
            currentUser = matched;
        }
        return currentUser;
    }

    public Member registerMember(String name, String email, String password) throws SQLException {
        Member member = new Member(name, email, password);
        store.register(member);
        users.add(member);
        return member;
    }

    public void showActivePlans() {
        List<MembershipPlan> activePlans = activePlans();
        if (activePlans.isEmpty()) {
            System.out.println("Belum ada paket aktif.");
        }
        activePlans.forEach(plan -> System.out.println(describePlan(plan)));
    }

    private boolean guestMenu() throws SQLException {
        System.out.println("\nGymFlow" + (isSimulation() ? " [MODE QRIS: SIMULASI]" : ""));
        System.out.println("1. Daftar member\n2. Login\n3. Lihat paket aktif\n0. Keluar");
        switch (read("Pilihan: ").strip()) {
            case "1" -> {
                registerMember(read("Nama: "), read("Email: "), readPassword());
                System.out.println("Pendaftaran berhasil. Silakan login.");
            }
            case "2" -> {
                if (login(read("Email: "), readPassword()) == null) {
                    System.out.println("Email atau password salah.");
                }
            }
            case "3" -> showActivePlans();
            case "0" -> {
                return false;
            }
            default -> System.out.println("Pilihan tidak valid.");
        }
        return true;
    }

    private void memberMenu(Member member) throws SQLException {
        member.showDashboard();
        System.out.println("Mode QRIS: " + qrisModeLabel());
        System.out.println("1. Beli atau perpanjang membership\n2. Bayar QRIS\n"
                + "3. Cek pembayaran QRIS tertunda (termasuk invoice kedaluwarsa)\n0. Logout");
        switch (read("Pilihan: ").strip()) {
            case "1" -> {
                MembershipPlan plan = select(activePlans(), "paket aktif", GymFlowApp::describePlan);
                Invoice invoice = store.buyMembership(member.getMemberId(), plan.getId());
                System.out.println("Invoice dibuat: " + invoice.getInvoiceNumber()
                        + " | " + Money.format(invoice.getAmount()));
            }
            case "2" -> {
                Invoice invoice = selectUnpaidInvoice(member);
                boolean paid = store.payByQris(member.getMemberId(), invoice.getId());
                System.out.println(paid
                        ? (isSimulation() ? "Pembayaran QRIS SIMULASI berhasil." : "Pembayaran QRIS berhasil.")
                        : "Invoice belum lunas: pembayaran QRIS gagal, tertunda, atau sudah tidak dapat dibayar.");
            }
            case "3" -> reconcilePendingQris(member);
            case "0" -> currentUser = null;
            default -> System.out.println("Pilihan tidak valid.");
        }
    }

    private void reconcilePendingQris(Member member) throws SQLException {
        Invoice invoice = selectQrisPendingInvoice(member);
        GymFlowStore.QrisCheckResult result = store.reconcileQrisPayment(member.getMemberId(), invoice.getId());
        System.out.println(result.message());
        if (result.outcome() == GymFlowStore.QrisCheckOutcome.PENDING
                || result.outcome() == GymFlowStore.QrisCheckOutcome.NOT_FOUND
                || result.outcome() == GymFlowStore.QrisCheckOutcome.ERROR) {
            String answer = read("Batalkan pembayaran QRIS ini? (y/t): ").strip().toLowerCase(Locale.ROOT);
            if ("y".equals(answer)) {
                GymFlowStore.QrisCheckResult cancel = store.cancelQrisPayment(member.getMemberId(), invoice.getId());
                System.out.println(cancel.message());
            }
        }
    }

    private void adminMenu(AdminGym admin) throws SQLException {
        admin.showDashboard();
        System.out.println("Mode QRIS: " + qrisModeLabel());
        System.out.println("1. Tambah paket\n2. Ubah harga atau status paket\n3. Catat pembayaran tunai\n"
                + "4. Reset password member\n0. Logout");
        switch (read("Pilihan: ").strip()) {
            case "1" -> {
                MembershipPlan plan = new MembershipPlan(read("Nama paket: "), read("Tipe paket: "),
                        readAmount("Harga (Rp bulat): ", "Harga"),
                        readInt("Durasi (bulan): "), true);
                store.addPlan(plan);
                System.out.println("Paket berhasil ditambahkan.");
            }
            case "2" -> {
                MembershipPlan plan = select(plans, "paket", GymFlowApp::describePlan);
                store.updatePlan(plan.getId(), admin.getId(),
                        readAmount("Harga baru (Rp bulat): ", "Harga"), readActive());
                System.out.println("Paket berhasil diubah.");
            }
            case "3" -> {
                List<Member> members = members();
                Member member = select(members, "member", Member::getEmail);
                Invoice invoice = selectUnpaidInvoice(member);
                boolean paid = store.recordCashPayment(admin.getId(), member.getMemberId(), invoice.getId(),
                        readAmount("Nominal tunai: ", "Nominal tunai"));
                System.out.println(paid ? "Pembayaran tunai berhasil dicatat."
                        : "Pembayaran gagal: cek nominal, status invoice, atau pembayaran QRIS yang masih pending.");
            }
            case "4" -> {
                Member member = select(members(), "member", Member::getEmail);
                String newPassword = readPassword("Password baru member: ");
                store.resetMemberPassword(admin.getId(), member.getMemberId(), newPassword);
                System.out.println("Password member berhasil direset. Minta member login dengan password baru.");
            }
            case "0" -> currentUser = null;
            default -> System.out.println("Pilihan tidak valid.");
        }
    }

    private List<Member> members() {
        return users.stream().filter(Member.class::isInstance)
                .map(Member.class::cast).toList();
    }

    private void refresh() throws SQLException {
        GymFlowStore.Snapshot data = store.load();
        users.clear();
        users.addAll(data.users());
        plans.clear();
        plans.addAll(data.plans());
        if (currentUser != null) {
            String currentId = currentUser.getId();
            currentUser = users.stream().filter(user -> currentId.equals(user.getId())).findFirst().orElse(null);
        }
    }

    private List<MembershipPlan> activePlans() {
        return plans.stream().filter(MembershipPlan::isAvailable).toList();
    }

    private Invoice selectUnpaidInvoice(Member member) {
        List<Invoice> pending = member.getInvoices().stream()
                .filter(invoice -> Invoice.UNPAID.equals(invoice.getStatus())).toList();
        return select(pending, "invoice yang bisa dibayar", invoice -> String.format(Locale.ROOT,
                "%s | %s | %s", invoice.getInvoiceNumber(), invoice.getPlanNameSnapshot(),
                Money.format(invoice.getAmount())));
    }

    private Invoice selectQrisPendingInvoice(Member member) {
        List<Invoice> pending = member.getInvoices().stream()
                .filter(invoice -> {
                    Payment payment = invoice.getPayment();
                    return payment != null && "QRIS".equals(payment.getMethod())
                            && (Payment.PENDING.equals(payment.getStatus())
                                    || Payment.EXPIRED.equals(payment.getStatus()))
                            && !Invoice.PAID.equals(invoice.getStatus());
                }).toList();
        return select(pending, "pembayaran QRIS tertunda", invoice -> String.format(Locale.ROOT,
                "%s | %s | %s | invoice %s | QRIS %s", invoice.getInvoiceNumber(),
                invoice.getPlanNameSnapshot(), Money.format(invoice.getAmount()),
                invoice.getStatus(), invoice.getPayment().getStatus()));
    }

    private static String describePlan(MembershipPlan plan) {
        return String.format(Locale.ROOT, "%s (%s) | %d bulan | %s | %s", plan.getName(), plan.getType(),
                plan.getDurationMonths(), Money.format(plan.getPrice()),
                plan.isAvailable() ? "aktif" : "nonaktif");
    }

    private <T> T select(List<T> options, String label, Function<T, String> description) {
        if (options.isEmpty()) {
            throw new IllegalArgumentException("Belum ada " + label + ".");
        }
        for (int index = 0; index < options.size(); index++) {
            System.out.printf("%d. %s%n", index + 1, description.apply(options.get(index)));
        }
        int choice = readInt("Pilih " + label + ": ");
        if (choice < 1 || choice > options.size()) {
            throw new IllegalArgumentException("Pilihan tidak valid.");
        }
        return options.get(choice - 1);
    }

    private boolean readActive() {
        return switch (read("Aktif (y/t): ").strip().toLowerCase(Locale.ROOT)) {
            case "y" -> true;
            case "t" -> false;
            default -> throw new IllegalArgumentException("Masukkan y atau t.");
        };
    }

    private BigDecimal readAmount(String prompt, String label) {
        return Money.parse(read(prompt), label);
    }

    private int readInt(String prompt) {
        String value = read(prompt).strip();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Masukkan bilangan bulat yang valid.");
        }
    }

    private static String describeSqlError(SQLException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        if (e.getErrorCode() == 1062 || message.contains("duplicate entry")) {
            if (message.contains("users.email") || message.contains("'email'")) {
                return "Email sudah digunakan.";
            }
            if (message.contains("membership_plans.name") || message.contains("'name'")) {
                return "Nama paket sudah digunakan.";
            }
            if (message.contains("invoices.invoice_number")) {
                return "Nomor invoice duplikat; silakan coba lagi.";
            }
            return "Data duplikat tidak diizinkan.";
        }
        return "Operasi database gagal: " + e.getMessage();
    }

    private String readPassword() {
        return readPassword("Password: ");
    }

    private String readPassword(String prompt) {
        if (console == null) {
            return read(prompt);
        }
        char[] value = console.readPassword("%s", prompt);
        if (value == null) {
            throw new NoSuchElementException();
        }
        try {
            return new String(value);
        } finally {
            Arrays.fill(value, '\0');
        }
    }

    private String read(String prompt) {
        if (console == null) {
            System.out.print(prompt);
            return input.nextLine();
        }
        String value = console.readLine("%s", prompt);
        if (value == null) {
            throw new NoSuchElementException();
        }
        return value;
    }
}
