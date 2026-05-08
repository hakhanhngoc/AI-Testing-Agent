package com.fpt.nova.playwright;

import com.fpt.nova.playwright.model.PlaywrightTestStatus;
import org.springframework.data.jpa.domain.Specification;

import java.util.Collection;
import java.util.UUID;

public final class PlaywrightTestSpecifications {

    private PlaywrightTestSpecifications() {}

    public static Specification<PlaywrightTest> testCaseId(UUID id) {
        if (id == null) return null;
        return (root, q, cb) -> cb.equal(root.get("testCase").get("id"), id);
    }

    public static Specification<PlaywrightTest> scenarioId(UUID id) {
        if (id == null) return null;
        return (root, q, cb) -> cb.equal(root.get("testCase").get("scenario").get("id"), id);
    }

    public static Specification<PlaywrightTest> statusIn(Collection<PlaywrightTestStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) return null;
        return (root, q, cb) -> root.get("status").in(statuses);
    }

    @SafeVarargs
    public static Specification<PlaywrightTest> allOf(Specification<PlaywrightTest>... specs) {
        Specification<PlaywrightTest> result = null;
        for (var s : specs) {
            if (s == null) continue;
            result = result == null ? s : result.and(s);
        }
        return result;
    }
}
