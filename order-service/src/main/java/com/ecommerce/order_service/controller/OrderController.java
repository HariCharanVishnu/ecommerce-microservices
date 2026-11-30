
package com.ecommerce.order_service.controller;

import com.ecommerce.order_service.dto.CreateOrderRequest;
import com.ecommerce.order_service.dto.OrderResponse;
import com.ecommerce.order_service.dto.OrderStatusResponse;
import com.ecommerce.order_service.exception.ErrorResponse;
import com.ecommerce.order_service.service.OrderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@Tag(
        name = "Order Management",
        description = "APIs for creating, retrieving, tracking and cancelling customer orders"
)
public class OrderController {

    private final OrderService orderService;

    // Create Order
    @PostMapping
    @Operation(
            summary = "Create a new order",
            description = "Creates an order, retrieves product details and reserves inventory."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Order created and inventory reserved successfully",
                    content = @Content(
                            schema = @Schema(implementation = OrderResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid order request or validation failure",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "Inactive product or inventory reservation failed",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected server or downstream product service error",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    public ResponseEntity<OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest request) {

        OrderResponse response = orderService.createOrder(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // Get Order By ID
    @GetMapping("/{orderId}")
    @Operation(
            summary = "Get order by ID",
            description = "Retrieves complete order details using the order ID."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Order retrieved successfully",
                    content = @Content(
                            schema = @Schema(implementation = OrderResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Order not found",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    public ResponseEntity<OrderResponse> getOrderById(

            @Parameter(description = "Unique order ID", example = "100")
            @PathVariable Long orderId) {

        return ResponseEntity.ok(
                orderService.getOrderById(orderId)
        );
    }

    // Get Customer Order History
    @GetMapping("/customer/{customerId}")
    @Operation(
            summary = "Get customer order history",
            description = "Retrieves all orders belonging to a customer, sorted by creation date."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Customer orders retrieved successfully",
                    content = @Content(
                            schema = @Schema(
                                    implementation = OrderResponse.class
                            )
                    )
            )
    })
    public ResponseEntity<List<OrderResponse>> getOrdersByCustomerId(

            @Parameter(description = "Customer ID", example = "1")
            @PathVariable Long customerId) {

        List<OrderResponse> orders =
                orderService.getOrdersByCustomerId(customerId);

        return ResponseEntity.ok(orders);
    }

    // Get Order Status
    @GetMapping("/{orderId}/status")
    @Operation(
            summary = "Get order status",
            description = "Retrieves the current status of an order."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Order status retrieved successfully",
                    content = @Content(
                            schema = @Schema(
                                    implementation = OrderStatusResponse.class
                            )
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Order not found",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    public ResponseEntity<OrderStatusResponse> getOrderStatus(

            @Parameter(description = "Unique order ID", example = "100")
            @PathVariable Long orderId) {

        return ResponseEntity.ok(
                orderService.getOrderStatus(orderId)
        );
    }

    // Cancel Order
    @PostMapping("/{orderId}/cancel")
    @Operation(
            summary = "Cancel an order",
            description = "Cancels an eligible order and releases its reserved inventory."
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Order cancelled successfully",
                    content = @Content(
                            schema = @Schema(implementation = OrderResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Order not found",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "Order cannot be cancelled or inventory release failed",
                    content = @Content(
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    public ResponseEntity<OrderResponse> cancelOrder(

            @Parameter(description = "Unique order ID", example = "100")
            @PathVariable Long orderId) {

        return ResponseEntity.ok(
                orderService.cancelOrder(orderId)
        );
    }

    @PostMapping("/{orderId}/confirm")
    @Operation(summary = "Confirm order after successful payment")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Order confirmed successfully"),
            @ApiResponse(responseCode = "404", description = "Order not found"),
            @ApiResponse(responseCode = "409", description = "Order cannot be confirmed")
    })
    public ResponseEntity<OrderResponse> confirmOrder(
            @PathVariable Long orderId) {

        return ResponseEntity.ok(
                orderService.confirmOrder(orderId)
        );
    }
}
