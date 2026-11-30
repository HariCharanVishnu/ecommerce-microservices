
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.enums.OutboxStatus;
import com.ecommerce.payment_service.repository.OrderConfirmationOutboxRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderConfirmationOutboxServiceTest {

    @Mock
    private OrderConfirmationOutboxRepository outboxRepository;

    @InjectMocks
    private OrderConfirmationOutboxService outboxService;

    @Test
    void shouldMarkEventAsCompleted() {

        Long eventId = 1L;
        String leaseToken = "test-token-123";

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .paymentId(10L)
                        .orderId(101L)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken(leaseToken)
                        .retryCount(0)
                        .build();

        when(outboxRepository.findByIdForUpdate(eventId))
                .thenReturn(Optional.of(event));

        outboxService.markCompleted(eventId, leaseToken);

        assertEquals(OutboxStatus.COMPLETED, event.getStatus());
        assertNotNull(event.getCompletedAt());
        assertNull(event.getLastError());
        assertNull(event.getLeaseToken());
        assertNull(event.getLeaseUntil());

        verify(outboxRepository).save(event);
    }

    @Test
    void shouldScheduleRetryWithExponentialBackoff() {

        Long eventId = 2L;
        String leaseToken = "test-token-456";

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .paymentId(11L)
                        .orderId(102L)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken(leaseToken)
                        .retryCount(0)
                        .build();

        when(outboxRepository.findByIdForUpdate(eventId))
                .thenReturn(Optional.of(event));

        LocalDateTime before = LocalDateTime.now();

        outboxService.markFailed(
                eventId,
                leaseToken,
                "Order Service unavailable"
        );

        LocalDateTime after = LocalDateTime.now();

        assertEquals(OutboxStatus.PENDING, event.getStatus());
        assertEquals(1, event.getRetryCount());
        assertEquals("Order Service unavailable", event.getLastError());

        assertNull(event.getLeaseToken());
        assertNull(event.getLeaseUntil());

        assertFalse(event.getNextRetryAt().isBefore(before.plusSeconds(5)));
        assertFalse(event.getNextRetryAt().isAfter(after.plusSeconds(5)));

        verify(outboxRepository).save(event);
    }

    @Test
    void shouldHandleNullErrorMessage() {

        Long eventId = 3L;
        String leaseToken = "test-token-789";

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .paymentId(12L)
                        .orderId(103L)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken(leaseToken)
                        .retryCount(0)
                        .build();

        when(outboxRepository.findByIdForUpdate(eventId))
                .thenReturn(Optional.of(event));

        outboxService.markFailed(eventId, leaseToken, null);

        assertEquals("Unknown processing error", event.getLastError());
        assertEquals(1, event.getRetryCount());
        assertEquals(OutboxStatus.PENDING, event.getStatus());

        assertNull(event.getLeaseToken());
        assertNull(event.getLeaseUntil());
    }

    @Test
    void shouldThrowExceptionWhenEventDoesNotExist() {

        Long eventId = 999L;

        when(outboxRepository.findByIdForUpdate(eventId))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> outboxService.markCompleted(eventId, "test-token")
        );
    }

    @Test
    void shouldIgnoreCompletionWhenLeaseTokenDoesNotMatch() {

        Long eventId = 4L;

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken("new-worker-token")
                        .retryCount(0)
                        .build();

        when(outboxRepository.findByIdForUpdate(eventId))
                .thenReturn(Optional.of(event));

        outboxService.markCompleted(eventId, "old-worker-token");

        assertEquals(OutboxStatus.PROCESSING, event.getStatus());
        assertEquals("new-worker-token", event.getLeaseToken());

        verify(outboxRepository, never()).save(any());
    }

    @Test
    void shouldIgnoreFailureWhenLeaseTokenDoesNotMatch() {

        Long eventId = 5L;

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken("new-worker-token")
                        .retryCount(0)
                        .build();

        when(outboxRepository.findByIdForUpdate(eventId))
                .thenReturn(Optional.of(event));

        outboxService.markFailed(
                eventId,
                "old-worker-token",
                "Order Service unavailable"
        );

        assertEquals(OutboxStatus.PROCESSING, event.getStatus());
        assertEquals(0, event.getRetryCount());
        assertEquals("new-worker-token", event.getLeaseToken());

        verify(outboxRepository, never()).save(any());
    }
}
