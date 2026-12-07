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
 * Servlet filter protecting {@code POST /api/v1/auth/login} against brute-force attacks.
 * When an IP exceeds 5 failed login attempts within 1 minute, returns HTTP {@code 429 Too Many Requests}
 * with a standard {@code Retry-After} header and JSON error envelope.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

    private static final String LOGIN_PATH = "/api/v1/auth/login";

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
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                ApiResponse<Void> payload = ApiResponse.error(
                        "RATE_LIMIT_EXCEEDED",
                        "Too many failed login attempts. Please wait "
                                + retryAfterSeconds + " seconds before trying again."
                );
                objectMapper.writeValue(response.getOutputStream(), payload);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private boolean isLoginRequest(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && LOGIN_PATH.equals(request.getRequestURI());
    }
}
