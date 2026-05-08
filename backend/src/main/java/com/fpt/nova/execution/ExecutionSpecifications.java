package com.fpt.nova.execution;

import com.fpt.nova.execution.model.ExecutionStatus;
import org.springframework.data.jpa.domain.Specification;

import java.util.Collection;
import java.util.UUID;

public final class ExecutionSpecifications {

    private ExecutionSpecifications() {}

    public static Specification<TestExecution> playwrightTestId(UUID id) {
        if (id == null) return null;
        return (root, q, cb) -> cb.equal(root.get("playwrightTest").get("id"), id);
    }

    public static Specification<TestExecution> testCaseId(UUID id) {
        if (id == null) return null;
        return (root, q, cb) -> cb.equal(
                root.get("playwrightTest").get("testCase").get("id"), id);
    }

    public static Specification<TestExecution> scenarioId(UUID id) {
        if (id == null) return null;
        return (root, q, cb) -> cb.equal(
                root.get("playwrightTest").get("testCase").get("scenario").get("id"), id);
    }

    public static Specification<TestExecution> statusIn(Collection<ExecutionStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) return null;
        return (root, q, cb) -> root.get("status").in(statuses);
    }

    @SafeVarargs
    public static Specification<TestExecution> allOf(Specification<TestExecution>... specs) {
        Specification<TestExecution> result = null;
        for (var s : specs) {
            if (s == null) continue;
            result = result == null ? s : result.and(s);
        }
        return result;
    }
}
