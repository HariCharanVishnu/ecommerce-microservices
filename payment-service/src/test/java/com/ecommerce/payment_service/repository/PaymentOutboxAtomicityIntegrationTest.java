
package com.ecommerce.payment_service.repository;

import com.ecommerce.payment_service.entity.Payment;
import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.enums.OutboxStatus;
import com.ecommerce.payment_service.enums.PaymentMethod;
import com.ecommerce.payment_service.enums.PaymentStatus;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.ecommerce.payment_service.entity.RazorpayWebhookEvent;
import com.ecommerce.payment_service.repository.RazorpayWebhookEventRepository;
import com.ecommerce.payment_service.service.PaymentService;

import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class PaymentOutboxAtomicityIntegrationTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private OrderConfirmationOutboxRepository outboxRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private RazorpayWebhookEventRepository webhookEventRepository;

    @Autowired
    private PaymentService paymentService;

    @Test
    void shouldRollbackPaymentSuccessWhenOutboxInsertionFails() {

        String uniqueId = UUID.randomUUID().toString();

        Payment payment = Payment.builder()
                .paymentNumber("PAY-" + uniqueId)
                .orderId(999L)
                .customerId(999L)
                .amount(new BigDecimal("1000.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.UPI)
                .status(PaymentStatus.PROCESSING)
                .gatewayName("RAZORPAY")
                .gatewayOrderId("order_" + uniqueId)
                .idempotencyKey("IDEM-" + uniqueId)
                .build();

        Payment savedPayment =
                paymentRepository.saveAndFlush(payment);

        Long paymentId = savedPayment.getId();
        Long existingOutboxId = null;

        try {

            // Create an existing Outbox event for this payment.
            // payment_id is UNIQUE in the Outbox table.
            OrderConfirmationOutbox existingEvent =
                    OrderConfirmationOutbox.builder()
                            .paymentId(paymentId)
                            .orderId(payment.getOrderId())
                            .eventType("ORDER_CONFIRMATION")
                            .status(OutboxStatus.PENDING)
                            .retryCount(0)
                            .build();

            existingEvent = outboxRepository.saveAndFlush(existingEvent);

            existingOutboxId = existingEvent.getId();

            TransactionTemplate transactionTemplate =
                    new TransactionTemplate(transactionManager);

            Long finalExistingOutboxId = existingOutboxId;

            // Attempt to update payment and insert a duplicate event
            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> transactionTemplate.execute(status -> {

                        Payment managedPayment =
                                paymentRepository.findById(paymentId)
                                        .orElseThrow();

                        managedPayment.setStatus(PaymentStatus.SUCCESS);

                        paymentRepository.save(managedPayment);

                        // This insertion must fail because payment_id
                        // already exists in the Outbox table.
                        OrderConfirmationOutbox duplicateEvent =
                                OrderConfirmationOutbox.builder()
                                        .paymentId(paymentId)
                                        .orderId(payment.getOrderId())
                                        .eventType("ORDER_CONFIRMATION")
                                        .status(OutboxStatus.PENDING)
                                        .retryCount(0)
                                        .build();

                        outboxRepository.saveAndFlush(duplicateEvent);

                        return null;
                    })
            );

            // Verify that the payment update was rolled back.
            Payment reloadedPayment =
                    paymentRepository.findById(paymentId)
                            .orElseThrow();

            assertEquals(
                    PaymentStatus.PROCESSING,
                    reloadedPayment.getStatus(),
                    "Payment status must remain PROCESSING after Outbox insertion fails"
            );

        } finally {

            // Delete only the test Outbox event and test payment.
            if (existingOutboxId != null) {
                outboxRepository.deleteById(existingOutboxId);
            }

            paymentRepository.deleteById(paymentId);
        }
    }


    @Test
    void shouldProcessDuplicateWebhookEventOnlyOnce() throws Exception {

        String uniqueId = UUID.randomUUID().toString();

        String gatewayOrderId = "order_" + uniqueId;
        String razorpayPaymentId = "pay_" + uniqueId;
        String eventId = "event_" + uniqueId;

        String webhookSecret = "integration_test_webhook_secret";

        ReflectionTestUtils.setField(
                paymentService,
                "razorpayWebhookSecret",
                webhookSecret
        );

        Payment payment = Payment.builder()
                .paymentNumber("PAY-" + uniqueId)
                .orderId(999L)
                .customerId(999L)
                .amount(new BigDecimal("1000.00"))
                .currency("INR")
                .paymentMethod(PaymentMethod.UPI)
                .status(PaymentStatus.PROCESSING)
                .gatewayName("RAZORPAY")
                .gatewayOrderId(gatewayOrderId)
                .idempotencyKey("IDEM-" + uniqueId)
                .build();

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        Long paymentId = savedPayment.getId();

        try {

            String payload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "%s",
                        "order_id": "%s",
                        "amount": 100000,
                        "currency": "INR",
                        "status": "captured"
                      }
                    }
                  }
                }
                """.formatted(razorpayPaymentId, gatewayOrderId);

            String signature = generateWebhookSignature(
                    payload,
                    webhookSecret
            );

            // First delivery: should process the payment.
            paymentService.handleRazorpayWebhook(
                    payload,
                    signature,
                    eventId
            );

            Payment afterFirstDelivery = paymentRepository
                    .findById(paymentId)
                    .orElseThrow();

            assertEquals(
                    PaymentStatus.SUCCESS,
                    afterFirstDelivery.getStatus()
            );

            assertEquals(
                    razorpayPaymentId,
                    afterFirstDelivery.getGatewayTransactionId()
            );

            assertEquals(
                    1L,
                    outboxRepository.countByPaymentId(paymentId),
                    "Exactly one Outbox event should be created"
            );

            RazorpayWebhookEvent firstEvent = webhookEventRepository
                    .findById(eventId)
                    .orElseThrow();

            assertNotNull(firstEvent.getProcessedAt());

            // Second delivery: same event ID and same payload.
            paymentService.handleRazorpayWebhook(
                    payload,
                    signature,
                    eventId
            );

            Payment afterSecondDelivery = paymentRepository
                    .findById(paymentId)
                    .orElseThrow();

            assertEquals(
                    PaymentStatus.SUCCESS,
                    afterSecondDelivery.getStatus()
            );

            assertEquals(
                    1L,
                    outboxRepository.countByPaymentId(paymentId),
                    "Duplicate delivery must not create another Outbox event"
            );

            assertTrue(
                    webhookEventRepository.existsById(eventId),
                    "Webhook event should exist only once"
            );

        } finally {

            // Delete only records created by this test.
            List<OrderConfirmationOutbox> testEvents =
                    outboxRepository.findAll()
                            .stream()
                            .filter(event ->
                                    paymentId.equals(event.getPaymentId()))
                            .toList();

            outboxRepository.deleteAll(testEvents);

            webhookEventRepository.deleteById(eventId);

            paymentRepository.deleteById(paymentId);
        }
    }

    private String generateWebhookSignature(
            String payload,
            String secret
    ) throws Exception {

        Mac mac = Mac.getInstance("HmacSHA256");

        SecretKeySpec secretKey = new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );

        mac.init(secretKey);

        byte[] hash = mac.doFinal(
                payload.getBytes(StandardCharsets.UTF_8)
        );

        return HexFormat.of().formatHex(hash);
    }

}
