package com.fpt.nova.pipeline;

import com.fpt.nova.common.exception.ApiException;
import com.fpt.nova.common.security.UserPrincipal;
import com.fpt.nova.pipeline.dto.FullPipelineRequest;
import com.fpt.nova.pipeline.dto.FullPipelineResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pipeline")
@RequiredArgsConstructor
public class PipelineController {

    private final FullPipelineService fullPipelineService;

    /**
     * US-4.12 — Generate &amp; Run Full Pipeline.
     * Synchronous: BE chains every stage and returns the aggregate when the
     * runner reports back. Slow but ideal for the demo flow.
     */
    @PostMapping("/run-full")
    public FullPipelineResponse runFull(
            @Valid @RequestBody FullPipelineRequest req,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request
    ) {
        if (principal == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Not authenticated");
        }
        return fullPipelineService.run(
                req,
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent")
        );
    }
}
