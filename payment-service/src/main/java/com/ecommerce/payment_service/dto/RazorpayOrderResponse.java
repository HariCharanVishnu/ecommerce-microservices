package com.ecommerce.payment_service.dto;

public record RazorpayOrderResponse(
        Long paymentId,
        String paymentNumber,
        String razorpayOrderId,
        String razorpayKeyId,
        Long amount,
        String currency,
        String status
) {
}