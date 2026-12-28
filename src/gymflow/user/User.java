package gymflow.user;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public abstract class User {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final byte[] DUMMY_SALT = new byte[16];
    private static final String HASH_VERSION = "pbkdf2-sha256-v1";
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 128;
    private static final String EMAIL_PATTERN =
            "^[a-z0-9._%+-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$";

    protected final String id;
    protected final String name;
    protected final String email;
    private final String passwordHash;

    protected User(String name, String email, String password) {
        this(UUID.randomUUID().toString(), validateName(name), normalizeEmail(email), hashPassword(password));
    }

    protected User(String id, String name, String email, String passwordHash) {
        if (id == null || id.isBlank() || id.length() > 36) {
            throw new IllegalArgumentException("ID pengguna harus berisi 1–36 karakter.");
        }
        String validName = validateName(name);
        String validEmail = normalizeEmail(email);
        if (passwordHash == null || passwordHash.isBlank() || passwordHash.length() > 255) {
            throw new IllegalArgumentException("Hash password pengguna wajib berisi 1–255 karakter.");
        }
        this.id = id;
        this.name = validName;
        this.email = validEmail;
        this.passwordHash = passwordHash;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    /**
     * Dipakai hanya oleh lapisan persistence saat menyimpan pengguna baru.
     * Verifikasi login tetap memakai {@link #verifyPassword(String)}.
     */
    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean supportsCurrentPasswordFormat() {
        return passwordHash != null && passwordHash.startsWith(HASH_VERSION + "$");
    }

    public boolean verifyPassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() > MAX_PASSWORD_LENGTH) {
            return false;
        }
        String[] parts = passwordHash == null ? new String[0] : passwordHash.split("\\$", -1);
        if (parts.length != 3 || !HASH_VERSION.equals(parts[0])) {
            verifyDummyPassword(rawPassword);
            return false;
        }
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            byte[] salt = decoder.decode(parts[1]);
            byte[] expected = decoder.decode(parts[2]);
            if (salt.length != 16 || expected.length != 32) {
                verifyDummyPassword(rawPassword);
                return false;
            }
            return MessageDigest.isEqual(expected, deriveHash(rawPassword, salt));
        } catch (IllegalArgumentException e) {
            verifyDummyPassword(rawPassword);
            return false;
        }
    }

    /**
     * Menjalankan derivasi PBKDF2 dummy dengan biaya sama seperti akun normal, agar login
     * dengan email tidak ditemukan atau hash legacy tidak lebih cepat dari password salah.
     */
    public static void verifyDummyPassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() > MAX_PASSWORD_LENGTH) {
            return;
        }
        deriveHash(rawPassword, DUMMY_SALT);
    }

    public static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email wajib diisi.");
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > 100 || normalized.indexOf("..") >= 0
                || !normalized.matches(EMAIL_PATTERN)) {
            throw new IllegalArgumentException(
                    "Format email tidak valid (contoh: nama@domain.com, maksimal 100 karakter).");
        }
        String localPart = normalized.substring(0, normalized.indexOf('@'));
        if (localPart.startsWith(".") || localPart.endsWith(".") || localPart.length() > 64) {
            throw new IllegalArgumentException("Format email tidak valid.");
        }
        return normalized;
    }

    private static String validateName(String name) {
        if (name == null || name.isBlank() || name.strip().length() > 100) {
            throw new IllegalArgumentException("Nama harus berisi 1–100 karakter.");
        }
        return name.strip();
    }

    /**
     * Membuat hash password baru untuk jalur reset oleh operator/admin.
     */
    public static String hashNewPassword(String password) {
        return hashPassword(password);
    }

    private static String hashPassword(String password) {
        if (password == null || password.isBlank() || password.length() < MIN_PASSWORD_LENGTH
                || password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password harus " + MIN_PASSWORD_LENGTH + "–"
                    + MAX_PASSWORD_LENGTH + " karakter dan tidak boleh hanya spasi.");
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        Base64.Encoder encoder = Base64.getEncoder();
        return HASH_VERSION + "$" + encoder.encodeToString(salt)
                + "$" + encoder.encodeToString(deriveHash(password, salt));
    }

    private static byte[] deriveHash(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password tidak bisa diproses.", e);
        } finally {
            spec.clearPassword();
        }
    }

    public abstract void showDashboard();
}
