package com.ecommerce.cart_service.exception;

public class InactiveProductException extends RuntimeException {

    public InactiveProductException(String message) {
        super(message);
    }
}