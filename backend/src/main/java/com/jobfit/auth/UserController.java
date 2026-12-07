package com.jobfit.auth;

import com.jobfit.auth.dto.ChangePasswordRequest;
import com.jobfit.auth.dto.UpdateProfileRequest;
import com.jobfit.auth.dto.UserProfileResponse;
import com.jobfit.common.ApiResponse;
import com.jobfit.common.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing self-service profile management endpoints under {@code /api/v1/users/me}.
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "User Profile", description = "View/edit current user profile and change password")
public class UserController {

    private final UserService userService;

    /**
     * Retrieves the authenticated user's profile.
     */
    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user's profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getMyProfile(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        UserProfileResponse profile = userService.getProfile(principal.getId());
        return ResponseEntity.ok(ApiResponse.ok("Profile fetched successfully.", profile));
    }

    /**
     * Updates the authenticated user's full name and phone number.
     */
    @PutMapping("/me")
    @Operation(summary = "Update current authenticated user's profile")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateMyProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request,
            HttpServletRequest servletRequest
    ) {
        UserProfileResponse updated = userService.updateProfile(
                principal.getId(), request, ClientIpResolver.resolve(servletRequest));
        return ResponseEntity.ok(ApiResponse.ok("Profile updated successfully.", updated));
    }

    /**
     * Changes the authenticated user's password and revokes all active refresh tokens.
     */
    @PutMapping("/me/password")
    @Operation(summary = "Change current user's password and revoke existing refresh tokens")
    public ResponseEntity<ApiResponse<Void>> changeMyPassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest servletRequest
    ) {
        userService.changePassword(principal.getId(), request, ClientIpResolver.resolve(servletRequest));
        return ResponseEntity.ok(ApiResponse.ok(
                "Password changed successfully. Please sign in again on other devices."));
    }
}
