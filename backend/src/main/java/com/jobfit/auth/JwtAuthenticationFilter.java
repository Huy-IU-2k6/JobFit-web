package com.jobfit.auth;

import com.jobfit.common.ClientIpResolver;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Extracts and validates Bearer JWT Access Tokens on incoming HTTP requests,
 * populating Spring Security's {@link SecurityContextHolder} and SLF4J MDC context
 * without ever logging sensitive token values.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        MDC.put("ip", ClientIpResolver.resolve(request));
        try {
            String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)
                    && SecurityContextHolder.getContext().getAuthentication() == null) {
                String jwt = authHeader.substring(BEARER_PREFIX.length()).trim();
                if (!jwt.isEmpty()) {
                    authenticateToken(jwt, request);
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }

    private void authenticateToken(String jwt, HttpServletRequest request) {
        try {
            Claims claims = jwtService.parseAndValidateAccessToken(jwt);
            String email = jwtService.extractEmail(claims);
            if (email == null || email.isBlank()) {
                return;
            }
            UserPrincipal principal = (UserPrincipal) userDetailsService.loadUserByUsername(email);
            if (!principal.isEnabled()) {
                log.warn("Rejected JWT authentication for deactivated user id={}", principal.getId());
                return;
            }
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            MDC.put("user", principal.getEmail());
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            // Never log the raw JWT string; record only the reason for audit visibility.
            log.debug("JWT authentication skipped: {}", ex.getMessage());
            SecurityContextHolder.clearContext();
        }
    }
}
