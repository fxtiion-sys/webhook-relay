package com.example.webhook_relay.validation;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Defines shared pagination limits for delivery queries.
 */
public final class PaginationPolicy {

    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_PAGE_INDEX = 1000;

    private PaginationPolicy() {
    }

    public static void validate(int page, int size) {

        if (page < 0 || page > MAX_PAGE_INDEX) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be between 0 and 1000"
            );
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and 100"
            );
        }
    }
}