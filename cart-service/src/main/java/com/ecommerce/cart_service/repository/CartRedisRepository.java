
package com.ecommerce.cart_service.repository;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Map;

@Repository
public class CartRedisRepository {

    private static final String CART_KEY_PREFIX = "cart:";
    private static final Duration CART_TTL = Duration.ofDays(30);

    private final StringRedisTemplate redisTemplate;

    public CartRedisRepository(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private String getCartKey(Long customerId) {
        return CART_KEY_PREFIX + customerId;
    }

    // Add quantity to an existing product or create a new entry.
    public void addQuantity(Long customerId, Long productId, int quantity) {
        String key = getCartKey(customerId);

        redisTemplate.opsForHash().increment(
                key,
                productId.toString(),
                quantity
        );

        refreshExpiration(key);
    }

    // Set an exact quantity for a product.
    public void setQuantity(Long customerId, Long productId, int quantity) {
        String key = getCartKey(customerId);

        redisTemplate.opsForHash().put(
                key,
                productId.toString(),
                String.valueOf(quantity)
        );

        refreshExpiration(key);
    }

    // Retrieve all products and quantities in a customer's cart.
    public Map<Object, Object> getCart(Long customerId) {
        return redisTemplate.opsForHash().entries(
                getCartKey(customerId)
        );
    }

    // Check whether a product exists in the cart.
    public boolean containsProduct(Long customerId, Long productId) {
        return Boolean.TRUE.equals(
                redisTemplate.opsForHash().hasKey(
                        getCartKey(customerId),
                        productId.toString()
                )
        );
    }

    // Remove a particular product from the cart.
    public void removeProduct(Long customerId, Long productId) {
        String key = getCartKey(customerId);

        redisTemplate.opsForHash().delete(
                key,
                productId.toString()
        );

        removeExpirationIfEmpty(key);
    }

    // Remove all products from a customer's cart.
    public void clearCart(Long customerId) {
        redisTemplate.delete(getCartKey(customerId));
    }

    private void refreshExpiration(String key) {
        redisTemplate.expire(key, CART_TTL);
    }

    private void removeExpirationIfEmpty(String key) {
        Long size = redisTemplate.opsForHash().size(key);

        if (size != null && size == 0) {
            redisTemplate.delete(key);
        }
    }
}
