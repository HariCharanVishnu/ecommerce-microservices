
package com.ecommerce.order_service.service;

import com.ecommerce.order_service.client.InventoryFeignClient;
import com.ecommerce.order_service.client.ProductFeignClient;
import com.ecommerce.order_service.client.dto.ProductResponse;
import com.ecommerce.order_service.client.dto.ReserveStockRequest;
import com.ecommerce.order_service.client.dto.ReleaseStockRequest;

import com.ecommerce.order_service.dto.*;

import com.ecommerce.order_service.entity.Order;
import com.ecommerce.order_service.entity.OrderItem;
import com.ecommerce.order_service.entity.OrderStatus;

import com.ecommerce.order_service.exception.BusinessException;
import com.ecommerce.order_service.exception.ResourceNotFoundException;

import com.ecommerce.order_service.repository.OrderRepository;

import feign.FeignException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.ecommerce.order_service.client.dto.ConfirmStockRequest;
import org.springframework.context.ApplicationEventPublisher;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductFeignClient productFeignClient;
    private final InventoryFeignClient inventoryFeignClient;
    private final ApplicationEventPublisher applicationEventPublisher;

    // Create Order
    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {

        // 1. Create the order
        Order order = Order.builder()
                .orderNumber("ORD-" + UUID.randomUUID())
                .customerId(request.customerId())
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal totalAmount = BigDecimal.ZERO;

        // 2. Fetch products and calculate total
        for (OrderItemRequest itemRequest : request.items()) {

            ProductResponse product = productFeignClient
                    .getProductById(itemRequest.productId());

            if (!product.active()) {
                throw new BusinessException(
                        "Product is inactive: " + product.id()
                );
            }

            BigDecimal subtotal = product.price()
                    .multiply(BigDecimal.valueOf(itemRequest.quantity()));

            OrderItem orderItem = OrderItem.builder()
                    .productId(product.id())
                    .productName(product.name())
                    .quantity(itemRequest.quantity())
                    .unitPrice(product.price())
                    .subtotal(subtotal)
                    .build();

            order.addItem(orderItem);

            totalAmount = totalAmount.add(subtotal);
        }

        order.setTotalAmount(totalAmount);

        // 3. Save order first to generate order ID
        Order savedOrder = orderRepository.save(order);

        // 4. Reserve inventory
        List<Long> reservedProductIds = new ArrayList<>();

        try {

            for (OrderItem item : savedOrder.getItems()) {

                inventoryFeignClient.reserveStock(
                        item.getProductId(),
                        new ReserveStockRequest(
                                savedOrder.getId(),
                                item.getQuantity()
                        )
                );

                reservedProductIds.add(item.getProductId());
            }

            // 5. All stock reservations successful
            savedOrder.changeStatus(OrderStatus.INVENTORY_RESERVED);

            Order updatedOrder = orderRepository.save(savedOrder);

            return OrderResponse.fromEntity(updatedOrder);

        } catch (FeignException exception) {

            log.error(
                    "Inventory reservation failed for order {}",
                    savedOrder.getId(),
                    exception
            );

            // 6. Release previously reserved stock
            for (Long productId : reservedProductIds) {

                try {
                    inventoryFeignClient.releaseStock(
                            productId,
                            new ReleaseStockRequest(savedOrder.getId())
                    );

                } catch (FeignException releaseException) {

                    log.error(
                            "Failed to release stock for product {} and order {}",
                            productId,
                            savedOrder.getId(),
                            releaseException
                    );
                }
            }

            // 7. Mark order as failed
            savedOrder.changeStatus(OrderStatus.FAILED);
            orderRepository.save(savedOrder);

            throw new BusinessException(
                    "Unable to reserve inventory. Order marked as FAILED."
            );
        }
    }

    // Get Order By ID
    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long orderId) {

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found with ID: " + orderId
                ));

        return OrderResponse.fromEntity(order);
    }

    // Get Customer Order History
    @Transactional(readOnly = true)
    public List<OrderResponse> getOrdersByCustomerId(Long customerId) {

        List<Order> orders = orderRepository
                .findByCustomerIdOrderByCreatedAtDesc(customerId);

        return orders.stream()
                .map(OrderResponse::fromEntity)
                .toList();
    }

    // Get Order Status
    @Transactional(readOnly = true)
    public OrderStatusResponse getOrderStatus(Long orderId) {

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found with ID: " + orderId
                ));

        return new OrderStatusResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus().name()
        );
    }

    // Cancel Order
    @Transactional
    public OrderResponse cancelOrder(Long orderId) {

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found with ID: " + orderId
                ));

        // Handle repeated cancellation
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return OrderResponse.fromEntity(order);
        }

        // Validate order status
        if (order.getStatus() == OrderStatus.CONFIRMED
                || order.getStatus() == OrderStatus.FAILED) {

            throw new BusinessException(
                    "Order cannot be cancelled in status: "
                            + order.getStatus()
            );
        }

        // Release inventory if stock was reserved
        if (order.getStatus() == OrderStatus.INVENTORY_RESERVED
                || order.getStatus() == OrderStatus.PAYMENT_PENDING) {

            for (OrderItem item : order.getItems()) {

                try {
                    inventoryFeignClient.releaseStock(
                            item.getProductId(),
                            new ReleaseStockRequest(order.getId())
                    );

                } catch (FeignException exception) {

                    log.error(
                            "Failed to release inventory for order {} and product {}",
                            orderId,
                            item.getProductId(),
                            exception
                    );

                    throw new BusinessException(
                            "Inventory release failed. "
                                    + "Order cancellation could not complete."
                    );
                }
            }
        }


        // Update order status
        order.changeStatus(OrderStatus.CANCELLED);

        Order cancelledOrder = orderRepository.save(order);

        // Create cancellation event
        OrderCancelledEvent cancellationEvent = new OrderCancelledEvent();

        cancellationEvent.setEventId(UUID.randomUUID().toString());
        cancellationEvent.setEventType("ORDER_CANCELLED");
        cancellationEvent.setOrderId(cancelledOrder.getId());
        cancellationEvent.setOrderNumber(cancelledOrder.getOrderNumber());
        cancellationEvent.setCustomerId(cancelledOrder.getCustomerId());

        // Temporary email until User Service integration
        cancellationEvent.setCustomerEmail(
                "jayakumarjay200501@gmail.com"
        );

        cancellationEvent.setItems(
                cancelledOrder.getItems().stream()
                        .map(item ->
                                new OrderCancelledEvent.CancelledOrderItem(
                                        item.getProductId(),
                                        item.getQuantity()
                                )
                        )
                        .toList()
        );

        cancellationEvent.setCreatedAt(
                java.time.LocalDateTime.now().toString()
        );

        // Publish Spring event; Kafka listener runs after commit
        applicationEventPublisher.publishEvent(cancellationEvent);

        log.info("Order {} cancelled successfully", orderId);

        return OrderResponse.fromEntity(cancelledOrder);

    }

    // Confirm Order after successful payment
    @Transactional
    public OrderResponse confirmOrder(Long orderId) {

        // 1. Find the order
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found with ID: " + orderId
                ));

        // 2. Handle repeated confirmation (idempotency)
        if (order.getStatus() == OrderStatus.CONFIRMED) {
            return OrderResponse.fromEntity(order);
        }

        // 3. Validate order status
        if (order.getStatus() != OrderStatus.INVENTORY_RESERVED
                && order.getStatus() != OrderStatus.PAYMENT_PENDING) {

            throw new BusinessException(
                    "Order cannot be confirmed in status: "
                            + order.getStatus()
            );
        }

        // 4. Confirm reserved inventory
        try {

            for (OrderItem item : order.getItems()) {

                inventoryFeignClient.confirmStock(
                        item.getProductId(),
                        new ConfirmStockRequest(order.getId())
                );
            }

        } catch (FeignException exception) {

            log.error(
                    "Inventory confirmation failed for order {}",
                    orderId,
                    exception
            );

            throw new BusinessException(
                    "Inventory confirmation failed for order: " + orderId
            );
        }

        // 5. Update order status
        order.changeStatus(OrderStatus.CONFIRMED);

        Order confirmedOrder = orderRepository.save(order);

        // Create notification event
        NotificationEvent notificationEvent = new NotificationEvent();

        notificationEvent.setEventId(UUID.randomUUID().toString());
        notificationEvent.setEventType("ORDER_CONFIRMED");
        notificationEvent.setCustomerId(confirmedOrder.getCustomerId());
        notificationEvent.setCustomerEmail("jayakumarjay200501@gmail.com");// User Service not ready yet
        notificationEvent.setOrderId(confirmedOrder.getId());
        notificationEvent.setAmount(confirmedOrder.getTotalAmount());
        notificationEvent.setMessage(
                "Your order " + confirmedOrder.getOrderNumber()
                        + " has been confirmed successfully."
        );

        // Publish Spring application event.
        // Kafka listener will execute only after transaction commits.
        applicationEventPublisher.publishEvent(notificationEvent);

        log.info("Order {} successfully confirmed", orderId);

        return OrderResponse.fromEntity(confirmedOrder);
    }
}
