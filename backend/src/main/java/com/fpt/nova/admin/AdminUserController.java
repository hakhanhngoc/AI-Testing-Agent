package com.fpt.nova.admin;

import com.fpt.nova.admin.dto.AdminUserSummary;
import com.fpt.nova.admin.dto.CreateUserRequest;
import com.fpt.nova.common.web.PagedResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Admin-only user CRUD (P2-S6.5). All endpoints are gated by
 * {@code PLATFORM_ADMIN} role — see {@link com.fpt.nova.auth.Role}.
 *
 * <p>Per SK AX Q3.2=(a), tenant provisioning is "platform admin manual
 * create" — there is no self-serve path. Combined with Q3.1=(c) one
 * tenant per user, creating a user implicitly creates a tenant.
 */
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminUserSummary create(@Valid @RequestBody CreateUserRequest req) {
        return service.create(req);
    }

    @GetMapping
    public PagedResponse<AdminUserSummary> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(page, size);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id) {
        service.deactivate(id);
    }
}
