package me.agustinrh.hookrelay.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI hookRelayOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("HookRelay API")
                        .version("v1")
                        .description("Reliable webhook delivery with idempotent ingest, HMAC signatures, retries, and DLQ."))
                .components(new Components().addSecuritySchemes(
                        "apiKey",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-Api-Key")));
    }
}
