package com.ecommerce.order_service.client.dto;

public record ReserveStockRequest(
        Long orderId,
        Integer quantity
) {
}