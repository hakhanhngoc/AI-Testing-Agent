package com.fpt.nova.common.web;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/** Canonical paged response envelope used by all list endpoints. */
public record PagedResponse<T>(
        List<T> items,
        int page,
        int size,
        long total,
        int totalPages
) {
    public static <E, T> PagedResponse<T> from(Page<E> page, Function<E, T> mapper) {
        return new PagedResponse<>(
                page.map(mapper).getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
