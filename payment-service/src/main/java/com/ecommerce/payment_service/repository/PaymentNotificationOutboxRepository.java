
package com.ecommerce.payment_service.repository;

import com.ecommerce.payment_service.entity.PaymentNotificationOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

import java.util.List;

public interface PaymentNotificationOutboxRepository
        extends JpaRepository<PaymentNotificationOutbox, Long> {

    List<PaymentNotificationOutbox> findTop50ByStatusOrderByCreatedAtAsc(
            String status
    );

    @Modifying
    @Query(value = """
        UPDATE payment_notification_outbox
        SET status = 'PENDING',
            updated_at = CURRENT_TIMESTAMP
        WHERE status = 'PROCESSING'
          AND updated_at < :cutoffTime
        """, nativeQuery = true)
    int recoverStaleProcessingEvents(
            @Param("cutoffTime") LocalDateTime cutoffTime
    );

    @Query(value = """
        SELECT *
        FROM payment_notification_outbox
        WHERE status = :status
        ORDER BY created_at ASC
        LIMIT 50
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<PaymentNotificationOutbox> findAndLockPendingEvents(@Param("status") String status);
}
