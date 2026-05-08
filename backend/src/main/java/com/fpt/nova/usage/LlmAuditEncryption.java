package com.fpt.nova.usage;

import com.fpt.nova.common.config.NovaProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM encryption for {@code llm_audit.user_prompt_sample}.
 *
 * <p>Stored format: {@code "v1:" + base64(iv || ciphertext || tag)}.
 * The {@code v1:} prefix lets us rotate algorithms later without
 * breaking older rows — {@link #decrypt(String)} dispatches on it.
 *
 * <p>When the key is not configured ({@code nova.audit.encrypt-key}
 * empty) both methods are pass-through. This keeps local dev usable
 * without a generated key, at the cost of any prompt sample sent by
 * Python being stored plaintext. Production deploys MUST set the key.
 *
 * <p>Bytes laid out per call: 12-byte random IV, ciphertext, 16-byte
 * GCM tag. {@link Cipher#doFinal(byte[])} appends the tag to the
 * ciphertext automatically; decrypt reverses by slicing off the IV.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class LlmAuditEncryption {

    static final String VERSION_PREFIX = "v1:";
    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int AES_KEY_BYTES = 32;

    private final NovaProperties props;
    private final SecureRandom random = new SecureRandom();

    private SecretKey key;
    private boolean enabled;

    @PostConstruct
    void init() {
        String configured = props.getAudit().getEncryptKey();
        if (configured == null || configured.isBlank()) {
            this.enabled = false;
            log.warn("llm_audit encryption DISABLED — set nova.audit.encrypt-key (NOVA_AUDIT_ENCRYPT_KEY) for any deployment carrying real prompts");
            return;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(configured);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "nova.audit.encrypt-key must be valid base64 (generate via 'openssl rand -base64 32')", e);
        }
        if (decoded.length != AES_KEY_BYTES) {
            throw new IllegalStateException(
                    "nova.audit.encrypt-key must decode to exactly 32 bytes (AES-256); got " + decoded.length);
        }
        this.key = new SecretKeySpec(decoded, ALGORITHM);
        this.enabled = true;
        log.info("llm_audit encryption enabled (AES-256-GCM)");
    }

    /** Encrypt the input. Returns {@code null} for null input. Returns
     *  plaintext unchanged when encryption is disabled. */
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
            throw new IllegalStateException("llm_audit encrypt failed", e);
        }
    }

    /** Decrypt a stored value. Returns {@code null} for null input. If
     *  the value lacks the version prefix it is returned unchanged
     *  (legacy plaintext, or values written while encryption was
     *  disabled). Decryption failure is logged and degrades to
     *  returning the raw input — never throws — so a corrupt or
     *  rotated-out audit row doesn't kill the whole drill-down page. */
    public String decrypt(String stored) {
        if (stored == null) return null;
        if (!stored.startsWith(VERSION_PREFIX)) return stored;
        if (!enabled) {
            log.warn("llm_audit row encrypted (v1:) but key not configured — returning ciphertext");
            return stored;
        }
        try {
            byte[] joined = Base64.getDecoder().decode(stored.substring(VERSION_PREFIX.length()));
            if (joined.length <= IV_BYTES) {
                throw new IllegalArgumentException("ciphertext too short");
            }
            byte[] iv = new byte[IV_BYTES];
            byte[] ct = new byte[joined.length - IV_BYTES];
            System.arraycopy(joined, 0, iv, 0, IV_BYTES);
            System.arraycopy(joined, IV_BYTES, ct, 0, ct.length);
            Cipher c = Cipher.getInstance(TRANSFORMATION);
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(c.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("llm_audit decrypt failed (returning raw): {}", e.toString());
            return stored;
        }
    }
}
