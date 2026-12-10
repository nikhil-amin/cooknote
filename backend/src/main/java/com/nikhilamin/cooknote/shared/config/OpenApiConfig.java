package com.nikhilamin.cooknote.shared.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI document metadata, served at /v3/api-docs and browsable at /swagger-ui.html (FR-017). */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI cookNoteOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("CookNote API")
                        .version("v1")
                        .description("Local API for the CookNote recipe notebook."));
    }
}
