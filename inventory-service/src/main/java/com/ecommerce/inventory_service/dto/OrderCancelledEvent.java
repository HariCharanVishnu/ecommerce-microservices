package com.ecommerce.inventory_service.dto;

import lombok.Data;

import java.util.List;

@Data
public class OrderCancelledEvent {

    private String eventId;
    private String eventType;

    private Long orderId;
    private String orderNumber;
    private Long customerId;
    private String customerEmail;

    private List<CancelledOrderItem> items;

    private String createdAt;

    @Data
    public static class CancelledOrderItem {
        private Long productId;
        private Integer quantity;
    }
}