
package com.ecommerce.payment_service.repository;

import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.enums.OutboxStatus;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderConfirmationOutboxRepository
        extends JpaRepository<OrderConfirmationOutbox, Long> {

    @Query(value = """
            SELECT *
            FROM order_confirmation_outbox
            WHERE status = :status
            AND next_retry_at <= :currentTime
            ORDER BY created_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OrderConfirmationOutbox> findPendingEventsForUpdate(
            @Param("status") String status,
            @Param("currentTime") LocalDateTime currentTime,
            @Param("batchSize") int batchSize
    );

    List<OrderConfirmationOutbox> findByStatusAndUpdatedAtBefore(
            OutboxStatus status,
            LocalDateTime cutoff
    );


    @Query(value = """
        SELECT *
        FROM order_confirmation_outbox
        WHERE status = 'PROCESSING'
        AND lease_until IS NOT NULL
        AND lease_until <= :currentTime
        ORDER BY lease_until ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<OrderConfirmationOutbox> findExpiredLeasesForUpdate(
            @Param("currentTime") LocalDateTime currentTime,
            @Param("batchSize") int batchSize
    );


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o
        FROM OrderConfirmationOutbox o
        WHERE o.id = :eventId
        """)
    Optional<OrderConfirmationOutbox> findByIdForUpdate(
            @Param("eventId") Long eventId
    );

    long countByPaymentId(Long paymentId);


}
