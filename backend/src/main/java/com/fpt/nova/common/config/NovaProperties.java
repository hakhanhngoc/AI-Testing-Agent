package com.fpt.nova.common.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties(prefix = "nova")
public class NovaProperties {

    private Jwt jwt = new Jwt();
    private AuthCookie authCookie = new AuthCookie();
    private AiAgents aiAgents = new AiAgents();
    private Runner runner = new Runner();
    private MinioConfig minio = new MinioConfig();
    private Features features = new Features();
    private Llm llm = new Llm();
    private Internal internal = new Internal();
    private Audit audit = new Audit();

    @Data
    public static class Jwt {
        @NotBlank
        private String secret;
        @Positive
        private int accessTtlMinutes = 30;
        @Positive
        private int refreshTtlDays = 7;
    }

    /**
     * HttpOnly cookie for the access JWT. The login endpoint emits a
     * Set-Cookie header and the FE rides it via {@code credentials:
     * 'include'}; SSE rides it via {@code EventSource(url, {withCredentials:
     * true})}. Bearer header support stays for non-browser callers
     * (curl, postman, service-to-service on user-acting paths).
     *
     * <p>{@code secure} should be true in any deployment that terminates TLS
     * (production behind ingress / load balancer). Local dev runs over HTTP
     * so the default is false; toggling it on without TLS would silently
     * break the cookie (browsers drop Secure cookies on plain HTTP).
     */
    @Data
    public static class AuthCookie {
        private String name = "nova_access_token";
        private boolean secure = false;
        /** "Lax" works for the SPA; tighten to "Strict" if no cross-site nav is required. */
        private String sameSite = "Lax";
        private String path = "/";
    }

    @Data
    public static class AiAgents {
        private String baseUrl = "http://localhost:8000";
        private int timeoutSeconds = 300;
    }

    @Data
    public static class Runner {
        private String baseUrl = "http://localhost:3100";
        private int timeoutSeconds = 600;
    }

    @Data
    public static class MinioConfig {
        private String endpoint;
        private String accessKey;
        private String secretKey;
        private String bucketArtifacts;
        private String bucketUploads;
    }

    @Data
    public static class Features {
        private boolean tokenTrackingEnabled = true;
        private boolean llmCacheEnabled = true;
    }

    @Data
    public static class Llm {
        private double costCapPerRunUsd = 2.0;
        private double costCapPerUserPerDayUsd = 20.0;
        private int maxOutputTokensPerCall = 8000;
    }

    /**
     * Service-to-service auth for /api/internal/** endpoints. The Python
     * ai-agents container has no user JWT, so we use a shared secret in
     * the {@code X-Internal-Secret} header to gate the audit ingest.
     *
     * <p>Empty secret = filter disabled (legacy Sprint 1-4 behavior, fine
     * for local dev). Production deploys MUST set a long random value.
     */
    @Data
    public static class Internal {
        private String secret = "";
        private String headerName = "X-Internal-Secret";
    }

    /**
     * Application-side encryption for sensitive llm_audit columns
     * (currently {@code user_prompt_sample}, since P2-S6 A2). The key is
     * a base64-encoded 32-byte AES-256 secret loaded from
     * {@code NOVA_AUDIT_ENCRYPT_KEY}.
     *
     * <p>Empty key = encryption disabled. Useful for local dev — the
     * sample column then stores plaintext (or whatever the Python side
     * sent). For any deployment carrying real prompts, this MUST be set
     * to a long random value generated via {@code openssl rand -base64 32}.
     */
    @Data
    public static class Audit {
        private String encryptKey = "";
    }
}
