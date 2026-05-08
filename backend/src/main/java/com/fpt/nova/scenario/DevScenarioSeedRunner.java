package com.fpt.nova.scenario;

import com.fpt.nova.auth.UserRepository;
import com.fpt.nova.scenario.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Sprint 1 dev helper — seeds a handful of realistic scenarios if the
 * test_scenarios table is empty so the list page (US-1.1) is useful to
 * navigate before US-1.5 AI generation lands.
 *
 * Runs only in `dev` / default profiles, and only when the table is empty —
 * never overwrites real data.
 */
@Slf4j
@Component
@Profile({"dev", "default"})
@Order(20)   // runs after DevSeedRunner (which seeds the admin user)
@RequiredArgsConstructor
public class DevScenarioSeedRunner implements CommandLineRunner {

    private final TestScenarioRepository repository;
    private final UserRepository userRepository;

    @Value("${nova.seed.admin-email:admin@nova.local}")
    private String adminEmail;

    @Override
    public void run(String... args) {
        if (repository.count() > 0) {
            log.debug("scenario seed skipped — table is not empty");
            return;
        }
        var creator = userRepository.findByEmailIgnoreCase(adminEmail).orElse(null);
        if (creator == null) {
            log.warn("scenario seed skipped — seed admin user not found");
            return;
        }

        UUID createdBy = creator.getId();
        var samples = List.of(
                sample("Create new owner with valid data",
                        "owners", ScenarioType.HAPPY_PATH, ScenarioPriority.P1,
                        ScenarioStatus.APPROVED, ScenarioConfidence.HIGH,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/owner/OwnerController.java",
                        "processCreationForm",
                        "User submits the new-owner form with valid name, address, city, and a 10-digit phone. System saves the owner and redirects.",
                        createdBy),

                sample("Reject owner creation with blank firstName",
                        "owners", ScenarioType.NEGATIVE, ScenarioPriority.P2,
                        ScenarioStatus.APPROVED, ScenarioConfidence.HIGH,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/owner/OwnerController.java",
                        "processCreationForm",
                        "User leaves firstName empty. System returns validation error and re-renders the form.",
                        createdBy),

                sample("Reject owner creation with invalid phone format",
                        "owners", ScenarioType.BOUNDARY, ScenarioPriority.P2,
                        ScenarioStatus.IN_REVIEW, ScenarioConfidence.MEDIUM,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/owner/OwnerController.java",
                        "processCreationForm",
                        "Phone does not match 10 digits. System rejects with pattern validation error.",
                        createdBy),

                sample("Search owners by last name",
                        "owners", ScenarioType.HAPPY_PATH, ScenarioPriority.P2,
                        ScenarioStatus.DRAFT, ScenarioConfidence.HIGH,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/owner/OwnerController.java",
                        "processFindForm",
                        "Searches by partial last name and returns matching owners paginated.",
                        createdBy),

                sample("Display vet directory",
                        "vet", ScenarioType.HAPPY_PATH, ScenarioPriority.P2,
                        ScenarioStatus.DRAFT, ScenarioConfidence.HIGH,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/vet/VetController.java",
                        "showVetList",
                        "Lists all vets with specialties.",
                        createdBy),

                sample("Edit owner with empty payload returns 400",
                        "owners", ScenarioType.NEGATIVE, ScenarioPriority.P2,
                        ScenarioStatus.DRAFT, ScenarioConfidence.MEDIUM,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/owner/OwnerController.java",
                        "processUpdateOwnerForm",
                        "Submitting an empty owner payload to update form should fail validation.",
                        createdBy),

                sample("Login with incorrect password shows error",
                        "auth", ScenarioType.NEGATIVE, ScenarioPriority.P0,
                        ScenarioStatus.APPROVED, null,
                        GeneratedBy.MANUAL,
                        null, null,
                        "Manually authored to cover a security-critical flow AI missed.",
                        createdBy),

                sample("Pet visit add with future date",
                        "visits", ScenarioType.EDGE_CASE, ScenarioPriority.P3,
                        ScenarioStatus.ARCHIVED, ScenarioConfidence.LOW,
                        GeneratedBy.AI,
                        "src/main/java/org/springframework/samples/petclinic/visit/VisitController.java",
                        "processNewVisitForm",
                        "Scheduling a visit with a far-future date. Edge case that may not matter.",
                        createdBy)
        );

        repository.saveAll(samples);
        log.info("seeded {} sample scenarios", samples.size());
    }

    private static TestScenario sample(String title, String module, ScenarioType type,
                                       ScenarioPriority priority, ScenarioStatus status,
                                       ScenarioConfidence confidence, GeneratedBy generatedBy,
                                       String sourceFile, String sourceFn, String description,
                                       UUID createdBy) {
        return TestScenario.builder()
                .title(title)
                .titleHash(sha256(module + "|" + title))
                .description(description)
                .module(module)
                .type(type)
                .priority(priority)
                .prioritySource(generatedBy == GeneratedBy.AI
                        ? PrioritySource.AI : PrioritySource.USER)
                .prioritySignals(generatedBy == GeneratedBy.AI
                        ? signalsFor(priority, module) : List.of())
                .confidence(confidence)
                .confidenceReason(generatedBy == GeneratedBy.AI
                        ? confidenceReasonFor(confidence) : null)
                .status(status)
                .sourceFilePath(sourceFile)
                .sourceFunction(sourceFn)
                .generatedBy(generatedBy)
                .version(1)
                .createdBy(createdBy)
                .build();
    }

    private static List<String> signalsFor(ScenarioPriority priority, String module) {
        return switch (priority) {
            case P0 -> List.of(
                    module.toLowerCase().contains("auth") ? "Auth domain" : "Security-critical",
                    "Session/security surface"
            );
            case P1 -> List.of(
                    "Core business flow",
                    "Data-write operation on critical entity",
                    "High dependency depth"
            );
            case P2 -> List.of(
                    "Read / search / display operation",
                    "Low dependency depth"
            );
            case P3 -> List.of("UI formatting / cosmetic behavior");
        };
    }

    private static String confidenceReasonFor(ScenarioConfidence confidence) {
        if (confidence == null) return null;
        return switch (confidence) {
            case HIGH   -> "Well-documented source with explicit validation; spec assumed, schema validated on first pass.";
            case MEDIUM -> "Source parseable but spec doc absent, or schema validation required minor corrections.";
            case LOW    -> "Source sparse or minified; no spec doc; schema corrections applied.";
        };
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
