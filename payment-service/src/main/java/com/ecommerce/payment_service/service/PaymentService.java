
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.client.OrderFeignClient;
import com.ecommerce.payment_service.client.dto.OrderResponse;
import com.ecommerce.payment_service.dto.request.CreatePaymentRequest;
import com.ecommerce.payment_service.dto.response.PaymentResponse;
import com.ecommerce.payment_service.dto.response.PaymentStatusResponse;
import com.ecommerce.payment_service.dto.response.PaymentSummaryResponse;
import com.ecommerce.payment_service.entity.Payment;
import com.ecommerce.payment_service.enums.PaymentStatus;
import com.ecommerce.payment_service.exception.BusinessException;
import com.ecommerce.payment_service.exception.ResourceNotFoundException;
import com.ecommerce.payment_service.repository.PaymentRepository;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderFeignClient orderFeignClient;

    @Transactional
    public PaymentResponse createPayment(CreatePaymentRequest request) {

        // 1. Check for an existing idempotency key
        var existingPayment = paymentRepository
                .findByIdempotencyKey(request.idempotencyKey());

        if (existingPayment.isPresent()) {
            Payment existing = existingPayment.get();

            if (!existing.getOrderId().equals(request.orderId())
                    || !existing.getCustomerId().equals(request.customerId())
                    || existing.getPaymentMethod() != request.paymentMethod()) {
                throw new BusinessException(
                        "Idempotency key has already been used for a different payment request"
                );
            }

            return PaymentResponse.fromEntity(existing);
        }

        // 2. Retrieve order details from Order Service
        OrderResponse order;

        try {
            order = orderFeignClient.getOrderById(request.orderId());
        } catch (FeignException.NotFound ex) {
            throw new ResourceNotFoundException(
                    "Order not found with ID: " + request.orderId()
            );
        } catch (FeignException ex) {
            throw new BusinessException(
                    "Unable to retrieve order details from Order Service"
            );
        }

        // 3. Validate customer ownership
        if (!order.customerId().equals(request.customerId())) {
            throw new BusinessException(
                    "Customer ID does not match the order"
            );
        }

        // 4. Validate order status
        if (!"INVENTORY_RESERVED".equals(order.status())
                && !"PAYMENT_PENDING".equals(order.status())) {
            throw new BusinessException(
                    "Order is not eligible for payment. Current status: "
                            + order.status()
            );
        }

        // 5. Get the actual order amount
        BigDecimal amount = order.totalAmount();

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(
                    "Order amount must be greater than zero"
            );
        }

        // 6. Create payment record
        Payment payment = Payment.builder()
                .paymentNumber("PAY-" + UUID.randomUUID())
                .orderId(order.id())
                .customerId(order.customerId())
                .amount(amount)
                .currency("INR")
                .paymentMethod(request.paymentMethod())
                .status(PaymentStatus.PROCESSING)
                .gatewayName("MOCK")
                .idempotencyKey(request.idempotencyKey())
                .build();

        payment = paymentRepository.saveAndFlush(payment);

        // 7. Simulate successful payment processing
        payment.setGatewayTransactionId(
                "MOCK-" + UUID.randomUUID()
        );

        // 8. Confirm order after successful simulated payment
        try {

            orderFeignClient.confirmOrder(order.id());

        } catch (FeignException exception) {

            log.error(
                    "Order confirmation failed for order {}",
                    order.id(),
                    exception
            );

            throw new BusinessException(
                    "Payment processing succeeded, but order confirmation failed. "
                            + "Order ID: " + order.id()
            );
        }

        // 9. Mark payment as successful after order confirmation
        payment.setStatus(PaymentStatus.SUCCESS);

        Payment savedPayment = paymentRepository.save(payment);

        return PaymentResponse.fromEntity(savedPayment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(Long paymentId) {

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found with ID: " + paymentId
                ));

        return PaymentResponse.fromEntity(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByNumber(String paymentNumber) {

        Payment payment = paymentRepository.findByPaymentNumber(paymentNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found with number: " + paymentNumber
                ));

        return PaymentResponse.fromEntity(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPaymentsByOrderId(Long orderId) {

        return paymentRepository
                .findByOrderIdOrderByCreatedAtDesc(orderId)
                .stream()
                .map(PaymentResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentSummaryResponse> getPaymentsByCustomerId(Long customerId) {

        return paymentRepository
                .findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream()
                .map(payment -> new PaymentSummaryResponse(
                        payment.getId(),
                        payment.getPaymentNumber(),
                        payment.getOrderId(),
                        payment.getAmount(),
                        payment.getCurrency(),
                        payment.getPaymentMethod().name(),
                        payment.getStatus().name(),
                        payment.getCreatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getPaymentStatus(Long paymentId) {

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found with ID: " + paymentId
                ));

        return new PaymentStatusResponse(
                payment.getId(),
                payment.getPaymentNumber(),
                payment.getOrderId(),
                payment.getStatus().name()
        );
    }
}
