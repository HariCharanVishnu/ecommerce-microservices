
package com.ecommerce.cart_service.controller;

import com.ecommerce.cart_service.dto.AddToCartRequest;
import com.ecommerce.cart_service.dto.CartResponse;
import com.ecommerce.cart_service.dto.UpdateCartItemRequest;
import com.ecommerce.cart_service.service.CartService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    // Add a product to cart.
    @PostMapping("/{customerId}/items")
    public ResponseEntity<CartResponse> addToCart(
            @PathVariable Long customerId,
            @Valid @RequestBody AddToCartRequest request) {

        CartResponse response =
                cartService.addToCart(customerId, request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // Get customer's cart.
    @GetMapping("/{customerId}")
    public ResponseEntity<CartResponse> getCart(
            @PathVariable Long customerId) {

        return ResponseEntity.ok(
                cartService.getCart(customerId)
        );
    }

    // Update cart item quantity.
    @PutMapping("/{customerId}/items/{productId}")
    public ResponseEntity<CartResponse> updateCartItem(
            @PathVariable Long customerId,
            @PathVariable Long productId,
            @Valid @RequestBody UpdateCartItemRequest request) {

        return ResponseEntity.ok(
                cartService.updateCartItem(
                        customerId,
                        productId,
                        request
                )
        );
    }

    // Remove an individual cart item.
    @DeleteMapping("/{customerId}/items/{productId}")
    public ResponseEntity<CartResponse> removeCartItem(
            @PathVariable Long customerId,
            @PathVariable Long productId) {

        return ResponseEntity.ok(
                cartService.removeCartItem(customerId, productId)
        );
    }

    // Clear the entire cart.
    @DeleteMapping("/{customerId}")
    public ResponseEntity<Void> clearCart(
            @PathVariable Long customerId) {

        cartService.clearCart(customerId);

        return ResponseEntity.noContent().build();
    }
}
