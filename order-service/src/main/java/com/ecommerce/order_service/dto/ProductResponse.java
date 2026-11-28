package com.ecommerce.order_service.client.dto;

import java.math.BigDecimal;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String description,
        BigDecimal price,
        String category,
        boolean active,
        String brand
) {
}