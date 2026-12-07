package com.jobfit.auth;

import com.jobfit.auth.dto.AuthResponse;
import com.jobfit.auth.dto.LoginRequest;
import com.jobfit.auth.dto.LogoutRequest;
import com.jobfit.auth.dto.RefreshTokenRequest;
import com.jobfit.auth.dto.RegisterRequest;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing authentication and session lifecycle endpoints under {@code /api/v1/auth}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registration, JWT login, token refresh, logout, and email verification")
public class AuthController {

    private final AuthService authService;

    /**
     * Registers a new Job Seeker or Employer account.
     */
    @PostMapping("/register")
    @Operation(summary = "Register a new account (JOB_SEEKER or EMPLOYER)")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest servletRequest
    ) {
        AuthResponse response = authService.register(request, ClientIpResolver.resolve(servletRequest));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Account registered successfully.", response));
    }

    /**
     * Authenticates a user and issues a 15-minute Access Token and 7-day Refresh Token.
     */
    @PostMapping("/login")
    @Operation(summary = "Authenticate with email and password (rate-limited to 5 failed attempts/min/IP)")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest
    ) {
        String clientIp = ClientIpResolver.resolve(servletRequest);
        AuthResponse response = authService.login(request, clientIp);
        return ResponseEntity.ok(ApiResponse.ok("Login successful.", response));
    }

    /**
     * Exchanges a valid refresh token for a rotated Access + Refresh token pair.
     */
    @PostMapping("/refresh")
    @Operation(summary = "Rotate a valid refresh token for a fresh JWT pair")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        AuthResponse response = authService.refresh(request);
        return ResponseEntity.ok(ApiResponse.ok("Token refreshed successfully.", response));
    }

    /**
     * Revokes the provided refresh token (or all active tokens of the current user).
     */
    @PostMapping("/logout")
    @Operation(summary = "Revoke refresh token(s) and sign out")
    public ResponseEntity<ApiResponse<Void>> logout(
            @RequestBody(required = false) LogoutRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        authService.logout(request, principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Logged out successfully."));
    }

    /**
     * Marks a user's email address as verified using the token generated at registration.
     */
    @GetMapping("/verify-email")
    @Operation(summary = "Verify account email using a one-time verification token")
    public ResponseEntity<ApiResponse<Void>> verifyEmail(
            @RequestParam("token") String token,
            HttpServletRequest servletRequest
    ) {
        authService.verifyEmail(token, ClientIpResolver.resolve(servletRequest));
        return ResponseEntity.ok(ApiResponse.ok("Email verified successfully."));
    }
}
