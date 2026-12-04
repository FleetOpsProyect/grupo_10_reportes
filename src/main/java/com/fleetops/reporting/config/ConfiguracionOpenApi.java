package com.fleetops.reporting.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Datos generales del contrato OpenAPI publicado en /docs (HU-01, criterio 14). */
@Configuration
public class ConfiguracionOpenApi {

    private static final String ESQUEMA_BEARER = "bearerAuth";

    @Bean
    OpenAPI contratoReportes() {
        return new OpenAPI()
                .info(new Info()
                        .title("FleetOps · MS Reportes Operativos (Grupo 10)")
                        .version("1.0")
                        .description("Tablero de KPIs operativos de la flota. Modelo híbrido: el estado actual sale "
                                + "por HTTP de cada microservicio y el período sale de la base de lectura propia, "
                                + "alimentada por eventos SNS→SQS. El endpoint valida IdToken JWT RS256 de Cognito "
                                + "(roles FLEET_ADMIN o MANAGEMENT) y propaga el token Bearer a las fuentes HTTP."))
                .addSecurityItem(new SecurityRequirement().addList(ESQUEMA_BEARER))
                .components(new Components().addSecuritySchemes(ESQUEMA_BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("IdToken JWT de Cognito para reenviar a los microservicios fuente")));
    }
}
