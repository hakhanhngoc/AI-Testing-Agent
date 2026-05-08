package com.fpt.nova.usage;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.common.web.PagedResponse;
import com.fpt.nova.usage.UsageQueryService.Period;
import com.fpt.nova.usage.dto.UsageSummary;
import com.fpt.nova.usage.dto.UserActionDetail;
import com.fpt.nova.usage.dto.UserActionRow;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/usage")
@RequiredArgsConstructor
public class UsageController {

    private final UsageQueryService query;

    @GetMapping("/me/summary")
    public UsageSummary summary(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "TODAY") Period period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        requireAuth(principal);
        return query.summarize(principal.userId(), period, from, to);
    }

    @GetMapping("/me/actions")
    public PagedResponse<UserActionRow> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        requireAuth(principal);
        return query.listMine(principal.userId(), page, size);
    }

    @GetMapping("/action/{id}")
    public UserActionDetail get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id
    ) {
        requireAuth(principal);
        return query.get(principal.userId(), id);
    }

    private static void requireAuth(UserPrincipal principal) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
    }
}
