package com.fpt.nova.auth;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Seeds a default admin user on startup when NOVA_SEED_ADMIN_EMAIL is set.
 * Intended for dev + Sprint 1 UAT; remove or disable in production via profile.
 *
 * Set env vars:
 *   NOVA_SEED_ADMIN_EMAIL=admin@nova.local
 *   NOVA_SEED_ADMIN_PASSWORD=admin1234
 *   NOVA_SEED_ADMIN_NAME=Default Admin
 */
@Slf4j
@Component
@Profile({"dev", "default"})
@RequiredArgsConstructor
public class DevSeedRunner implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${nova.seed.admin-email:admin@nova.local}")
    private String adminEmail;

    @Value("${nova.seed.admin-password:admin1234}")
    private String adminPassword;

    @Value("${nova.seed.admin-name:Default Admin}")
    private String adminName;

    @Override
    public void run(String... args) {
        userRepository.findByEmailIgnoreCase(adminEmail).ifPresentOrElse(
                u -> log.info("seed admin '{}' already exists, skipping", adminEmail),
                () -> {
                    // P2-S6.5 — seeded admin is PLATFORM_ADMIN with the 'system'
                    // tenant sentinel so it bypasses RLS for ops support. New
                    // tenanted users come in via /api/admin/users.
                    var u = User.builder()
                            .email(adminEmail)
                            .passwordHash(passwordEncoder.encode(adminPassword))
                            .displayName(adminName)
                            .role(Role.PLATFORM_ADMIN)
                            .tenantId("system")
                            .active(true)
                            .build();
                    userRepository.save(u);
                    log.warn("==== Seeded default admin ====");
                    log.warn("  email:    {}", adminEmail);
                    log.warn("  password: {}  (change via NOVA_SEED_ADMIN_PASSWORD)", adminPassword);
                    log.warn("  role:     PLATFORM_ADMIN (RLS bypass — ops only)");
                    log.warn("==============================");
                }
        );
    }
}
