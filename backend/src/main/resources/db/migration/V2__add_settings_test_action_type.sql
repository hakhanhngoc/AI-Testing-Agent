-- Add SETTINGS_TEST action type for the [Test LLM] button in Settings (US-7.4).
-- The baseline V1 check constraint enumerates only the pipeline-triggered actions;
-- a settings-level LLM probe still consumes tokens so it needs a first-class
-- entry in the user_actions + llm_audit hierarchy (§9.3).

ALTER TABLE user_actions DROP CONSTRAINT user_actions_action_type_check;

ALTER TABLE user_actions
    ADD CONSTRAINT user_actions_action_type_check CHECK (action_type IN (
        'SCENARIO_GENERATE',
        'TESTCASE_GENERATE',
        'PLAYWRIGHT_GENERATE',
        'PIPELINE_RUN_FULL',
        'FIX_SUGGESTION_RETRY',
        'FIX_SUGGESTION_AUTO',
        'DISPATCH_TO_RUNNER',
        'SETTINGS_TEST'
    ));
