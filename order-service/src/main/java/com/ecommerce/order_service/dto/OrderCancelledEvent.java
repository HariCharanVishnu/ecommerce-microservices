
package com.ecommerce.order_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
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
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CancelledOrderItem {

        private Long productId;
        private Integer quantity;
    }
}
