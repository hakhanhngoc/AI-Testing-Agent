// Standalone smoke for backend/.../usage/LlmAuditEncryption.java (A2).
// Mirrors the production crypto logic verbatim — strips only the Spring
// (@Component, NovaProperties) + Lombok (@Slf4j, @RequiredArgsConstructor)
// surface so we can compile + run with stock javac.
//
//   javac SmokeAuditEncryption.java
//   java SmokeAuditEncryption
//
// Prints OK lines per assertion or stack-traces on failure.

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

public class SmokeAuditEncryption {

    static final String VERSION_PREFIX = "v1:";
    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int AES_KEY_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private SecretKey key;
    private boolean enabled;

    SmokeAuditEncryption(String configuredKey) {
        if (configuredKey == null || configuredKey.isBlank()) {
            this.enabled = false;
            return;
        }
        byte[] decoded = Base64.getDecoder().decode(configuredKey);
        if (decoded.length != AES_KEY_BYTES) {
            throw new IllegalStateException("expected 32 bytes, got " + decoded.length);
        }
        this.key = new SecretKeySpec(decoded, ALGORITHM);
        this.enabled = true;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) return null;
        if (!enabled) return plaintext;
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance(TRANSFORMATION);
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ct = c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] joined = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, joined, 0, iv.length);
            System.arraycopy(ct, 0, joined, iv.length, ct.length);
            return VERSION_PREFIX + Base64.getEncoder().encodeToString(joined);
        } catch (Exception e) {
            throw new IllegalStateException("encrypt failed", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) return null;
        if (!stored.startsWith(VERSION_PREFIX)) return stored;
        if (!enabled) return stored;
        try {
            byte[] joined = Base64.getDecoder().decode(stored.substring(VERSION_PREFIX.length()));
            if (joined.length <= IV_BYTES) throw new IllegalArgumentException("ciphertext too short");
            byte[] iv = new byte[IV_BYTES];
            byte[] ct = new byte[joined.length - IV_BYTES];
            System.arraycopy(joined, 0, iv, 0, IV_BYTES);
            System.arraycopy(joined, IV_BYTES, ct, 0, ct.length);
            Cipher c = Cipher.getInstance(TRANSFORMATION);
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return stored;
        }
    }

    static int passed = 0;
    static int failed = 0;

    static void check(String label, boolean cond) {
        if (cond) {
            System.out.println("OK   " + label);
            passed++;
        } else {
            System.out.println("FAIL " + label);
            failed++;
        }
    }

    public static void main(String[] args) {
        // Generate a real key like prod would: openssl rand -base64 32
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        String b64Key = Base64.getEncoder().encodeToString(raw);

        SmokeAuditEncryption enc = new SmokeAuditEncryption(b64Key);

        // 1. Roundtrip — plain text
        String plain = "user prompt: please refactor `getCwd` into `getCurrentWorkingDirectory`";
        String ct = enc.encrypt(plain);
        check("roundtrip plain text equal", plain.equals(enc.decrypt(ct)));
        check("ciphertext starts with v1:", ct.startsWith("v1:"));
        check("ciphertext != plaintext", !ct.equals(plain));

        // 2. Roundtrip — multibyte UTF-8 (Korean / Vietnamese)
        String multi = "테스트 — sửa lỗi đăng nhập với 한국어 입력";
        check("roundtrip multibyte UTF-8", multi.equals(enc.decrypt(enc.encrypt(multi))));

        // 3. Roundtrip — empty
        check("roundtrip empty string", "".equals(enc.decrypt(enc.encrypt(""))));

        // 4. null handling
        check("encrypt null returns null", enc.encrypt(null) == null);
        check("decrypt null returns null", enc.decrypt(null) == null);

        // 5. IV randomness — two encrypts of same plaintext differ
        String a = enc.encrypt("same input");
        String b = enc.encrypt("same input");
        check("two encrypts of same input differ (random IV)", !a.equals(b));

        // 6. Legacy plaintext pass-through (no v1: prefix)
        check("decrypt of unprefixed value passes through", "legacy plaintext".equals(enc.decrypt("legacy plaintext")));

        // 7. Tamper detection — flip one byte in the body, decrypt should
        //    return raw stored value (degrade open) instead of throwing.
        String good = enc.encrypt("tamper-me");
        String body = good.substring(3);
        // Decode → flip last byte (tag area) → re-encode
        byte[] tamperBytes = Base64.getDecoder().decode(body);
        tamperBytes[tamperBytes.length - 1] ^= 0x01;
        String tampered = "v1:" + Base64.getEncoder().encodeToString(tamperBytes);
        String result = enc.decrypt(tampered);
        check("tamper returns raw (degrade open)", result.equals(tampered));

        // 8. Disabled mode — empty key → pass-through
        SmokeAuditEncryption disabled = new SmokeAuditEncryption("");
        check("disabled encrypt is identity", "x".equals(disabled.encrypt("x")));
        check("disabled decrypt is identity", "x".equals(disabled.decrypt("x")));
        check("disabled decrypt of v1:foo returns raw", "v1:foo".equals(disabled.decrypt("v1:foo")));

        // 9. Wrong-key decrypt — encrypt with key A, decrypt with key B → degrade open
        SmokeAuditEncryption keyB;
        {
            byte[] r2 = new byte[32];
            new SecureRandom().nextBytes(r2);
            keyB = new SmokeAuditEncryption(Base64.getEncoder().encodeToString(r2));
        }
        String ctA = enc.encrypt("secret with key A");
        String fromB = keyB.decrypt(ctA);
        check("decrypt with wrong key returns raw", ctA.equals(fromB));

        System.out.println("---");
        System.out.println("passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
