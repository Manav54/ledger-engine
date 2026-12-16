package com.manav.ledger.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI ledgerOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Fintech Ledger & Transfer Engine API")
                        .description("Double-entry ledger with deadlock-free pessimistic locking, strict SHA-256 idempotency, and Transactional Outbox Kafka publishing.")
                        .version("v1.0.0")
                        .contact(new Contact()
                                .name("Manav Kumar")
                                .url("https://github.com/Manav54")));
    }
}
