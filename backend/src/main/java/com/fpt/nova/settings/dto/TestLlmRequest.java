package com.fpt.nova.settings.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record TestLlmRequest(
        @NotBlank
        @Pattern(regexp = "A1|A2_scenario|A2_testcase|A3|A4",
                 message = "agent must be one of: A1, A2_scenario, A2_testcase, A3, A4")
        String agent
) {}
