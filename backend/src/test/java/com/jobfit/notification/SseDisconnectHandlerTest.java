package com.jobfit.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class SseDisconnectHandlerTest {

    private final SseDisconnectHandler handler = new SseDisconnectHandler();

    @Test
    void brokenPipeOnStreamIsSwallowedWithoutBody() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/notifications/stream");

        ResponseEntity<?> response = handler.handleIo(new IOException("Broken pipe"), request);

        assertThat(response).isNull();
    }

    @Test
    void disconnectIsDetectedThroughTheCauseChain() {
        IOException wrapped = new IOException("write failed", new IOException("Connection reset by peer"));

        assertThat(SseDisconnectHandler.isClientDisconnect(wrapped)).isTrue();
        assertThat(SseDisconnectHandler.isClientDisconnect(new IOException("Disk full"))).isFalse();
    }

    @Test
    void eventStreamRequestIsRecognisedByAcceptHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/anything");
        request.addHeader("Accept", "text/event-stream");

        assertThat(SseDisconnectHandler.isEventStream(request)).isTrue();
    }

    @Test
    void otherIoErrorsStillReturn500() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/resumes/5/file");

        ResponseEntity<?> response = handler.handleIo(new IOException("Disk full"), request);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
