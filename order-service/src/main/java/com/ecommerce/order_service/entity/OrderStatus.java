
package com.ecommerce.order_service.entity;

public enum OrderStatus {

    PENDING,
    INVENTORY_RESERVED,
    PAYMENT_PENDING,
    CONFIRMED,
    CANCELLED,
    FAILED;

    public boolean canTransitionTo(OrderStatus nextStatus) {
        return switch (this) {
            case PENDING ->
                    nextStatus == INVENTORY_RESERVED
                            || nextStatus == CANCELLED
                            || nextStatus == FAILED;

            case INVENTORY_RESERVED ->
                    nextStatus == PAYMENT_PENDING
                            || nextStatus == CANCELLED
                            || nextStatus == FAILED;

            case PAYMENT_PENDING ->
                    nextStatus == CONFIRMED
                            || nextStatus == CANCELLED
                            || nextStatus == FAILED;

            case CONFIRMED, CANCELLED, FAILED -> false;
        };
    }
}
