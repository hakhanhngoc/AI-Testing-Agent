package com.fpt.nova.scenario;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.scenario.dto.ScenarioDetail;
import com.fpt.nova.scenario.dto.ScenarioSummary;
import com.fpt.nova.scenario.dto.ScenarioUpdateRequest;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.scenario.model.PrioritySource;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.scenario.model.ScenarioType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.UUID;

import static com.fpt.nova.scenario.ScenarioSpecifications.*;

@Service
@RequiredArgsConstructor
public class TestScenarioService {

    private static final int MAX_PAGE_SIZE = 100;

    private final TestScenarioRepository repository;

    @Transactional(readOnly = true)
    public PagedResponse<ScenarioSummary> list(
            String module,
            Collection<ScenarioStatus> statuses,
            Collection<ScenarioType> types,
            GeneratedBy generatedBy,
            String search,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        var spec = allOf(
                moduleEquals(module),
                statusIn(statuses),
                typeIn(types),
                generatedBy(generatedBy),
                titleContains(search)
        );

        var pageable = PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Direction.DESC, "updatedAt"));

        var result = repository.findAll(spec, pageable);
        return PagedResponse.from(result, ScenarioSummary::from);
    }

    @Transactional(readOnly = true)
    public ScenarioDetail findById(UUID id) {
        return ScenarioDetail.from(load(id));
    }

    /**
     * Partial update (US-1.3). Null fields are left untouched.
     * <ul>
     *   <li>Changing title regenerates {@code title_hash}.</li>
     *   <li>Changing priority flips {@code prioritySource} to USER — per US-1.5 AC(2)
     *       "AI-assigned priority is editable by the user".</li>
     *   <li>{@code confidence} / {@code confidenceReason} / {@code prioritySignals}
     *       are not recalculated on manual edit (US-3.6 AC(6)).</li>
     * </ul>
     */
    @Transactional
    public ScenarioDetail update(UUID id, ScenarioUpdateRequest patch) {
        var s = load(id);

        if (patch.title() != null && !patch.title().equals(s.getTitle())) {
            s.setTitle(patch.title());
            s.setTitleHash(sha256((s.getModule() == null ? "" : s.getModule()) + "|" + patch.title()));
        }
        if (patch.description() != null) s.setDescription(patch.description());
        if (patch.module() != null && !patch.module().equals(s.getModule())) {
            s.setModule(patch.module());
            // Module is part of the title-hash composite key used for dedup — recompute.
            s.setTitleHash(sha256(patch.module() + "|" + s.getTitle()));
        }
        if (patch.type() != null) s.setType(patch.type());
        if (patch.priority() != null && patch.priority() != s.getPriority()) {
            s.setPriority(patch.priority());
            s.setPrioritySource(PrioritySource.USER);
        }
        if (patch.status() != null && patch.status() != s.getStatus()) {
            assertValidTransition(s.getStatus(), patch.status());
            s.setStatus(patch.status());
        }
        if (patch.sourceFilePath() != null) s.setSourceFilePath(patch.sourceFilePath());
        if (patch.sourceFunction() != null) s.setSourceFunction(patch.sourceFunction());

        repository.save(s);
        return ScenarioDetail.from(s);
    }

    // ------------------------------------------------------------------

    /**
     * US-1.7 status state machine. Allowed transitions:
     *
     *   DRAFT      -> IN_REVIEW  | ARCHIVED
     *   IN_REVIEW  -> APPROVED   | DRAFT      | ARCHIVED
     *   APPROVED   -> ARCHIVED   | IN_REVIEW  (re-review uncommon but legal)
     *   ARCHIVED   -> DRAFT      (un-archive)
     *
     * Forward-only progression toward APPROVED is the happy path; the side
     * edges exist for human realities (rejecting on review, un-archiving by
     * mistake, demoting an approved scenario after a code change).
     */
    private static void assertValidTransition(com.fpt.nova.scenario.model.ScenarioStatus from,
                                              com.fpt.nova.scenario.model.ScenarioStatus to) {
        boolean ok = switch (from) {
            case DRAFT     -> to == com.fpt.nova.scenario.model.ScenarioStatus.IN_REVIEW
                           || to == com.fpt.nova.scenario.model.ScenarioStatus.ARCHIVED;
            case IN_REVIEW -> to == com.fpt.nova.scenario.model.ScenarioStatus.APPROVED
                           || to == com.fpt.nova.scenario.model.ScenarioStatus.DRAFT
                           || to == com.fpt.nova.scenario.model.ScenarioStatus.ARCHIVED;
            case APPROVED  -> to == com.fpt.nova.scenario.model.ScenarioStatus.ARCHIVED
                           || to == com.fpt.nova.scenario.model.ScenarioStatus.IN_REVIEW;
            case ARCHIVED  -> to == com.fpt.nova.scenario.model.ScenarioStatus.DRAFT;
        };
        if (!ok) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "invalid_status_transition",
                    "Cannot move scenario from " + from + " to " + to);
        }
    }

    private TestScenario load(UUID id) {
        return repository.findById(id).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, "scenario_not_found",
                        "Scenario not found: " + id));
    }

    private static String sha256(String s) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
