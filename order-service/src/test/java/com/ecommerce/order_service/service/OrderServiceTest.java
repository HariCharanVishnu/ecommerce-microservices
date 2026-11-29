
package com.ecommerce.order_service.service;

import com.ecommerce.order_service.client.InventoryFeignClient;
import com.ecommerce.order_service.client.ProductFeignClient;
import com.ecommerce.order_service.client.dto.ProductResponse;
import com.ecommerce.order_service.dto.CreateOrderRequest;
import com.ecommerce.order_service.dto.OrderItemRequest;
import com.ecommerce.order_service.dto.OrderResponse;
import com.ecommerce.order_service.entity.Order;
import com.ecommerce.order_service.entity.OrderItem;
import com.ecommerce.order_service.entity.OrderStatus;
import com.ecommerce.order_service.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import feign.FeignException;
import org.junit.jupiter.api.Assertions;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductFeignClient productFeignClient;

    @Mock
    private InventoryFeignClient inventoryFeignClient;

    @InjectMocks
    private OrderService orderService;

    @Test
    void createOrder_shouldCreateOrderAndReserveInventory() {

        // Arrange: Prepare the request
        CreateOrderRequest request = new CreateOrderRequest(
                1L,
                List.of(
                        new OrderItemRequest(2L, 2)
                )
        );

        // Mock Product Service response
        ProductResponse product = new ProductResponse(
                2L,
                "LAPTOP-001",
                "Dell Inspiron",
                "Dell Laptop",
                new BigDecimal("65000"),
                "Electronics",
                true,
                "Dell"
        );

        when(productFeignClient.getProductById(2L))
                .thenReturn(product);

        // Mock saving the order
        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> {
                    Order order = invocation.getArgument(0);
                    order.setId(100L);
                    return order;
                });

        // Act: Create the order
        OrderResponse response = orderService.createOrder(request);

        // Assert: Verify the response
        assertNotNull(response);
        assertEquals(100L, response.id());
        assertEquals(1L, response.customerId());
        assertEquals(new BigDecimal("130000"), response.totalAmount());
        assertEquals("INVENTORY_RESERVED", response.status());
        assertEquals(1, response.items().size());

        // Verify Inventory Service was called
        verify(inventoryFeignClient, times(1))
                .reserveStock(
                        eq(2L),
                        argThat(stock ->
                                stock.orderId().equals(100L)
                                        && stock.quantity().equals(2)
                        )
                );

        // Verify the order was saved
        verify(orderRepository, times(2))
                .save(any(Order.class));
    }


    @Test
    void createOrder_shouldReleaseReservedStockWhenInventoryFails() {

        // Arrange: Create an order with two products
        CreateOrderRequest request = new CreateOrderRequest(
                1L,
                List.of(
                        new OrderItemRequest(2L, 2),
                        new OrderItemRequest(4L, 1)
                )
        );

        ProductResponse dell = new ProductResponse(
                2L, "LAPTOP-001", "Dell Inspiron",
                "Dell Laptop", new BigDecimal("65000"),
                "Electronics", true, "Dell"
        );

        ProductResponse watch = new ProductResponse(
                4L, "WATCH-001", "Apple Watch Series 11",
                "Apple Watch", new BigDecimal("45999"),
                "Electronics", true, "Apple"
        );

        when(productFeignClient.getProductById(2L))
                .thenReturn(dell);

        when(productFeignClient.getProductById(4L))
                .thenReturn(watch);

        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> {
                    Order order = invocation.getArgument(0);
                    order.setId(101L);
                    return order;
                });

        // First reservation succeeds
        // Second reservation fails
        FeignException inventoryError = mock(FeignException.class);

        doNothing().when(inventoryFeignClient)
                .reserveStock(eq(2L), any());

        doThrow(inventoryError).when(inventoryFeignClient)
                .reserveStock(eq(4L), any());

        // Act and Assert
        assertThrows(RuntimeException.class,
                () -> orderService.createOrder(request));

        // Verify the first reservation was released
        verify(inventoryFeignClient, times(1))
                .releaseStock(
                        eq(2L),
                        argThat(stock -> stock.orderId().equals(101L))
                );

        // Verify the order was marked FAILED
        verify(orderRepository, times(2))
                .save(argThat(order ->
                        order.getStatus() == OrderStatus.FAILED
                ));
    }


    @Test
    void createOrder_shouldRejectInactiveProduct() {

        CreateOrderRequest request = new CreateOrderRequest(
                1L,
                List.of(new OrderItemRequest(2L, 1))
        );

        ProductResponse inactiveProduct = new ProductResponse(
                2L,
                "LAPTOP-001",
                "Dell Inspiron",
                "Dell Laptop",
                new BigDecimal("65000"),
                "Electronics",
                false,
                "Dell"
        );

        when(productFeignClient.getProductById(2L))
                .thenReturn(inactiveProduct);

        assertThrows(RuntimeException.class,
                () -> orderService.createOrder(request));

        // Inventory must never be called
        verifyNoInteractions(inventoryFeignClient);

        // No order should be saved
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void getOrderById_shouldReturnOrderWhenFound() {

        Order order = Order.builder()
                .id(100L)
                .orderNumber("ORD-TEST-100")
                .customerId(1L)
                .totalAmount(new BigDecimal("130000"))
                .status(OrderStatus.INVENTORY_RESERVED)
                .build();

        when(orderRepository.findById(100L))
                .thenReturn(java.util.Optional.of(order));

        OrderResponse response = orderService.getOrderById(100L);

        assertNotNull(response);
        assertEquals(100L, response.id());
        assertEquals("ORD-TEST-100", response.orderNumber());
        assertEquals(1L, response.customerId());
        assertEquals("INVENTORY_RESERVED", response.status());

        verify(orderRepository).findById(100L);
    }

    @Test
    void getOrderById_shouldThrowExceptionWhenNotFound() {

        when(orderRepository.findById(9999L))
                .thenReturn(java.util.Optional.empty());

        assertThrows(RuntimeException.class,
                () -> orderService.getOrderById(9999L));

        verify(orderRepository).findById(9999L);
    }


    @Test
    void getOrdersByCustomerId_shouldReturnCustomerOrders() {

        // Arrange: Create two orders for customer 1
        Order order1 = Order.builder()
                .id(100L)
                .orderNumber("ORD-100")
                .customerId(1L)
                .totalAmount(new BigDecimal("65000"))
                .status(OrderStatus.CONFIRMED)
                .build();

        Order order2 = Order.builder()
                .id(101L)
                .orderNumber("ORD-101")
                .customerId(1L)
                .totalAmount(new BigDecimal("45999"))
                .status(OrderStatus.INVENTORY_RESERVED)
                .build();

        when(orderRepository.findByCustomerIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(order2, order1));

        // Act
        List<OrderResponse> responses =
                orderService.getOrdersByCustomerId(1L);

        // Assert
        assertNotNull(responses);
        assertEquals(2, responses.size());

        assertEquals(101L, responses.get(0).id());
        assertEquals(100L, responses.get(1).id());

        assertEquals(1L, responses.get(0).customerId());
        assertEquals(1L, responses.get(1).customerId());

        verify(orderRepository, times(1))
                .findByCustomerIdOrderByCreatedAtDesc(1L);

        verifyNoInteractions(inventoryFeignClient);
    }


    @Test
    void cancelOrder_shouldReleaseInventoryAndCancelOrder() {

        Order order = Order.builder()
                .id(100L)
                .orderNumber("ORD-100")
                .customerId(1L)
                .totalAmount(new BigDecimal("130000"))
                .status(OrderStatus.INVENTORY_RESERVED)
                .build();

        OrderItem item = OrderItem.builder()
                .productId(2L)
                .productName("Dell Inspiron")
                .quantity(2)
                .unitPrice(new BigDecimal("65000"))
                .subtotal(new BigDecimal("130000"))
                .build();

        order.addItem(item);

        when(orderRepository.findById(100L))
                .thenReturn(java.util.Optional.of(order));

        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        OrderResponse response = orderService.cancelOrder(100L);

        assertNotNull(response);
        assertEquals("CANCELLED", response.status());

        verify(inventoryFeignClient, times(1))
                .releaseStock(
                        eq(2L),
                        argThat(request -> request.orderId().equals(100L))
                );

        verify(orderRepository).save(argThat(savedOrder ->
                savedOrder.getStatus() == OrderStatus.CANCELLED
        ));
    }


    @Test
    void cancelOrder_shouldRejectConfirmedOrder() {

        Order order = Order.builder()
                .id(100L)
                .orderNumber("ORD-100")
                .customerId(1L)
                .totalAmount(new BigDecimal("65000"))
                .status(OrderStatus.CONFIRMED)
                .build();

        when(orderRepository.findById(100L))
                .thenReturn(java.util.Optional.of(order));

        assertThrows(RuntimeException.class,
                () -> orderService.cancelOrder(100L));

        // Inventory must not be released
        verifyNoInteractions(inventoryFeignClient);

        // Order must not be saved
        verify(orderRepository, never()).save(any(Order.class));
    }

}
