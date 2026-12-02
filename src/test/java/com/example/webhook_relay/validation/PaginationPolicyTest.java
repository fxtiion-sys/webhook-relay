package com.example.webhook_relay.validation;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class PaginationPolicyTest {

    @ParameterizedTest
    @CsvSource({
            "0, 1",
            "0, 10",
            "0, 100",
            "1000, 100"
    })
    void shouldAcceptValidPagination(int page, int size) {

        assertDoesNotThrow(
                () -> PaginationPolicy.validate(page, size)
        );
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 10",
            "1001, 10",
            "0, 0",
            "0, -1",
            "0, 101",
            "0, 1000000",
            "2147483647, 10"
    })
    void shouldRejectInvalidPagination(int page, int size) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> PaginationPolicy.validate(page, size)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }
}
