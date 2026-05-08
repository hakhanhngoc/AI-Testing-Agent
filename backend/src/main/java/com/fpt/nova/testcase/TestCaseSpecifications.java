package com.fpt.nova.testcase;

import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import org.springframework.data.jpa.domain.Specification;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Dynamic filter composition for the test cases list (US-2.1). */
public final class TestCaseSpecifications {

    private TestCaseSpecifications() {}

    public static Specification<TestCase> scenarioId(UUID scenarioId) {
        if (scenarioId == null) return null;
        return (root, q, cb) -> cb.equal(root.get("scenario").get("id"), scenarioId);
    }

    public static Specification<TestCase> statusIn(Collection<TestCaseStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) return null;
        return (root, q, cb) -> root.get("status").in(statuses);
    }

    public static Specification<TestCase> priorityIn(Collection<TestCasePriority> priorities) {
        if (priorities == null || priorities.isEmpty()) return null;
        return (root, q, cb) -> root.get("priority").in(priorities);
    }

    public static Specification<TestCase> generatedBy(GeneratedBy generatedBy) {
        if (generatedBy == null) return null;
        return (root, q, cb) -> cb.equal(root.get("generatedBy"), generatedBy);
    }

    public static Specification<TestCase> titleContains(String search) {
        if (search == null || search.isBlank()) return null;
        String like = "%" + search.trim().toLowerCase() + "%";
        return (root, q, cb) -> cb.like(cb.lower(root.get("title")), like);
    }

    @SafeVarargs
    public static Specification<TestCase> allOf(Specification<TestCase>... specs) {
        List<Specification<TestCase>> nonNull = java.util.Arrays.stream(specs)
                .filter(Objects::nonNull).toList();
        if (nonNull.isEmpty()) return (r, q, cb) -> cb.conjunction();
        Specification<TestCase> combined = nonNull.get(0);
        for (int i = 1; i < nonNull.size(); i++) combined = combined.and(nonNull.get(i));
        return combined;
    }
}
