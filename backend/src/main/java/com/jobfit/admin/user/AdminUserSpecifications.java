package com.jobfit.admin.user;

import com.jobfit.auth.Role;
import com.jobfit.auth.User;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Dynamic parameterized JPA {@link Specification} builder for Admin User multi-criteria search
 * and 5+ filter combinations (zero string-concatenated SQL).
 */
public final class AdminUserSpecifications {

    private AdminUserSpecifications() {
    }

    /**
     * Composes a parameterized predicate across keyword search (email, fullName, phone)
     * and six filter dimensions: role, isActive, emailVerified, createdFrom, createdTo, hasPhone.
     */
    public static Specification<User> withFilters(
            String keyword,
            Role role,
            Boolean isActive,
            Boolean emailVerified,
            LocalDate createdFrom,
            LocalDate createdTo,
            Boolean hasPhone
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase(Locale.ROOT)) + "%";
                Predicate emailMatch = cb.like(cb.lower(root.get("email")), pattern, '\\');
                Predicate nameMatch = cb.like(cb.lower(root.get("fullName")), pattern, '\\');
                Predicate phoneMatch = cb.like(cb.lower(cb.coalesce(root.get("phone"), "")), pattern, '\\');
                predicates.add(cb.or(emailMatch, nameMatch, phoneMatch));
            }
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (isActive != null) {
                predicates.add(cb.equal(root.get("active"), isActive));
            }
            if (emailVerified != null) {
                predicates.add(cb.equal(root.get("emailVerified"), emailVerified));
            }
            if (createdFrom != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), createdFrom.atStartOfDay()));
            }
            if (createdTo != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), createdTo.atTime(LocalTime.MAX)));
            }
            if (Boolean.TRUE.equals(hasPhone)) {
                predicates.add(cb.and(
                        cb.isNotNull(root.get("phone")),
                        cb.notEqual(cb.trim(root.get("phone")), "")
                ));
            } else if (Boolean.FALSE.equals(hasPhone)) {
                predicates.add(cb.or(
                        cb.isNull(root.get("phone")),
                        cb.equal(cb.trim(root.get("phone")), "")
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
