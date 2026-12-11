package com.jobfit.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Servlet filter protecting sensitive authentication endpoints against brute-force and email-spam abuse:
 * <ul>
 *   <li>{@code POST /api/v1/auth/login}: blocks after 5 failed attempts/minute/IP.</li>
 *   <li>{@code POST /api/v1/auth/forgot-password} and {@code POST /api/v1/auth/resend-verification}:
 *       limits outbound email triggers to 5 requests/minute/IP.</li>
 * </ul>
 * Returns HTTP {@code 429 Too Many Requests} with a standard {@code Retry-After} header and JSON envelope.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String FORGOT_PASSWORD_PATH = "/api/v1/auth/forgot-password";
    private static final String RESEND_VERIFICATION_PATH = "/api/v1/auth/resend-verification";

    private final LoginRateLimitService rateLimitService;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (isLoginRequest(request)) {
            String clientIp = ClientIpResolver.resolve(request);
            long retryAfterSeconds = rateLimitService.getRetryAfterSecondsIfBlocked(clientIp);
            if (retryAfterSeconds > 0L) {
                log.warn("Blocked brute-force login attempt from ip={} retryAfter={}s",
                        clientIp, retryAfterSeconds);
                writeRateLimitedResponse(
                        response,
                        retryAfterSeconds,
                        "Too many failed login attempts. Please wait "
                                + retryAfterSeconds + " seconds before trying again."
                );
                return;
            }
        } else if (isEmailActionRequest(request)) {
            String clientIp = ClientIpResolver.resolve(request);
            long retryAfterSeconds = rateLimitService.tryConsumeEmailAction(request.getRequestURI(), clientIp);
            if (retryAfterSeconds > 0L) {
                log.warn("Blocked excessive email request on {} from ip={} retryAfter={}s",
                        request.getRequestURI(), clientIp, retryAfterSeconds);
                writeRateLimitedResponse(
                        response,
                        retryAfterSeconds,
                        "Too many email requests. Please wait "
                                + retryAfterSeconds + " seconds before trying again."
                );
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private void writeRateLimitedResponse(
            HttpServletResponse response,
            long retryAfterSeconds,
            String message
    ) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiResponse<Void> payload = ApiResponse.error("RATE_LIMIT_EXCEEDED", message);
        objectMapper.writeValue(response.getOutputStream(), payload);
    }

    private boolean isLoginRequest(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && LOGIN_PATH.equals(request.getRequestURI());
    }

    private boolean isEmailActionRequest(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        return FORGOT_PASSWORD_PATH.equals(uri) || RESEND_VERIFICATION_PATH.equals(uri);
    }
}
