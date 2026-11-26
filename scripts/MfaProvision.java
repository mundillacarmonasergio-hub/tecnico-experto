import com.tecnicoexperto.auth.Totp;
import java.io.BufferedReader;
import java.io.FileReader;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

/** Offline operator tool: stdout contains only psql variables with encrypted secret. */
class MfaProvision {
    private static String base32(byte[] bytes) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder result = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 255);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                result.append(alphabet.charAt((buffer >>> bits) & 31));
            }
        }
        if (bits > 0) result.append(alphabet.charAt((buffer << (5 - bits)) & 31));
        return result.toString();
    }

    public static void main(String[] args) throws Exception {
        UUID user = UUID.fromString(args[0]);
        UUID version = UUID.randomUUID();
        byte[] key = Totp.key(System.getenv("APP_MFA_ENCRYPTION_KEY"));
        byte[] secret = new byte[20];
        new SecureRandom().nextBytes(secret);
        try {
            // Local terminal only. Never send to stdout, logs, GitHub, or chat.
            System.err.println("Introduce esta clave manualmente en tu autenticador TOTP (6 dígitos, 30 s, SHA1):");
            System.err.println(base32(secret));
            System.err.print("Código de confirmación: ");
            String code;
            try (BufferedReader terminal = new BufferedReader(new FileReader("/dev/tty"))) {
                code = terminal.readLine();
            }
            long now = Instant.now().getEpochSecond() / 30;
            Long matched = null;
            for (long step : new long[]{now, now-1, now+1}) {
                if (Totp.matches(secret, step, code)) { matched = step; break; }
            }
            if (matched == null) throw new IllegalArgumentException("Código no válido; no se ha modificado la BD");
            System.out.println("\\set mfa_user " + user);
            System.out.println("\\set mfa_version " + version);
            System.out.println("\\set mfa_cipher " + Totp.encrypt(key, user, version, secret));
            System.out.println("\\set mfa_step " + matched);
        } finally {
            Arrays.fill(secret, (byte)0);
            Arrays.fill(key, (byte)0);
        }
    }
}
