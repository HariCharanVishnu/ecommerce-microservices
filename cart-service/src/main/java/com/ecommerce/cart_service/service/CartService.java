
package com.ecommerce.cart_service.service;

import com.ecommerce.cart_service.client.ProductFeignClient;
import com.ecommerce.cart_service.dto.AddToCartRequest;
import com.ecommerce.cart_service.dto.CartItemResponse;
import com.ecommerce.cart_service.dto.CartResponse;
import com.ecommerce.cart_service.dto.ProductResponse;
import com.ecommerce.cart_service.dto.UpdateCartItemRequest;
import com.ecommerce.cart_service.exception.CartItemNotFoundException;
import com.ecommerce.cart_service.exception.InactiveProductException;
import com.ecommerce.cart_service.exception.ProductNotFoundException;
import com.ecommerce.cart_service.repository.CartRedisRepository;

import feign.FeignException;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class CartService {

    private final CartRedisRepository cartRedisRepository;
    private final ProductFeignClient productFeignClient;

    public CartService(
            CartRedisRepository cartRedisRepository,
            ProductFeignClient productFeignClient) {
        this.cartRedisRepository = cartRedisRepository;
        this.productFeignClient = productFeignClient;
    }

    // Add a product to the customer's cart.
    public CartResponse addToCart(
            Long customerId,
            AddToCartRequest request) {

        ProductResponse product =
                validateProduct(request.getProductId());

        cartRedisRepository.addQuantity(
                customerId,
                product.getId(),
                request.getQuantity()
        );

        return getCart(customerId);
    }

    // Retrieve the customer's complete cart.
    public CartResponse getCart(Long customerId) {

        Map<Object, Object> cart =
                cartRedisRepository.getCart(customerId);

        List<CartItemResponse> items = new ArrayList<>();

        BigDecimal totalAmount = BigDecimal.ZERO;
        int totalItems = 0;

        for (Map.Entry<Object, Object> entry : cart.entrySet()) {

            Long productId =
                    Long.valueOf(entry.getKey().toString());

            Integer quantity =
                    Integer.valueOf(entry.getValue().toString());

            ProductResponse product = validateProduct(productId);

            CartItemResponse item = new CartItemResponse();

            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setSku(product.getSku());
            item.setBrand(product.getBrand());
            item.setUnitPrice(product.getPrice());
            item.setQuantity(quantity);

            BigDecimal subtotal = product.getPrice()
                    .multiply(BigDecimal.valueOf(quantity));

            item.setSubtotal(subtotal);

            items.add(item);

            totalAmount = totalAmount.add(subtotal);
            totalItems += quantity;
        }

        CartResponse response = new CartResponse();

        response.setCustomerId(customerId);
        response.setItems(items);
        response.setTotalItems(totalItems);
        response.setTotalAmount(totalAmount);

        return response;
    }

    // Update the quantity of an existing cart item.
    public CartResponse updateCartItem(
            Long customerId,
            Long productId,
            UpdateCartItemRequest request) {

        if (!cartRedisRepository.containsProduct(customerId, productId)) {
            throw new CartItemNotFoundException(
                    "Product not found in cart: " + productId
            );
        }

        validateProduct(productId);

        cartRedisRepository.setQuantity(
                customerId,
                productId,
                request.getQuantity()
        );

        return getCart(customerId);
    }

    // Remove a particular product from the cart.
    public CartResponse removeCartItem(
            Long customerId,
            Long productId) {

        if (!cartRedisRepository.containsProduct(customerId, productId)) {
            throw new CartItemNotFoundException(
                    "Product not found in cart: " + productId
            );
        }

        cartRedisRepository.removeProduct(customerId, productId);

        return getCart(customerId);
    }

    // Clear the customer's entire cart.
    public void clearCart(Long customerId) {
        cartRedisRepository.clearCart(customerId);
    }

    // Validate product existence and active status.
    private ProductResponse validateProduct(Long productId) {

        ProductResponse product;

        try {
            product = productFeignClient.getProductById(productId);

        } catch (FeignException.NotFound exception) {

            throw new ProductNotFoundException(
                    "Product not found: " + productId
            );
        }

        if (!product.isActive()) {
            throw new InactiveProductException(
                    "Product is currently inactive: " + productId
            );
        }

        return product;
    }
}
