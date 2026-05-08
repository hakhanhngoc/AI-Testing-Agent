package com.fpt.nova.scenario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface TestScenarioRepository
        extends JpaRepository<TestScenario, UUID>,
                JpaSpecificationExecutor<TestScenario> {
}
