package com.ecommerce.order_service.service;

import com.ecommerce.order_service.client.InventoryFeignClient;
import com.ecommerce.order_service.client.ProductFeignClient;

import com.ecommerce.order_service.client.dto.ProductResponse;
import com.ecommerce.order_service.client.dto.ReserveStockRequest;
import com.ecommerce.order_service.client.dto.ReleaseStockRequest;

import com.ecommerce.order_service.dto.CreateOrderRequest;
import com.ecommerce.order_service.dto.OrderItemRequest;
import com.ecommerce.order_service.dto.OrderResponse;

import com.ecommerce.order_service.dto.OrderStatusResponse;
import com.ecommerce.order_service.entity.Order;
import com.ecommerce.order_service.entity.OrderItem;
import com.ecommerce.order_service.entity.OrderStatus;

import com.ecommerce.order_service.repository.OrderRepository;

import feign.FeignException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductFeignClient productFeignClient;
    private final InventoryFeignClient inventoryFeignClient;

    @Transactional(readOnly = true)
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
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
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
            savedOrder.setStatus(OrderStatus.INVENTORY_RESERVED);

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
            savedOrder.setStatus(OrderStatus.FAILED);
            orderRepository.save(savedOrder);

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Unable to reserve inventory. Order marked as FAILED.",
                    exception
            );
        }
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long orderId) {

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found with ID: " + orderId
                ));

        return OrderResponse.fromEntity(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrdersByCustomerId(Long customerId) {

        List<Order> orders = orderRepository
                .findByCustomerIdOrderByCreatedAtDesc(customerId);

        return orders.stream()
                .map(OrderResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderStatusResponse getOrderStatus(Long orderId) {

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found with ID: " + orderId
                ));

        return new OrderStatusResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus().name()
        );
    }

    @Transactional
    public OrderResponse cancelOrder(Long orderId) {

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found with ID: " + orderId
                ));

        // Handle repeated cancellation
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return OrderResponse.fromEntity(order);
        }

        // Validate order status
        if (order.getStatus() == OrderStatus.CONFIRMED
                || order.getStatus() == OrderStatus.FAILED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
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

                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "Inventory release failed. Order cancellation could not complete.",
                            exception
                    );
                }
            }
        }

        // Update order status
        order.setStatus(OrderStatus.CANCELLED);

        Order cancelledOrder = orderRepository.save(order);

        return OrderResponse.fromEntity(cancelledOrder);
    }

}