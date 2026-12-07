package com.jobfit.auth;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobfit.auth.dto.LoginRequest;
import com.jobfit.auth.dto.RegisterRequest;
import com.jobfit.auth.dto.UserProfileResponse;
import com.jobfit.common.GlobalExceptionHandler;
import com.jobfit.common.exception.UnauthorizedException;
import com.jobfit.config.CorsConfig;
import com.jobfit.config.LoginRateLimitService;
import com.jobfit.config.RateLimitFilter;
import com.jobfit.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * MockMvc web-security integration tests verifying security headers, Bean Validation fieldErrors,
 * JWT Bearer authentication, and Bucket4j HTTP 429 login rate limiting.
 */
@WebMvcTest(controllers = {AuthController.class, UserController.class})
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    RateLimitFilter.class,
    LoginRateLimitService.class,
    JwtAuthenticationFilter.class,
    JwtService.class,
    JwtProperties.class,
    GlobalExceptionHandler.class
})
@TestPropertySource(properties = {
    "app.jwt.secret=jobfit-webmvc-test-secret-key-with-at-least-32-bytes",
    "app.jwt.access-expiration-ms=900000",
    "app.rate-limit.login-max-failed-attempts=5",
    "app.rate-limit.login-window-minutes=1"
})
class AuthSecurityWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private LoginRateLimitService loginRateLimitService;

    @MockBean
    private AuthService authService;

    @MockBean
    private UserService userService;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @BeforeEach
    void resetRateLimits() {
        loginRateLimitService.clearAll();
    }

    @Test
    @DisplayName("Invalid register payload returns 400 with structured fieldErrors and defensive security headers")
    void registerValidationReturnsFieldErrorsAndHeaders() throws Exception {
        RegisterRequest invalid = new RegisterRequest("not-an-email", "weak", "A", "bad!", Role.JOB_SEEKER);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email", notNullValue()))
                .andExpect(jsonPath("$.fieldErrors.password", notNullValue()))
                .andExpect(jsonPath("$.fieldErrors.fullName", notNullValue()));
    }

    @Test
    @DisplayName("6th login attempt after 5 failed attempts returns HTTP 429 with Retry-After header")
    void loginRateLimitReturns429() throws Exception {
        String ip = "198.51.100.77";
        when(authService.login(any(LoginRequest.class), anyString())).thenAnswer(inv -> {
            loginRateLimitService.recordFailedAttempt(inv.getArgument(1));
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
        });

        String payload = objectMapper.writeValueAsString(new LoginRequest("admin@jobfit.vn", "Wrong123!"));

        for (int attempt = 1; attempt <= 5; attempt++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .header("X-Forwarded-For", ip)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("Protected /api/v1/users/me returns 401 anonymously and 200 with a valid Bearer JWT")
    void protectedProfileRequiresValidJwt() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"));

        User user = User.builder()
                .id(4L)
                .email("seeker@jobfit.vn")
                .passwordHash("$2a$10$dummy")
                .fullName("Le Quoc Bao")
                .role(Role.JOB_SEEKER)
                .active(true)
                .emailVerified(true)
                .build();

        String jwt = jwtService.generateAccessToken(user);
        when(customUserDetailsService.loadUserByUsername("seeker@jobfit.vn"))
                .thenReturn(UserPrincipal.from(user));
        when(userService.getProfile(4L)).thenReturn(UserProfileResponse.from(user));

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.email").value("seeker@jobfit.vn"))
                .andExpect(jsonPath("$.data.role").value("JOB_SEEKER"));
    }
}
