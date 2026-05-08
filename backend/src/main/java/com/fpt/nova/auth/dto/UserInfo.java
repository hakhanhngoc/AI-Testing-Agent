package com.fpt.nova.auth.dto;

import com.fpt.nova.auth.Role;
import com.fpt.nova.auth.User;

import java.util.UUID;

public record UserInfo(
        UUID id,
        String email,
        String displayName,
        Role role
) {
    public static UserInfo from(User u) {
        return new UserInfo(u.getId(), u.getEmail(), u.getDisplayName(), u.getRole());
    }
}
