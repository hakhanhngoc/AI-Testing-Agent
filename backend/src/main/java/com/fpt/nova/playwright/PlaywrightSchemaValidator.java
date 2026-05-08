package com.fpt.nova.playwright;

import com.fpt.nova.common.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight structural validator for Playwright JSON payloads
 * (US-3.5 / US-4.3). The authoritative contract lives at
 * {@code docs/playwright-json-schema-v0.1.json} and the runner does the
 * full Ajv validation. This Java check is the cheap gate that protects
 * the database from junk and gives the editor immediate feedback.
 *
 * Rules enforced (the subset that matters for "is this even runnable"):
 * <ul>
 *   <li>{@code schemaVersion} must equal {@code "0.1"}</li>
 *   <li>{@code testSuite} must be a non-blank string</li>
 *   <li>{@code baseUrl} must start with http:// or https://</li>
 *   <li>{@code tests} must be a non-empty array</li>
 *   <li>Each test must have {@code name} and a non-empty {@code steps[]}</li>
 *   <li>Each step must have an {@code action} from the allowed enum</li>
 * </ul>
 *
 * Throws {@link ApiException} 422 with all collected errors so the
 * editor can render every issue at once instead of fix-and-retry.
 */
public final class PlaywrightSchemaValidator {

    private static final String SUPPORTED_SCHEMA = "0.1";

    private static final Set<String> ALLOWED_ACTIONS = Set.of(
            "goto", "click", "dblclick", "fill", "select", "check", "uncheck",
            "hover", "press", "wait", "wait_for_selector", "wait_for_url",
            "assert_url", "assert_visible", "assert_hidden", "assert_text",
            "assert_value", "assert_count", "assert_attribute",
            "screenshot", "scroll_into_view"
    );

    private PlaywrightSchemaValidator() {}

    public static void validate(Map<String, Object> json) {
        List<String> errors = new ArrayList<>();
        if (json == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "playwright_json_invalid", "Payload is empty");
        }

        Object schemaVersion = json.get("schemaVersion");
        if (!SUPPORTED_SCHEMA.equals(schemaVersion)) {
            errors.add("schemaVersion must be \"" + SUPPORTED_SCHEMA + "\" (got: " + schemaVersion + ")");
        }
        if (!isNonBlank(json.get("testSuite"))) {
            errors.add("testSuite must be a non-blank string");
        }
        Object baseUrl = json.get("baseUrl");
        if (!(baseUrl instanceof String s) || !s.matches("^https?://.+")) {
            errors.add("baseUrl must be an http(s):// URL");
        }
        Object tests = json.get("tests");
        if (!(tests instanceof List<?> list) || list.isEmpty()) {
            errors.add("tests must be a non-empty array");
        } else {
            for (int i = 0; i < list.size(); i++) {
                Object t = list.get(i);
                if (!(t instanceof Map<?, ?> test)) {
                    errors.add("tests[" + i + "] must be an object");
                    continue;
                }
                if (!isNonBlank(test.get("name"))) {
                    errors.add("tests[" + i + "].name is required");
                }
                Object steps = test.get("steps");
                if (!(steps instanceof List<?> stepList) || stepList.isEmpty()) {
                    errors.add("tests[" + i + "].steps must be a non-empty array");
                    continue;
                }
                for (int j = 0; j < stepList.size(); j++) {
                    Object step = stepList.get(j);
                    if (!(step instanceof Map<?, ?> stepMap)) {
                        errors.add("tests[" + i + "].steps[" + j + "] must be an object");
                        continue;
                    }
                    Object action = stepMap.get("action");
                    if (!(action instanceof String a) || !ALLOWED_ACTIONS.contains(a)) {
                        errors.add("tests[" + i + "].steps[" + j + "].action must be one of "
                                + ALLOWED_ACTIONS + " (got: " + action + ")");
                    }
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "playwright_json_invalid",
                    "Playwright JSON failed schema check: " + String.join("; ", errors));
        }
    }

    private static boolean isNonBlank(Object o) {
        return o instanceof String s && !s.isBlank();
    }
}
