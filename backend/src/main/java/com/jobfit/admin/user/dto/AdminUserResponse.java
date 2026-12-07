package com.jobfit.admin.user.dto;

import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

/**
 * Administrative user view DTO exposing audit metadata without sensitive credentials.
 */
@Getter
@Builder
public class AdminUserResponse {

    private final Long id;
    private final String email;
    private final String fullName;
    private final String phone;
    private final Role role;
    private final boolean active;
    private final boolean emailVerified;
    private final LocalDateTime createdAt;
    private final LocalDateTime updatedAt;
    private final Long createdBy;
    private final Long updatedBy;

    /**
     * Maps a persisted {@link User} entity into an {@link AdminUserResponse}.
     */
    public static AdminUserResponse from(User user) {
        return AdminUserResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(user.getRole())
                .active(user.isActive())
                .emailVerified(user.isEmailVerified())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .createdBy(user.getCreatedBy())
                .updatedBy(user.getUpdatedBy())
                .build();
    }
}
