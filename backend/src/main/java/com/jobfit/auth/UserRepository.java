package com.jobfit.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for {@link User}, supporting parameterized queries and dynamic Specifications.
 */
@Repository
public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByEmailVerificationToken(String token);

    long countByRoleAndActiveTrue(Role role);

    long countByRole(Role role);

    long countByActiveTrue();

    long countByEmailVerifiedTrue();
}
