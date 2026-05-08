package com.fpt.nova.scenario.model;

/**
 * AI priority assignment per US-1.5 rules.
 * P0 = auth/payment/session/security, P1 = core business / write ops,
 * P2 = read/search/display, P3 = UI formatting / cosmetic.
 */
public enum ScenarioPriority {
    P0,
    P1,
    P2,
    P3
}
