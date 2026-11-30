package com.ecommerce.payment_service.dto.response;

import com.ecommerce.payment_service.entity.Payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentResponse(
        Long id,
        String paymentNumber,
        Long orderId,
        Long customerId,
        BigDecimal amount,
        String currency,
        String paymentMethod,
        String status,
        String gatewayTransactionId,
        String failureReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static PaymentResponse fromEntity(Payment payment) {

        return new PaymentResponse(
                payment.getId(),
                payment.getPaymentNumber(),
                payment.getOrderId(),
                payment.getCustomerId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getPaymentMethod().name(),
                payment.getStatus().name(),
                payment.getGatewayTransactionId(),
                payment.getFailureReason(),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }
}