package com.fpt.nova.scenario;

import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.scenario.model.ScenarioType;
import org.springframework.data.jpa.domain.Specification;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Dynamic filter composition for the scenarios list (US-1.1 filter AC). */
public final class ScenarioSpecifications {

    private ScenarioSpecifications() {}

    public static Specification<TestScenario> moduleEquals(String module) {
        if (module == null || module.isBlank()) return null;
        return (root, q, cb) -> cb.equal(cb.lower(root.get("module")), module.trim().toLowerCase());
    }

    public static Specification<TestScenario> titleContains(String search) {
        if (search == null || search.isBlank()) return null;
        String like = "%" + search.trim().toLowerCase() + "%";
        return (root, q, cb) -> cb.like(cb.lower(root.get("title")), like);
    }

    public static Specification<TestScenario> statusIn(Collection<ScenarioStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) return null;
        return (root, q, cb) -> root.get("status").in(statuses);
    }

    public static Specification<TestScenario> typeIn(Collection<ScenarioType> types) {
        if (types == null || types.isEmpty()) return null;
        return (root, q, cb) -> root.get("type").in(types);
    }

    public static Specification<TestScenario> generatedBy(GeneratedBy generatedBy) {
        if (generatedBy == null) return null;
        return (root, q, cb) -> cb.equal(root.get("generatedBy"), generatedBy);
    }

    /** AND all non-null sub-specs. Returns null-safe identity when every input is null. */
    @SafeVarargs
    public static Specification<TestScenario> allOf(Specification<TestScenario>... specs) {
        List<Specification<TestScenario>> nonNull = java.util.Arrays.stream(specs)
                .filter(Objects::nonNull).toList();
        if (nonNull.isEmpty()) return (r, q, cb) -> cb.conjunction();
        Specification<TestScenario> combined = nonNull.get(0);
        for (int i = 1; i < nonNull.size(); i++) combined = combined.and(nonNull.get(i));
        return combined;
    }
}
