package com.fpt.nova.testcase.model;

/**
 * Test case priority — distinct from scenario's P0-P3 tiering. This follows
 * the traditional QA severity scale (blueprint §3.2 data model).
 */
public enum TestCasePriority {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW
}
