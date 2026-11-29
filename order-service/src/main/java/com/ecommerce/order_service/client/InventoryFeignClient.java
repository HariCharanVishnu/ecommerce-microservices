package com.ecommerce.order_service.client;

import com.ecommerce.order_service.client.dto.ConfirmStockRequest;
import com.ecommerce.order_service.client.dto.ReleaseStockRequest;
import com.ecommerce.order_service.client.dto.ReserveStockRequest;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(
        name = "inventory-service",
        url = "${services.inventory-service.url:}"
)
public interface InventoryFeignClient {

    @PostMapping("/api/inventory/{productId}/reserve")
    void reserveStock(
            @PathVariable("productId") Long productId,
            @RequestBody ReserveStockRequest request
    );

    @PostMapping("/api/inventory/{productId}/release")
    void releaseStock(
            @PathVariable("productId") Long productId,
            @RequestBody ReleaseStockRequest request
    );

    @PostMapping("/api/inventory/{productId}/confirm")
    void confirmStock(
            @PathVariable("productId") Long productId,
            @RequestBody ConfirmStockRequest request
    );
}