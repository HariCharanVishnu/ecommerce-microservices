
package com.ecommerce.payment_service.repository;

import com.ecommerce.payment_service.entity.RazorpayWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RazorpayWebhookEventRepository
        extends JpaRepository<RazorpayWebhookEvent, String> {

    @Modifying
    @Query(value = """
            INSERT INTO razorpay_webhook_events (
                event_id,
                event_type,
                received_at
            )
            VALUES (
                :eventId,
                :eventType,
                CURRENT_TIMESTAMP
            )
            ON CONFLICT (event_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("eventId") String eventId,
            @Param("eventType") String eventType
    );

}
