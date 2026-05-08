package com.fpt.nova.testcase;

import com.fpt.nova.auth.UserRepository;
import com.fpt.nova.scenario.TestScenario;
import com.fpt.nova.scenario.TestScenarioRepository;
import com.fpt.nova.scenario.model.GeneratedBy;
import com.fpt.nova.scenario.model.ScenarioStatus;
import com.fpt.nova.testcase.model.TestCasePriority;
import com.fpt.nova.testcase.model.TestCaseStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Sprint 1 dev helper — seed sample test cases tied to existing APPROVED
 * scenarios so the Test Cases list (US-2.1) is useful to navigate before
 * AI test case generation lands (US-2.2, Sprint 2).
 *
 * Runs after DevScenarioSeedRunner (@Order 20). Idempotent.
 */
@Slf4j
@Component
@Profile({"dev", "default"})
@Order(30)
@RequiredArgsConstructor
public class DevTestCaseSeedRunner implements CommandLineRunner {

    private final TestCaseRepository repository;
    private final TestScenarioRepository scenarioRepository;
    private final UserRepository userRepository;

    @Value("${nova.seed.admin-email:admin@nova.local}")
    private String adminEmail;

    @Override
    public void run(String... args) {
        if (repository.count() > 0) {
            log.debug("test case seed skipped — table is not empty");
            return;
        }
        var admin = userRepository.findByEmailIgnoreCase(adminEmail).orElse(null);
        if (admin == null) {
            log.warn("test case seed skipped — seed admin user not found");
            return;
        }
        UUID createdBy = admin.getId();

        var approvedScenarios = scenarioRepository.findAll().stream()
                .filter(s -> s.getStatus() == ScenarioStatus.APPROVED)
                .toList();

        if (approvedScenarios.isEmpty()) {
            log.warn("test case seed skipped — no APPROVED scenarios found");
            return;
        }

        var samples = new ArrayList<TestCase>();
        for (TestScenario s : approvedScenarios) {
            if (s.getTitle().contains("Create new owner")) {
                samples.add(tc(s, "TC001 — Submit form with all valid fields",
                        "User is on /owners/new",
                        TestCasePriority.HIGH, TestCaseStatus.READY, GeneratedBy.AI, createdBy));
                samples.add(tc(s, "TC002 — Redirect to owner detail after save",
                        "Form submitted successfully in TC001",
                        TestCasePriority.MEDIUM, TestCaseStatus.DRAFT, GeneratedBy.AI, createdBy));
            } else if (s.getTitle().contains("blank firstName")) {
                samples.add(tc(s, "TC003 — Empty firstName shows validation error",
                        "User is on /owners/new with all fields filled except firstName",
                        TestCasePriority.MEDIUM, TestCaseStatus.DRAFT, GeneratedBy.AI, createdBy));
            } else if (s.getTitle().contains("incorrect password")) {
                samples.add(tc(s, "TC004 — Wrong password returns 401",
                        "Known valid account exists; user is on /login",
                        TestCasePriority.CRITICAL, TestCaseStatus.READY, GeneratedBy.MANUAL, createdBy));
                samples.add(tc(s, "TC005 — 5 failed attempts locks the account",
                        "Account lock policy = 5 attempts",
                        TestCasePriority.HIGH, TestCaseStatus.DRAFT, GeneratedBy.MANUAL, createdBy));
            }
        }

        repository.saveAll(samples);
        log.info("seeded {} sample test cases", samples.size());
    }

    private static TestCase tc(TestScenario scenario, String title, String precondition,
                               TestCasePriority priority, TestCaseStatus status,
                               GeneratedBy generatedBy, UUID createdBy) {
        return TestCase.builder()
                .scenario(scenario)
                .title(title)
                .precondition(precondition)
                .priority(priority)
                .status(status)
                .generatedBy(generatedBy)
                .version(1)
                .createdBy(createdBy)
                .build();
    }
}
