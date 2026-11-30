package com.ecommerce.payment_service.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentSummaryResponse(
        Long id,
        String paymentNumber,
        Long orderId,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        String status,
        LocalDateTime createdAt
) {}