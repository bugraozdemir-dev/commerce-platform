package com.commerce.platform.shared;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OpenApiConfig {

    @Bean
    OpenAPI commerceOpenApi() {
        return new OpenAPI().info(new Info().title("Commerce Platform API").version("v1"));
    }
}
