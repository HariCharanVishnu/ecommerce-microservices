
package com.ecommerce.order_service.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI orderServiceOpenAPI() {

        return new OpenAPI()
                .info(new Info()
                        .title("E-Commerce Order Service API")
                        .description(
                                "REST APIs for order creation, retrieval, " +
                                        "customer order history, order tracking and cancellation."
                        )
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("E-Commerce Microservices Team")
                        )
                );
    }
}
