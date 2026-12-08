package com.ecommerce.payment_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentFailedEvent {

    private String eventId;

    private String eventType;

    private Long customerId;

    private String customerEmail;

    private Long orderId;

    private BigDecimal amount;

    private String message;

    private LocalDateTime createdAt;
}