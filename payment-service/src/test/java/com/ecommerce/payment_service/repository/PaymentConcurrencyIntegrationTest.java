
package com.ecommerce.payment_service.repository;

import com.ecommerce.payment_service.entity.Payment;
import com.ecommerce.payment_service.enums.PaymentMethod;
import com.ecommerce.payment_service.enums.PaymentStatus;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class PaymentConcurrencyIntegrationTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldPreventConcurrentPaymentVerification()
            throws Exception {

        String uniqueId = UUID.randomUUID().toString();

        String gatewayOrderId = "order_" + uniqueId;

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

        CountDownLatch firstTransactionLocked =
                new CountDownLatch(1);

        CountDownLatch allowFirstTransactionToCommit =
                new CountDownLatch(1);

        CountDownLatch secondTransactionStarted =
                new CountDownLatch(1);

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        TransactionTemplate transactionTemplate =
                new TransactionTemplate(transactionManager);

        try {

            // Transaction 1: Acquire the payment row lock
            Future<Void> firstTransaction = executor.submit(() -> {

                transactionTemplate.execute(status -> {

                    Payment lockedPayment = paymentRepository
                            .findByGatewayOrderIdForUpdate(gatewayOrderId)
                            .orElseThrow();

                    firstTransactionLocked.countDown();

                    await(allowFirstTransactionToCommit);

                    lockedPayment.setStatus(PaymentStatus.SUCCESS);

                    paymentRepository.save(lockedPayment);

                    return null;
                });

                return null;
            });

            assertTrue(
                    firstTransactionLocked.await(5, TimeUnit.SECONDS),
                    "First transaction failed to acquire the lock"
            );

            // Transaction 2: Attempt to acquire the same lock
            Future<PaymentStatus> secondTransaction =
                    executor.submit(() -> {

                        secondTransactionStarted.countDown();

                        return transactionTemplate.execute(status -> {

                            Payment lockedPayment = paymentRepository
                                    .findByGatewayOrderIdForUpdate(gatewayOrderId)
                                    .orElseThrow();

                            return lockedPayment.getStatus();
                        });
                    });

            assertTrue(
                    secondTransactionStarted.await(5, TimeUnit.SECONDS),
                    "Second transaction did not start"
            );

            // The second transaction should wait for the first lock
            assertThrows(
                    java.util.concurrent.TimeoutException.class,
                    () -> secondTransaction.get(500, TimeUnit.MILLISECONDS),
                    "Second transaction should wait for the first transaction"
            );

            // Allow transaction 1 to update and commit
            allowFirstTransactionToCommit.countDown();

            firstTransaction.get(5, TimeUnit.SECONDS);

            // Transaction 2 should now see the committed SUCCESS status
            PaymentStatus observedStatus =
                    secondTransaction.get(5, TimeUnit.SECONDS);

            assertEquals(
                    PaymentStatus.SUCCESS,
                    observedStatus,
                    "Second transaction should see the updated payment status"
            );

        } finally {

            allowFirstTransactionToCommit.countDown();

            executor.shutdownNow();

            executor.awaitTermination(5, TimeUnit.SECONDS);

            // Remove only this test's payment record
            paymentRepository.deleteById(savedPayment.getId());
        }
    }

    private void await(CountDownLatch latch) {

        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                        "Timed out waiting for transaction signal"
                );
            }

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Transaction interrupted",
                    ex
            );
        }
    }
}
