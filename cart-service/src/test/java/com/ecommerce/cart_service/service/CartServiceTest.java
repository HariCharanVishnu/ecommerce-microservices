
package com.ecommerce.cart_service.service;

import com.ecommerce.cart_service.client.ProductFeignClient;
import com.ecommerce.cart_service.dto.AddToCartRequest;
import com.ecommerce.cart_service.dto.CartResponse;
import com.ecommerce.cart_service.dto.ProductResponse;
import com.ecommerce.cart_service.dto.UpdateCartItemRequest;
import com.ecommerce.cart_service.repository.CartRedisRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRedisRepository cartRedisRepository;

    @Mock
    private ProductFeignClient productFeignClient;

    @InjectMocks
    private CartService cartService;

    private ProductResponse product;

    @BeforeEach
    void setUp() {
        product = new ProductResponse();
        product.setId(2L);
        product.setName("Dell Inspiron");
        product.setSku("LAPTOP-001");
        product.setBrand("Dell");
        product.setPrice(new BigDecimal("100.00"));
        product.setActive(true);
    }

    @Test
    void addToCart_shouldAddProductSuccessfully() {
        AddToCartRequest request = new AddToCartRequest();
        request.setProductId(2L);
        request.setQuantity(2);

        when(productFeignClient.getProductById(2L)).thenReturn(product);

        Map<Object, Object> cart = new HashMap<>();
        cart.put("2", "2");

        when(cartRedisRepository.getCart(1L)).thenReturn(cart);

        CartResponse response = cartService.addToCart(1L, request);

        assertEquals(1L, response.getCustomerId());
        assertEquals(2, response.getTotalItems());
        assertEquals(new BigDecimal("200.00"), response.getTotalAmount());
        assertEquals(1, response.getItems().size());

        verify(cartRedisRepository).addQuantity(1L, 2L, 2);
    }

    @Test
    void getCart_shouldReturnCartSuccessfully() {
        Map<Object, Object> cart = new HashMap<>();
        cart.put("2", "3");

        when(cartRedisRepository.getCart(1L)).thenReturn(cart);
        when(productFeignClient.getProductById(2L)).thenReturn(product);

        CartResponse response = cartService.getCart(1L);

        assertEquals(3, response.getTotalItems());
        assertEquals(new BigDecimal("300.00"), response.getTotalAmount());
        assertEquals(1, response.getItems().size());
    }

    @Test
    void updateCartItem_shouldUpdateQuantitySuccessfully() {
        UpdateCartItemRequest request = new UpdateCartItemRequest();
        request.setQuantity(4);

        when(cartRedisRepository.containsProduct(1L, 2L)).thenReturn(true);
        when(productFeignClient.getProductById(2L)).thenReturn(product);

        Map<Object, Object> cart = new HashMap<>();
        cart.put("2", "4");

        when(cartRedisRepository.getCart(1L)).thenReturn(cart);

        CartResponse response = cartService.updateCartItem(1L, 2L, request);

        assertEquals(4, response.getTotalItems());
        assertEquals(new BigDecimal("400.00"), response.getTotalAmount());

        verify(cartRedisRepository).setQuantity(1L, 2L, 4);
    }

    @Test
    void removeCartItem_shouldRemoveProductSuccessfully() {
        when(cartRedisRepository.containsProduct(1L, 2L)).thenReturn(true);
        when(cartRedisRepository.getCart(1L)).thenReturn(new HashMap<>());

        CartResponse response = cartService.removeCartItem(1L, 2L);

        assertTrue(response.getItems().isEmpty());
        assertEquals(0, response.getTotalItems());
        assertEquals(BigDecimal.ZERO, response.getTotalAmount());

        verify(cartRedisRepository).removeProduct(1L, 2L);
    }

    @Test
    void clearCart_shouldClearCustomerCart() {
        cartService.clearCart(1L);

        verify(cartRedisRepository).clearCart(1L);
    }
}
