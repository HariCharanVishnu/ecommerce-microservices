package com.ecommerce.payment_service.dto.response;

public record PaymentStatusResponse(
        Long paymentId,
        String paymentNumber,
        Long orderId,
        String status
) {}