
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderConfirmationOutboxClaimTest {

    @Mock
    private OrderConfirmationOutboxRepository outboxRepository;

    @InjectMocks
    private OrderConfirmationOutboxService outboxService;

    @Test
    void shouldClaimPendingEventsAndMarkThemProcessing() {

        OrderConfirmationOutbox event1 =
                OrderConfirmationOutbox.builder()
                        .id(1L)
                        .paymentId(10L)
                        .orderId(101L)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PENDING)
                        .retryCount(0)
                        .build();

        OrderConfirmationOutbox event2 =
                OrderConfirmationOutbox.builder()
                        .id(2L)
                        .paymentId(11L)
                        .orderId(102L)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PENDING)
                        .retryCount(0)
                        .build();

        when(outboxRepository.findPendingEventsForUpdate(
                eq(OutboxStatus.PENDING.name()),
                any(LocalDateTime.class),
                eq(10)
        )).thenReturn(List.of(event1, event2));

        List<Long> claimedIds = outboxService.claimPendingEvents(10);

        assertEquals(List.of(1L, 2L), claimedIds);
        assertEquals(OutboxStatus.PROCESSING, event1.getStatus());
        assertEquals(OutboxStatus.PROCESSING, event2.getStatus());

        verify(outboxRepository).saveAll(List.of(event1, event2));
    }

    @Test
    void shouldReturnEmptyListWhenNoPendingEventsExist() {

        when(outboxRepository.findPendingEventsForUpdate(
                eq(OutboxStatus.PENDING.name()),
                any(LocalDateTime.class),
                eq(10)
        )).thenReturn(List.of());

        List<Long> claimedIds = outboxService.claimPendingEvents(10);

        assertTrue(claimedIds.isEmpty());

        verify(outboxRepository).saveAll(List.of());
    }
}
