package com.ecommerce.payment_service.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(
        Long id,
        String orderNumber,
        Long customerId,
        BigDecimal totalAmount,
        String status,
        List<OrderItemResponse> items,
        LocalDateTime createdAt
) {

    public record OrderItemResponse(
            Long productId,
            String productName,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal subtotal
    ) {}
}