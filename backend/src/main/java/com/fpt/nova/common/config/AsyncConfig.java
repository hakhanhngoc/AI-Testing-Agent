package com.fpt.nova.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Phase 2 Sprint 3: enables {@code @Async} for the background test
 * execution path. The {@code execution-runner} pool is bounded so a
 * dispatch storm can't exhaust threads — excess jobs queue up to
 * {@code maxConcurrentRuns × 4}, then the caller's thread runs the job
 * synchronously (caller-runs back-pressure).
 *
 * <p>The {@link TaskDecorator} forwards the calling request's MDC and
 * SecurityContext into the worker thread so audit log correlation
 * (traceId, userId) survives the hand-off. Spring Boot does not do
 * this automatically.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    /** Bean name referenced by {@code @Async("executionRunner")}. */
    public static final String EXECUTION_RUNNER = "executionRunner";

    @Bean(EXECUTION_RUNNER)
    public Executor executionRunner() {
        ThreadPoolTaskExecutor pool = new ThreadPoolTaskExecutor();
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(8);
        pool.setQueueCapacity(32);
        pool.setKeepAliveSeconds(60);
        pool.setThreadNamePrefix("nova-exec-");
        pool.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        pool.setWaitForTasksToCompleteOnShutdown(true);
        pool.setAwaitTerminationSeconds(120);
        pool.setTaskDecorator(new MdcSecurityTaskDecorator());
        pool.initialize();
        return pool;
    }

    /**
     * Copies MDC + SecurityContext from the submitting thread into the
     * worker thread, then clears them on completion so threads recycled
     * back to the pool don't leak prior request state.
     */
    private static class MdcSecurityTaskDecorator implements TaskDecorator {
        @Override
        public Runnable decorate(Runnable runnable) {
            Map<String, String> mdc = MDC.getCopyOfContextMap();
            SecurityContext ctx = SecurityContextHolder.getContext();
            return () -> {
                if (mdc != null) MDC.setContextMap(mdc);
                SecurityContextHolder.setContext(ctx);
                try {
                    runnable.run();
                } finally {
                    MDC.clear();
                    SecurityContextHolder.clearContext();
                }
            };
        }
    }
}
