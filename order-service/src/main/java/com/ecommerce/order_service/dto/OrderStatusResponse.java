package com.ecommerce.order_service.dto;

public record OrderStatusResponse(
        Long orderId,
        String orderNumber,
        String status
) {
}