package com.ecommerce.payment_service.client;

import com.ecommerce.payment_service.client.dto.OrderResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

@FeignClient(
        name = "order-service",
        url = "${services.order-service.url:}"
)
public interface OrderFeignClient {

    @GetMapping("/api/orders/{orderId}")
    OrderResponse getOrderById(@PathVariable("orderId") Long orderId);

    @PostMapping("/api/orders/{orderId}/confirm")
    void confirmOrder(@PathVariable("orderId") Long orderId);
}