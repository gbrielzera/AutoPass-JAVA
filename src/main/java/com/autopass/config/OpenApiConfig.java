package com.autopass.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI autoPassOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("AutoPass API")
                        .version("v1")
                        .description("Simulated automatic payment platform for tolls and parking."))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Driver/admin token from /api/v1/auth/login, "
                                + "or partner token from /oauth2/token.")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
