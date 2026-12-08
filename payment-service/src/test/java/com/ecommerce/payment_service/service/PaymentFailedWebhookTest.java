
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.entity.Payment;
import com.ecommerce.payment_service.enums.PaymentMethod;
import com.ecommerce.payment_service.enums.PaymentStatus;
import com.ecommerce.payment_service.repository.PaymentRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class PaymentFailedWebhookTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${razorpay.webhook.secret}")
    private String webhookSecret;

    @Test
    void shouldProcessPaymentFailedWebhook() throws Exception {

        // 1. Generate unique test identifiers
        String uniqueId = UUID.randomUUID().toString();

        String gatewayOrderId = "order_test_" + uniqueId;
        String gatewayPaymentId = "pay_test_" + uniqueId;
        String paymentNumber = "PAY-TEST-" + uniqueId;
        String idempotencyKey = "IDEM-" + uniqueId;
        String eventId = "event-payment-failed-" + uniqueId;

        // 2. Create a payment in PROCESSING status
        Payment payment = Payment.builder()
                .paymentNumber(paymentNumber)
                .orderId(14L)
                .customerId(1L)
                .amount(new BigDecimal("100.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.RAZORPAY)
                .status(PaymentStatus.PROCESSING)
                .gatewayName("RAZORPAY")
                .gatewayOrderId(gatewayOrderId)
                .idempotencyKey(idempotencyKey)
                .build();

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        assertNotNull(savedPayment.getId());

        // 3. Construct webhook payload using the SAME identifiers
        String payload = """
                {
                  "event": "payment.failed",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "%s",
                        "order_id": "%s",
                        "status": "failed",
                        "amount": 10000,
                        "currency": "INR",
                        "email": "test@example.com",
                        "error_description": "Test payment failure"
                      }
                    }
                  }
                }
                """.formatted(gatewayPaymentId, gatewayOrderId);

        // 4. Generate Razorpay webhook signature
        String signature = generateSignature(payload);

        // 5. Process webhook
        assertDoesNotThrow(() ->
                paymentService.handleRazorpayWebhook(
                        payload,
                        signature,
                        eventId
                )
        );

        // 6. Verify payment status from database
        Payment updatedPayment = paymentRepository
                .findById(savedPayment.getId())
                .orElseThrow();

        assertEquals(
                PaymentStatus.FAILED,
                updatedPayment.getStatus()
        );

        assertEquals(
                gatewayPaymentId,
                updatedPayment.getGatewayTransactionId()
        );

        assertEquals(
                "Test payment failure",
                updatedPayment.getFailureReason()
        );

        // 7. Verify notification outbox event was created
        Integer outboxCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM payment_notification_outbox
                WHERE payment_id = ?
                  AND event_type = 'PAYMENT_FAILED'
                """,
                Integer.class,
                savedPayment.getId()
        );

        assertNotNull(outboxCount);

        assertEquals(
                1,
                outboxCount,
                "Exactly one PAYMENT_FAILED outbox event should exist"
        );

        // 8. Verify customer email was captured
        String customerEmail = jdbcTemplate.queryForObject(
                """
                SELECT customer_email
                FROM payment_notification_outbox
                WHERE payment_id = ?
                  AND event_type = 'PAYMENT_FAILED'
                """,
                String.class,
                savedPayment.getId()
        );

        assertEquals("test@example.com", customerEmail);

        System.out.println("Payment failed webhook test passed.");
        System.out.println("Payment ID: " + savedPayment.getId());
        System.out.println("Gateway Order ID: " + gatewayOrderId);
        System.out.println("Notification outbox event created.");
    }

    // Generate HMAC SHA256 signature
    private String generateSignature(String payload) throws Exception {

        Mac mac = Mac.getInstance("HmacSHA256");

        SecretKeySpec secretKey = new SecretKeySpec(
                webhookSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );

        mac.init(secretKey);

        byte[] hash = mac.doFinal(
                payload.getBytes(StandardCharsets.UTF_8)
        );

        return HexFormat.of().formatHex(hash);
    }
}
