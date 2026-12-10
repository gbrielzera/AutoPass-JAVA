package com.autopass.common.exception;

import com.autopass.common.response.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void businessExceptionMapsToItsCodeAndStatus() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/transactions");

        ResponseEntity<ApiError> response = handler.handleBusiness(
                new BusinessException(ErrorCode.INSUFFICIENT_BALANCE), request);

        assertThat(response.getStatusCode().value()).isEqualTo(422);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.error()).isEqualTo("INSUFFICIENT_BALANCE");
        assertThat(body.message()).isEqualTo("Saldo insuficiente para realizar a operação.");
        assertThat(body.path()).isEqualTo("/api/v1/transactions");
    }

    @Test
    void unexpectedExceptionDoesNotLeakInternalDetails() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/x");

        ResponseEntity<ApiError> response = handler.handleUnexpected(
                new IllegalStateException("db password is hunter2"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).doesNotContain("hunter2");
    }
}
