package com.fpt.nova.auth.dto;

public record LoginResponse(
        String accessToken,
        long expiresInSeconds,
        UserInfo user
) {}
