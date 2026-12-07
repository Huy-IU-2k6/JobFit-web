package com.jobfit.auth.dto;

import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

/**
 * Public-safe user profile DTO that never exposes password hashes or verification secrets.
 */
@Getter
@Builder
public class UserProfileResponse {

    private final Long id;
    private final String email;
    private final String fullName;
    private final String phone;
    private final Role role;
    private final boolean active;
    private final boolean emailVerified;
    private final LocalDateTime createdAt;
    private final LocalDateTime updatedAt;

    /**
     * Maps a {@link User} entity to a safe {@link UserProfileResponse}.
     */
    public static UserProfileResponse from(User user) {
        return UserProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(user.getRole())
                .active(user.isActive())
                .emailVerified(user.isEmailVerified())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .build();
    }
}
