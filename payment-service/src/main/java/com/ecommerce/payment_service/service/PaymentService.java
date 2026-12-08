package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.client.OrderFeignClient;
import com.ecommerce.payment_service.client.dto.OrderResponse;
import com.ecommerce.payment_service.dto.RazorpayOrderResponse;
import com.ecommerce.payment_service.dto.request.CreatePaymentRequest;
import com.ecommerce.payment_service.dto.request.VerifyPaymentRequest;
import com.ecommerce.payment_service.dto.response.PaymentResponse;
import com.ecommerce.payment_service.dto.response.PaymentStatusResponse;
import com.ecommerce.payment_service.dto.response.PaymentSummaryResponse;
import com.ecommerce.payment_service.entity.Payment;
import com.ecommerce.payment_service.entity.PaymentNotificationOutbox;
import com.ecommerce.payment_service.enums.PaymentStatus;
import com.ecommerce.payment_service.exception.BusinessException;
import com.ecommerce.payment_service.exception.ResourceNotFoundException;
import com.ecommerce.payment_service.repository.PaymentRepository;
import com.ecommerce.payment_service.entity.RazorpayWebhookEvent;
import com.ecommerce.payment_service.repository.RazorpayWebhookEventRepository;

import java.time.LocalDateTime;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.enums.OutboxStatus;
import com.ecommerce.payment_service.repository.OrderConfirmationOutboxRepository;
import com.ecommerce.payment_service.repository.PaymentNotificationOutboxRepository;
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderFeignClient orderFeignClient;
    private final RazorpayClient razorpayClient;
    private final OrderConfirmationOutboxRepository outboxRepository;
    private final RazorpayWebhookEventRepository webhookEventRepository;
    private final PaymentNotificationOutboxRepository paymentNotificationOutboxRepository;

    @Value("${razorpay.key.id}")
    private String razorpayKeyId;

    @Value("${razorpay.key.secret}")
    private String razorpayKeySecret;

    @Value("${razorpay.webhook.secret}")
    private String razorpayWebhookSecret;

    // =========================================================
    // 1. CREATE RAZORPAY ORDER
    // =========================================================

    @Transactional
    public RazorpayOrderResponse createRazorpayOrder(
            CreatePaymentRequest request) {

        // 1. Check idempotency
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

            if (existing.getGatewayOrderId() == null) {
                throw new BusinessException(
                        "This idempotency key belongs to a payment that was not created through Razorpay"
                );
            }

            return new RazorpayOrderResponse(
                    existing.getId(),
                    existing.getPaymentNumber(),
                    existing.getGatewayOrderId(),
                    razorpayKeyId,
                    existing.getAmount().movePointRight(2).longValueExact(),
                    existing.getCurrency(),
                    existing.getStatus().name()
            );
        }

        // 2. Retrieve order from Order Service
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

        // 5. Get amount from Order Service
        BigDecimal amount = order.totalAmount();

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(
                    "Order amount must be greater than zero"
            );
        }

        long amountInPaise;

        try {
            amountInPaise = amount
                    .movePointRight(2)
                    .longValueExact();

        } catch (ArithmeticException ex) {
            throw new BusinessException(
                    "Order amount cannot be converted into paise"
            );
        }

        // 6. Generate payment number
        String paymentNumber = "PAY-" + UUID.randomUUID();

        // 7. Create Razorpay order
        try {

            JSONObject options = new JSONObject();

            options.put("amount", amountInPaise);
            options.put("currency", "INR");
            options.put("receipt", paymentNumber);

            JSONObject notes = new JSONObject();
            notes.put("orderId", order.id().toString());
            notes.put("customerId", order.customerId().toString());

            options.put("notes", notes);

            Order razorpayOrder = razorpayClient.orders.create(options);

            String razorpayOrderId = razorpayOrder.get("id");

            // 8. Save payment as PROCESSING
            Payment payment = Payment.builder()
                    .paymentNumber(paymentNumber)
                    .orderId(order.id())
                    .customerId(order.customerId())
                    .amount(amount)
                    .currency("INR")
                    .paymentMethod(request.paymentMethod())
                    .status(PaymentStatus.PROCESSING)
                    .gatewayName("RAZORPAY")
                    .gatewayOrderId(razorpayOrderId)
                    .idempotencyKey(request.idempotencyKey())
                    .build();

            Payment savedPayment = paymentRepository.saveAndFlush(payment);

            // 9. Return details required by frontend
            return new RazorpayOrderResponse(
                    savedPayment.getId(),
                    savedPayment.getPaymentNumber(),
                    razorpayOrderId,
                    razorpayKeyId,
                    amountInPaise,
                    "INR",
                    savedPayment.getStatus().name()
            );

        } catch (RazorpayException ex) {

            log.error(
                    "Razorpay order creation failed for order {}",
                    order.id(),
                    ex
            );

            throw new BusinessException(
                    "Unable to create Razorpay payment order"
            );
        }
    }

    // =========================================================
    // 2. VERIFY RAZORPAY PAYMENT
    // =========================================================

    @Transactional
    public PaymentResponse verifyRazorpayPayment(
            VerifyPaymentRequest request) {

        // 1. Find payment using Razorpay order ID
        Payment payment = paymentRepository
                .findByGatewayOrderIdForUpdate(request.razorpayOrderId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found for Razorpay order: "
                                + request.razorpayOrderId()
                ));

        // 2. Check whether payment is already successful
        if (payment.getStatus() == PaymentStatus.SUCCESS) {

            if (request.razorpayPaymentId()
                    .equals(payment.getGatewayTransactionId())) {

                return PaymentResponse.fromEntity(payment);
            }

            throw new BusinessException(
                    "Payment has already been completed with a different transaction"
            );
        }

        // 3. Only PROCESSING payments can be verified
        if (payment.getStatus() != PaymentStatus.PROCESSING) {
            throw new BusinessException(
                    "Payment cannot be verified. Current status: "
                            + payment.getStatus()
            );
        }

        // 4. Verify Razorpay HMAC signature
        String payload = request.razorpayOrderId()
                + "|" + request.razorpayPaymentId();

        try {

            Mac mac = Mac.getInstance("HmacSHA256");

            SecretKeySpec secretKey = new SecretKeySpec(
                    razorpayKeySecret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            );

            mac.init(secretKey);

            byte[] expectedSignature = mac.doFinal(
                    payload.getBytes(StandardCharsets.UTF_8)
            );

            StringBuilder expectedSignatureHex = new StringBuilder();

            for (byte b : expectedSignature) {
                expectedSignatureHex.append(
                        String.format("%02x", b & 0xff)
                );
            }

            // 5. Compare signatures safely
            boolean validSignature = MessageDigest.isEqual(
                    expectedSignatureHex.toString()
                            .getBytes(StandardCharsets.UTF_8),
                    request.razorpaySignature()
                            .getBytes(StandardCharsets.UTF_8)
            );

            if (!validSignature) {
                throw new BusinessException(
                        "Invalid Razorpay payment signature"
                );
            }

        } catch (BusinessException ex) {

            throw ex;

        } catch (Exception ex) {

            log.error("Razorpay signature verification failed", ex);

            throw new BusinessException(
                    "Unable to verify Razorpay payment signature"
            );
        }

        // 6. Fetch payment directly from Razorpay
        com.razorpay.Payment razorpayPayment;

        try {

            razorpayPayment = razorpayClient.payments.fetch(
                    request.razorpayPaymentId()
            );

        } catch (RazorpayException ex) {

            log.error(
                    "Unable to fetch Razorpay payment {}",
                    request.razorpayPaymentId(),
                    ex
            );

            throw new BusinessException(
                    "Unable to fetch payment details from Razorpay"
            );
        }

        // 7. Validate Razorpay order ID
        String gatewayOrderId = String.valueOf(
                razorpayPayment.get("order_id")
        );

        if (!payment.getGatewayOrderId().equals(gatewayOrderId)) {
            throw new BusinessException(
                    "Payment order ID mismatch"
            );
        }

        // 8. Validate payment amount
        try {

            long gatewayAmount = Long.parseLong(
                    String.valueOf(razorpayPayment.get("amount"))
            );

            long expectedAmount = payment.getAmount()
                    .movePointRight(2)
                    .longValueExact();

            if (gatewayAmount != expectedAmount) {
                throw new BusinessException(
                        "Payment amount mismatch"
                );
            }

        } catch (ArithmeticException | NumberFormatException ex) {

            throw new BusinessException(
                    "Unable to validate Razorpay payment amount"
            );
        }

        // 9. Validate currency
        String currency = String.valueOf(
                razorpayPayment.get("currency")
        );

        if (!payment.getCurrency().equals(currency)) {
            throw new BusinessException(
                    "Payment currency mismatch"
            );
        }

        // 10. Validate captured payment status
        String gatewayStatus = String.valueOf(
                razorpayPayment.get("status")
        );

        if (!"captured".equals(gatewayStatus)) {
            throw new BusinessException(
                    "Payment has not been captured yet. Current status: "
                            + gatewayStatus
            );
        }

        // 11. Store Razorpay transaction ID
        payment.setGatewayTransactionId(
                request.razorpayPaymentId()
        );

        // 12. Mark payment as SUCCESS
        payment.setStatus(PaymentStatus.SUCCESS);

        Payment savedPayment = paymentRepository.save(payment);

        // 13. Create Outbox event
        OrderConfirmationOutbox outboxEvent =
                OrderConfirmationOutbox.builder()
                        .paymentId(savedPayment.getId())
                        .orderId(savedPayment.getOrderId())
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PENDING)
                        .retryCount(0)
                        .build();

        outboxRepository.save(outboxEvent);

        log.info(
                "Payment successful. Order confirmation event created for order {}",
                savedPayment.getOrderId()
        );

        // 14. Return successful payment response
        return PaymentResponse.fromEntity(savedPayment);

    }

    // =========================================================
    // 3. MOCK PAYMENT (EXISTING FUNCTIONALITY)
    // =========================================================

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

        // 8. Mark payment as successful
        payment.setStatus(PaymentStatus.SUCCESS);

        Payment savedPayment = paymentRepository.save(payment);

        // 9. Create Outbox event in the same database transaction
        OrderConfirmationOutbox outboxEvent =
                OrderConfirmationOutbox.builder()
                        .paymentId(savedPayment.getId())
                        .orderId(savedPayment.getOrderId())
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PENDING)
                        .retryCount(0)
                        .build();

        outboxRepository.save(outboxEvent);

        log.info(
                "Mock payment successful. Order confirmation event created for order {}",
                savedPayment.getOrderId()
        );

        // 10. Return successful payment response
        return PaymentResponse.fromEntity(savedPayment);

    }

    // =========================================================
    // 4. GET PAYMENT BY ID
    // =========================================================

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(Long paymentId) {

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found with ID: " + paymentId
                ));

        return PaymentResponse.fromEntity(payment);
    }

    // =========================================================
    // 5. GET PAYMENT BY NUMBER
    // =========================================================

    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByNumber(String paymentNumber) {

        Payment payment = paymentRepository.findByPaymentNumber(paymentNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found with number: " + paymentNumber
                ));

        return PaymentResponse.fromEntity(payment);
    }

    // =========================================================
    // 6. GET PAYMENTS BY ORDER ID
    // =========================================================

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPaymentsByOrderId(Long orderId) {

        return paymentRepository
                .findByOrderIdOrderByCreatedAtDesc(orderId)
                .stream()
                .map(PaymentResponse::fromEntity)
                .toList();
    }

    // =========================================================
    // 7. GET PAYMENTS BY CUSTOMER ID
    // =========================================================

    @Transactional(readOnly = true)
    public List<PaymentSummaryResponse> getPaymentsByCustomerId(
            Long customerId) {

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

    // =========================================================
    // 8. GET PAYMENT STATUS
    // =========================================================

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



    @Transactional
    public void handleRazorpayWebhook(
            String payload,
            String signature,
            String eventId
    ) {
        // 1. Validate request
        if (payload == null || payload.isBlank()
                || signature == null || signature.isBlank()
                || eventId == null || eventId.isBlank()) {
            throw new BusinessException("Invalid webhook request");
        }

        // 2. Verify Razorpay signature
        if (!verifyWebhookSignature(payload, signature)) {
            throw new BusinessException("Invalid Razorpay webhook signature");
        }

        // 3. Parse webhook payload
        JSONObject root;

        try {
            root = new JSONObject(payload);
        } catch (Exception ex) {
            throw new BusinessException("Invalid webhook JSON payload");
        }

        String eventType = root.optString("event", "");

        log.info("Received Razorpay webhook event: {}", eventType);

        // 4. Prevent duplicate webhook processing
        int inserted = webhookEventRepository.insertIfAbsent(
                eventId,
                eventType
        );

        if (inserted == 0) {
            log.info("Duplicate Razorpay webhook ignored: {}", eventId);
            return;
        }

        // 5. Ignore unsupported events
        if (!"payment.captured".equals(eventType)
                && !"payment.failed".equals(eventType)) {

            markWebhookProcessed(eventId);

            log.info("Unsupported Razorpay event acknowledged: {}", eventType);
            return;
        }

        // 6. Extract payment details
        JSONObject paymentEntity;

        try {
            paymentEntity = root.getJSONObject("payload")
                    .getJSONObject("payment")
                    .getJSONObject("entity");
        } catch (Exception ex) {
            throw new BusinessException(
                    "Invalid Razorpay payment webhook structure"
            );
        }

        String razorpayPaymentId = paymentEntity.optString("id", "");
        String razorpayOrderId = paymentEntity.optString("order_id", "");
        String gatewayStatus = paymentEntity.optString("status", "");
        String currency = paymentEntity.optString("currency", "");

        if (razorpayPaymentId.isBlank()
                || razorpayOrderId.isBlank()
                || currency.isBlank()
                || !paymentEntity.has("amount")) {
            throw new BusinessException(
                    "Required payment details are missing from webhook"
            );
        }

        long gatewayAmount;

        try {
            gatewayAmount = paymentEntity.getLong("amount");
        } catch (Exception ex) {
            throw new BusinessException("Invalid payment amount in webhook");
        }

        // 7. Lock payment row
        Payment payment = paymentRepository
                .findByGatewayOrderIdForUpdate(razorpayOrderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found for Razorpay order: " + razorpayOrderId
                ));

        log.info(
                "Processing webhook. Payment ID: {}, Event: {}, Current status: {}",
                payment.getId(),
                eventType,
                payment.getStatus()
        );

        // 8. Validate amount
        long expectedAmount;

        try {
            expectedAmount = payment.getAmount()
                    .movePointRight(2)
                    .longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException("Invalid stored payment amount");
        }

        if (gatewayAmount != expectedAmount) {
            throw new BusinessException("Webhook payment amount mismatch");
        }

        // 9. Validate currency
        if (!payment.getCurrency().equals(currency)) {
            throw new BusinessException("Webhook payment currency mismatch");
        }

        // 10. Process captured payment
        if ("payment.captured".equals(eventType)) {

            if (!"captured".equals(gatewayStatus)) {
                throw new BusinessException(
                        "Razorpay payment is not in captured status"
                );
            }

            if (payment.getStatus() == PaymentStatus.SUCCESS) {
                log.info(
                        "Payment {} is already successful. Ignoring duplicate capture.",
                        payment.getId()
                );

                markWebhookProcessed(eventId);
                return;
            }

            if (payment.getStatus() != PaymentStatus.PROCESSING) {
                log.warn(
                        "Captured event ignored for payment {} with status {}",
                        payment.getId(),
                        payment.getStatus()
                );

                markWebhookProcessed(eventId);
                return;
            }

            payment.setGatewayTransactionId(razorpayPaymentId);
            payment.setStatus(PaymentStatus.SUCCESS);

            paymentRepository.saveAndFlush(payment);

            // Create order confirmation outbox event
            OrderConfirmationOutbox outboxEvent =
                    OrderConfirmationOutbox.builder()
                            .paymentId(payment.getId())
                            .orderId(payment.getOrderId())
                            .eventType("ORDER_CONFIRMATION")
                            .status(OutboxStatus.PENDING)
                            .retryCount(0)
                            .build();

            outboxRepository.save(outboxEvent);

            log.info(
                    "Payment {} marked SUCCESS. Confirmation outbox created.",
                    payment.getId()
            );
        }

        // 11. Process failed payment
        else if ("payment.failed".equals(eventType)) {

            if (payment.getStatus() == PaymentStatus.SUCCESS) {
                log.warn(
                        "Ignoring late payment.failed event for successful payment {}",
                        payment.getId()
                );

                markWebhookProcessed(eventId);
                return;
            }

            // Avoid duplicate failure notifications
            if (payment.getStatus() == PaymentStatus.FAILED) {
                log.info(
                        "Payment {} is already FAILED. Skipping duplicate notification.",
                        payment.getId()
                );

                markWebhookProcessed(eventId);
                return;
            }

            if (payment.getStatus() != PaymentStatus.PROCESSING) {
                log.warn(
                        "Failure event ignored for payment {} with status {}",
                        payment.getId(),
                        payment.getStatus()
                );

                markWebhookProcessed(eventId);
                return;
            }

            // Update payment
            payment.setStatus(PaymentStatus.FAILED);
            payment.setGatewayTransactionId(razorpayPaymentId);

            String failureReason = paymentEntity.optString(
                    "error_description",
                    "Payment failed at Razorpay"
            );

            payment.setFailureReason(failureReason);

            paymentRepository.saveAndFlush(payment);

            log.info(
                    "Payment {} successfully updated to FAILED",
                    payment.getId()
            );

            // Extract email from Razorpay payload if available
            String customerEmail = paymentEntity.has("email")
                    ? paymentEntity.optString("email", null)
                    : null;

            // Create PAYMENT_FAILED notification outbox event
            PaymentNotificationOutbox notificationEvent =
                    PaymentNotificationOutbox.builder()
                            .paymentId(payment.getId())
                            .orderId(payment.getOrderId())
                            .customerId(payment.getCustomerId())
                            .customerEmail(customerEmail)
                            .amount(payment.getAmount())
                            .failureReason(failureReason)
                            .eventType("PAYMENT_FAILED")
                            .status(OutboxStatus.PENDING.name())
                            .retryCount(0)
                            .build();

            paymentNotificationOutboxRepository.save(notificationEvent);

            log.info(
                    "PAYMENT_FAILED notification outbox created for payment {}, order {}",
                    payment.getId(),
                    payment.getOrderId()
            );
        }

        // 12. Mark webhook as processed
        markWebhookProcessed(eventId);

        log.info(
                "Razorpay webhook {} processed successfully. Event: {}",
                eventId,
                eventType
        );
    }


    private void markWebhookProcessed(String eventId) {

        RazorpayWebhookEvent webhookEvent =
                webhookEventRepository.findById(eventId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Webhook event not found: " + eventId
                        ));

        webhookEvent.setProcessedAt(LocalDateTime.now());

        webhookEventRepository.save(webhookEvent);
    }


    private boolean verifyWebhookSignature(String payload, String signature) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            SecretKeySpec secretKey = new SecretKeySpec(
                    razorpayWebhookSecret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            );

            mac.init(secretKey);

            byte[] hash = mac.doFinal(
                    payload.getBytes(StandardCharsets.UTF_8)
            );

            String expectedSignature = HexFormat.of().formatHex(hash);

            return MessageDigest.isEqual(
                    expectedSignature.getBytes(StandardCharsets.US_ASCII),
                    signature.trim().getBytes(StandardCharsets.US_ASCII)
            );

        } catch (Exception exception) {
            log.error("Webhook signature verification failed", exception);
            return false;
        }
    }
}
