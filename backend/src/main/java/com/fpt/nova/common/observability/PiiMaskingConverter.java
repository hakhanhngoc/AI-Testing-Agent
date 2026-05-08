package com.fpt.nova.common.observability;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.util.regex.Pattern;

/**
 * P2-S5 — Logback converter that scrubs PII from log message bodies before
 * they reach stdout (and, downstream, Loki). Used as {@code %masked} in
 * {@code logback-spring.xml}.
 *
 * <p>What it scrubs (the highest-risk + lowest-collateral patterns):
 *
 * <ul>
 *   <li>Email addresses → {@code <email>}. Common in user_actions,
 *       audit logs, and exception messages on the auth path.</li>
 *   <li>{@code Authorization: Bearer ...} segments → {@code Bearer <token>}.
 *       Mostly defensive — the JwtAuthenticationFilter shouldn't log
 *       headers, but a stack trace from an HTTP client could.</li>
 *   <li>IPv4 addresses → {@code <ip>}. user_actions records client_ip
 *       in DB (intentional for audit) but we don't want it in the free-form
 *       log stream too.</li>
 * </ul>
 *
 * <p>What we deliberately don't scrub:
 *
 * <ul>
 *   <li>UUIDs — user IDs, execution IDs, and action IDs are essential
 *       for log-correlation joins.</li>
 *   <li>Source-code bodies inside LLM prompts — corrupting the prompt
 *       would break the call. {@code llm_audit.user_prompt_sample} is
 *       encrypted at rest via {@link com.fpt.nova.usage.LlmAuditEncryption}
 *       (V5 + P2-S6 A2); set {@code NOVA_AUDIT_ENCRYPT_KEY} in any
 *       deployment carrying real prompts.</li>
 *   <li>JWT contents — the filter never logs the parsed claims; the
 *       Bearer-prefix scrub catches the only place it could leak.</li>
 * </ul>
 */
public class PiiMaskingConverter extends ClassicConverter {

    // Email — basic but matches the practical shapes (admin@nova.local, foo+bar@x.io).
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9_.+-]+@[A-Za-z0-9-]+\\.[A-Za-z0-9.-]+"
    );

    // Authorization: Bearer <token> (case-insensitive, header name + value).
    private static final Pattern BEARER = Pattern.compile(
            "(?i)Bearer\\s+[A-Za-z0-9._\\-]+"
    );

    // IPv4 only — IPv6 redaction adds complexity for marginal value here.
    private static final Pattern IPV4 = Pattern.compile(
            "\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b"
    );

    @Override
    public String convert(ILoggingEvent event) {
        String message = event.getFormattedMessage();
        if (message == null || message.isEmpty()) return "";
        return mask(message);
    }

    static String mask(String input) {
        // Order matters — Bearer scrub before any other so the token text
        // never gets a chance to be partially redacted by another rule.
        String out = BEARER.matcher(input).replaceAll("Bearer <token>");
        out = EMAIL.matcher(out).replaceAll("<email>");
        out = IPV4.matcher(out).replaceAll("<ip>");
        return out;
    }
}
