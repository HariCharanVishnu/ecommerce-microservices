
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.client.OrderFeignClient;
import com.ecommerce.payment_service.dto.request.VerifyPaymentRequest;
import com.ecommerce.payment_service.dto.response.PaymentResponse;
import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.entity.Payment;
import com.ecommerce.payment_service.entity.RazorpayWebhookEvent;
import com.ecommerce.payment_service.enums.OutboxStatus;
import com.ecommerce.payment_service.enums.PaymentMethod;
import com.ecommerce.payment_service.enums.PaymentStatus;
import com.ecommerce.payment_service.exception.BusinessException;
import com.ecommerce.payment_service.repository.OrderConfirmationOutboxRepository;
import com.ecommerce.payment_service.repository.PaymentNotificationOutboxRepository;
import com.ecommerce.payment_service.repository.PaymentRepository;
import com.ecommerce.payment_service.repository.RazorpayWebhookEventRepository;

import com.razorpay.RazorpayClient;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.util.ReflectionTestUtils;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final String WEBHOOK_SECRET = "test_webhook_secret";

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderFeignClient orderFeignClient;

    @Mock
    private RazorpayClient razorpayClient;

    @Mock
    private OrderConfirmationOutboxRepository outboxRepository;

    @Mock
    private RazorpayWebhookEventRepository webhookEventRepository;

    @InjectMocks
    private PaymentService paymentService;

    @Mock
    private PaymentNotificationOutboxRepository paymentNotificationOutboxRepository;



    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(
                paymentService,
                "razorpayWebhookSecret",
                WEBHOOK_SECRET
        );

        ReflectionTestUtils.setField(
                paymentService,
                "paymentNotificationOutboxRepository",
                paymentNotificationOutboxRepository
        );
    }

    // =========================================================
    // 1. EXISTING PAYMENT VERIFICATION TESTS
    // =========================================================

    @Test
    void shouldReturnExistingSuccessfulPaymentWhenVerifiedAgain() {

        Payment payment = Payment.builder()
                .id(1L)
                .paymentNumber("PAY-TEST-001")
                .orderId(101L)
                .customerId(1L)
                .amount(new BigDecimal("65000.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.UPI)
                .status(PaymentStatus.SUCCESS)
                .gatewayName("RAZORPAY")
                .gatewayOrderId("order_test_123")
                .gatewayTransactionId("pay_test_123")
                .build();

        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "order_test_123",
                "pay_test_123",
                "dummy_signature"
        );

        when(paymentRepository.findByGatewayOrderIdForUpdate(
                "order_test_123"
        )).thenReturn(Optional.of(payment));

        PaymentResponse response =
                paymentService.verifyRazorpayPayment(request);

        assertNotNull(response);

        verify(paymentRepository)
                .findByGatewayOrderIdForUpdate("order_test_123");

        verifyNoInteractions(razorpayClient, outboxRepository);
    }

    @Test
    void shouldRejectDifferentTransactionForAlreadySuccessfulPayment() {

        Payment payment = Payment.builder()
                .id(1L)
                .paymentNumber("PAY-TEST-001")
                .orderId(101L)
                .customerId(1L)
                .amount(new BigDecimal("65000.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.UPI)
                .status(PaymentStatus.SUCCESS)
                .gatewayName("RAZORPAY")
                .gatewayOrderId("order_test_123")
                .gatewayTransactionId("pay_original_123")
                .build();

        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "order_test_123",
                "pay_different_456",
                "dummy_signature"
        );

        when(paymentRepository.findByGatewayOrderIdForUpdate(
                "order_test_123"
        )).thenReturn(Optional.of(payment));

        assertThrows(
                BusinessException.class,
                () -> paymentService.verifyRazorpayPayment(request)
        );

        verify(paymentRepository)
                .findByGatewayOrderIdForUpdate("order_test_123");

        verifyNoInteractions(razorpayClient, outboxRepository);
    }

    // =========================================================
    // 2. WEBHOOK SIGNATURE TESTS
    // =========================================================

    @Test
    void shouldAcceptWebhookWithValidSignature() throws Exception {

        String payload = """
                {"event":"payment.captured"}
                """;

        String signature = generateSignature(payload);

        // Return 0 to simulate an already-recorded event.
        // This tests signature acceptance without requiring a payment.
        when(webhookEventRepository.insertIfAbsent(
                "event_test_001",
                "payment.captured"
        )).thenReturn(0);

        assertDoesNotThrow(() ->
                paymentService.handleRazorpayWebhook(
                        payload,
                        signature,
                        "event_test_001"
                )
        );

        verify(webhookEventRepository)
                .insertIfAbsent("event_test_001", "payment.captured");
    }

    @Test
    void shouldRejectWebhookWithInvalidSignature() {

        String payload = """
                {"event":"payment.captured"}
                """;

        assertThrows(
                BusinessException.class,
                () -> paymentService.handleRazorpayWebhook(
                        payload,
                        "invalid_signature",
                        "event_test_002"
                )
        );

        verifyNoInteractions(webhookEventRepository);
    }

    @Test
    void shouldRejectWebhookWithTamperedPayload() throws Exception {

        String originalPayload = """
                {"event":"payment.captured"}
                """;

        String signature = generateSignature(originalPayload);

        String tamperedPayload = """
                {"event":"payment.failed"}
                """;

        assertThrows(
                BusinessException.class,
                () -> paymentService.handleRazorpayWebhook(
                        tamperedPayload,
                        signature,
                        "event_test_003"
                )
        );

        verifyNoInteractions(webhookEventRepository);
    }

    @Test
    void shouldRejectWebhookWithMissingSignature() {

        String payload = """
                {"event":"payment.captured"}
                """;

        assertThrows(
                BusinessException.class,
                () -> paymentService.handleRazorpayWebhook(
                        payload,
                        "",
                        "event_test_004"
                )
        );

        verifyNoInteractions(webhookEventRepository);
    }

    // =========================================================
    // 3. PAYMENT CAPTURED WEBHOOK TEST
    // =========================================================

    @Test
    void shouldMarkPaymentSuccessfulAndCreateOutboxWhenPaymentCaptured()
            throws Exception {

        String payload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_test_123",
                        "order_id": "order_test_123",
                        "amount": 6500000,
                        "currency": "INR",
                        "status": "captured"
                      }
                    }
                  }
                }
                """;

        String signature = generateSignature(payload);

        Payment payment = createProcessingPayment();

        RazorpayWebhookEvent event = createWebhookEvent(
                "event_test_005",
                "payment.captured"
        );

        when(webhookEventRepository.insertIfAbsent(
                "event_test_005",
                "payment.captured"
        )).thenReturn(1);

        when(paymentRepository.findByGatewayOrderIdForUpdate(
                "order_test_123"
        )).thenReturn(Optional.of(payment));

        when(webhookEventRepository.findById(
                "event_test_005"
        )).thenReturn(Optional.of(event));

        paymentService.handleRazorpayWebhook(
                payload,
                signature,
                "event_test_005"
        );

        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());

        assertEquals(
                "pay_test_123",
                payment.getGatewayTransactionId()
        );

        verify(paymentRepository).save(payment);

        verify(outboxRepository).save(
                argThat(outbox ->
                        outbox.getPaymentId().equals(1L)
                                && outbox.getOrderId().equals(101L)
                                && outbox.getEventType().equals(
                                "ORDER_CONFIRMATION"
                        )
                                && outbox.getStatus() == OutboxStatus.PENDING
                )
        );

        assertNotNull(event.getProcessedAt());

        verify(webhookEventRepository).save(event);
    }

    // =========================================================
    // 4. PAYMENT FAILED WEBHOOK TEST
    // =========================================================

    @Test
    void shouldMarkPaymentFailedWhenPaymentFailedEventReceived()
            throws Exception {

        String payload = """
                {
                  "event": "payment.failed",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_failed_123",
                        "order_id": "order_test_123",
                        "amount": 6500000,
                        "currency": "INR",
                        "status": "failed",
                        "error_description": "Payment declined"
                      }
                    }
                  }
                }
                """;

        String signature = generateSignature(payload);

        Payment payment = createProcessingPayment();

        RazorpayWebhookEvent event = createWebhookEvent(
                "event_test_006",
                "payment.failed"
        );

        when(webhookEventRepository.insertIfAbsent(
                "event_test_006",
                "payment.failed"
        )).thenReturn(1);

        when(paymentRepository.findByGatewayOrderIdForUpdate(
                "order_test_123"
        )).thenReturn(Optional.of(payment));

        when(webhookEventRepository.findById(
                "event_test_006"
        )).thenReturn(Optional.of(event));

        paymentService.handleRazorpayWebhook(
                payload,
                signature,
                "event_test_006"
        );

        assertEquals(PaymentStatus.FAILED, payment.getStatus());

        assertEquals(
                "pay_failed_123",
                payment.getGatewayTransactionId()
        );

        assertEquals(
                "Payment declined",
                payment.getFailureReason()
        );

        verify(paymentRepository).save(payment);

        verifyNoInteractions(outboxRepository);

        verify(paymentNotificationOutboxRepository).save(
                argThat(notification ->
                        notification.getPaymentId().equals(1L)
                                && notification.getOrderId().equals(101L)
                                && notification.getCustomerId().equals(1L)
                                && notification.getEventType().equals("PAYMENT_FAILED")
                                && notification.getStatus().equals("PENDING")
                                && notification.getFailureReason().equals("Payment declined")
                )
        );

        assertNotNull(event.getProcessedAt());

        verify(webhookEventRepository).save(event);
    }

    // =========================================================
    // 5. DUPLICATE WEBHOOK TEST
    // =========================================================

    @Test
    void shouldIgnoreDuplicateWebhookEvent() throws Exception {

        String payload = """
                {"event":"payment.captured"}
                """;

        String signature = generateSignature(payload);

        when(webhookEventRepository.insertIfAbsent(
                "event_duplicate_001",
                "payment.captured"
        )).thenReturn(0);

        assertDoesNotThrow(() ->
                paymentService.handleRazorpayWebhook(
                        payload,
                        signature,
                        "event_duplicate_001"
                )
        );

        verify(webhookEventRepository).insertIfAbsent(
                "event_duplicate_001",
                "payment.captured"
        );

        verifyNoInteractions(paymentRepository, outboxRepository);
    }

    // =========================================================
    // 6. LATE FAILURE WEBHOOK TEST
    // =========================================================

    @Test
    void shouldNotDowngradeSuccessfulPaymentWhenLateFailureArrives()
            throws Exception {

        String payload = """
                {
                  "event": "payment.failed",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_test_123",
                        "order_id": "order_test_123",
                        "amount": 6500000,
                        "currency": "INR",
                        "status": "failed"
                      }
                    }
                  }
                }
                """;

        String signature = generateSignature(payload);

        Payment payment = Payment.builder()
                .id(1L)
                .paymentNumber("PAY-TEST-001")
                .orderId(101L)
                .customerId(1L)
                .amount(new BigDecimal("65000.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.UPI)
                .status(PaymentStatus.SUCCESS)
                .gatewayName("RAZORPAY")
                .gatewayOrderId("order_test_123")
                .gatewayTransactionId("pay_test_123")
                .build();

        RazorpayWebhookEvent event = createWebhookEvent(
                "event_late_failure",
                "payment.failed"
        );

        when(webhookEventRepository.insertIfAbsent(
                "event_late_failure",
                "payment.failed"
        )).thenReturn(1);

        when(paymentRepository.findByGatewayOrderIdForUpdate(
                "order_test_123"
        )).thenReturn(Optional.of(payment));

        when(webhookEventRepository.findById(
                "event_late_failure"
        )).thenReturn(Optional.of(event));

        paymentService.handleRazorpayWebhook(
                payload,
                signature,
                "event_late_failure"
        );

        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());

        verify(paymentRepository, never()).save(any(Payment.class));

        verifyNoInteractions(outboxRepository);

        assertNotNull(event.getProcessedAt());

        verify(webhookEventRepository).save(event);
    }

    // =========================================================
    // 7. TEST HELPERS
    // =========================================================

    private Payment createProcessingPayment() {

        return Payment.builder()
                .id(1L)
                .paymentNumber("PAY-TEST-001")
                .orderId(101L)
                .customerId(1L)
                .amount(new BigDecimal("65000.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.UPI)
                .status(PaymentStatus.PROCESSING)
                .gatewayName("RAZORPAY")
                .gatewayOrderId("order_test_123")
                .build();
    }

    private RazorpayWebhookEvent createWebhookEvent(
            String eventId,
            String eventType
    ) {
        return RazorpayWebhookEvent.builder()
                .eventId(eventId)
                .eventType(eventType)
                .build();
    }

    private String generateSignature(String payload) throws Exception {

        Mac mac = Mac.getInstance("HmacSHA256");

        SecretKeySpec secretKey = new SecretKeySpec(
                WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );

        mac.init(secretKey);

        byte[] hash = mac.doFinal(
                payload.getBytes(StandardCharsets.UTF_8)
        );

        return HexFormat.of().formatHex(hash);
    }
}
