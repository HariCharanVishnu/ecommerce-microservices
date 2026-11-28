package com.ecommerce.order_service.dto;

import com.ecommerce.order_service.entity.Order;
import com.ecommerce.order_service.entity.OrderItem;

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

    public static OrderResponse fromEntity(Order order) {

        List<OrderItemResponse> itemResponses =
                order.getItems().stream()
                        .map(OrderResponse::mapItem)
                        .toList();

        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getCustomerId(),
                order.getTotalAmount(),
                order.getStatus().name(),
                itemResponses,
                order.getCreatedAt()
        );
    }

    private static OrderItemResponse mapItem(OrderItem item) {

        return new OrderItemResponse(
                item.getProductId(),
                item.getProductName(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getSubtotal()
        );
    }
}