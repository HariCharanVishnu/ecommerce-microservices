package com.ecommerce.order_service.entity;

public enum OrderStatus {

    PENDING,
    INVENTORY_RESERVED,
    PAYMENT_PENDING,
    CONFIRMED,
    CANCELLED,
    FAILED
}