
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.client.OrderFeignClient;
import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.enums.OutboxStatus;
import com.ecommerce.payment_service.repository.OrderConfirmationOutboxRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderConfirmationWorkerTest {

    @Mock
    private OrderConfirmationOutboxService outboxService;

    @Mock
    private OrderConfirmationOutboxRepository outboxRepository;

    @Mock
    private OrderFeignClient orderFeignClient;

    @InjectMocks
    private OrderConfirmationWorker worker;

    @Test
    void shouldMarkEventCompletedWhenOrderConfirmationSucceeds() {

        Long eventId = 1L;
        Long orderId = 101L;
        String leaseToken = "worker-token-123";

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .paymentId(10L)
                        .orderId(orderId)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken(leaseToken)
                        .retryCount(0)
                        .build();

        when(outboxService.claimPendingEvents(10))
                .thenReturn(List.of(eventId));

        when(outboxRepository.findById(eventId))
                .thenReturn(Optional.of(event));

        worker.processPendingEvents();

        verify(orderFeignClient).confirmOrder(orderId);

        verify(outboxService).markCompleted(eventId, leaseToken);

        verify(outboxService, never())
                .markFailed(anyLong(), anyString(), anyString());
    }

    @Test
    void shouldScheduleRetryWhenOrderConfirmationFails() {

        Long eventId = 2L;
        Long orderId = 102L;
        String leaseToken = "worker-token-456";

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .paymentId(11L)
                        .orderId(orderId)
                        .eventType("ORDER_CONFIRMATION")
                        .status(OutboxStatus.PROCESSING)
                        .leaseToken(leaseToken)
                        .retryCount(0)
                        .build();

        when(outboxService.claimPendingEvents(10))
                .thenReturn(List.of(eventId));

        when(outboxRepository.findById(eventId))
                .thenReturn(Optional.of(event));

        doThrow(new RuntimeException("Order Service unavailable"))
                .when(orderFeignClient)
                .confirmOrder(orderId);

        worker.processPendingEvents();

        verify(orderFeignClient).confirmOrder(orderId);

        verify(outboxService).markFailed(
                eventId,
                leaseToken,
                "Order Service unavailable"
        );

        verify(outboxService, never())
                .markCompleted(anyLong(), anyString());
    }

    @Test
    void shouldRecoverStaleProcessingEvents() {

        worker.recoverStaleEvents();

        verify(outboxService).recoverStaleProcessingEvents();
    }

    @Test
    void shouldSkipEventWhenLeaseTokenIsMissing() {

        Long eventId = 3L;

        OrderConfirmationOutbox event =
                OrderConfirmationOutbox.builder()
                        .id(eventId)
                        .orderId(103L)
                        .status(OutboxStatus.PROCESSING)
                        .retryCount(0)
                        .build();

        when(outboxService.claimPendingEvents(10))
                .thenReturn(List.of(eventId));

        when(outboxRepository.findById(eventId))
                .thenReturn(Optional.of(event));

        worker.processPendingEvents();

        verifyNoInteractions(orderFeignClient);

        verify(outboxService, never())
                .markCompleted(anyLong(), anyString());

        verify(outboxService, never())
                .markFailed(anyLong(), anyString(), anyString());
    }
}
