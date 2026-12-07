package com.jobfit.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures SpringDoc OpenAPI 3 / Swagger UI at {@code /swagger-ui.html} with Bearer JWT support.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME_NAME = "bearerAuth";

    @Bean
    public OpenAPI jobFitOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("JobFit — Employment Agency & Smart Recruitment Platform API")
                        .version("1.0.0")
                        .description("RESTful API v1 for JobFit (Topic Q) with stateless JWT authentication, "
                                + "4 RBAC roles, admin user & audit log governance, smart job matching, "
                                + "PDF resume auto-parsing, and conflict-free interview scheduling.")
                        .contact(new Contact()
                                .name("JobFit Team (G01_Lab02)")
                                .url("https://github.com/Huy-IU-2k6/JobFit-web"))
                        .license(new License().name("MIT License").url("https://opensource.org/licenses/MIT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME_NAME, new SecurityScheme()
                                .name(BEARER_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Paste a valid 15-minute JWT Access Token returned by /api/v1/auth/login")));
    }
}
