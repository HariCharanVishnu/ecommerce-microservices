
package com.ecommerce.notification_service.service;

import com.ecommerce.notification_service.dto.NotificationEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {

    private final EmailService emailService;
    private final ObjectMapper objectMapper;

    public NotificationService(
            EmailService emailService,
            ObjectMapper objectMapper
    ) {
        this.emailService = emailService;
        this.objectMapper = objectMapper;
    }

    public void processNotification(String event) {

        try {
            NotificationEvent notification =
                    objectMapper.readValue(event, NotificationEvent.class);

            if (notification.getCustomerEmail() == null
                    || notification.getCustomerEmail().isBlank()) {
                System.out.println(
                        "Customer email is missing. Skipping notification."
                );
                return;
            }



            String subject = "E-Commerce Notification: "
                    + notification.getEventType();

            String message = notification.getMessage();

            if (message == null || message.isBlank()) {
                message = "Your order notification has been received.";
            }

            emailService.sendEmail(
                    notification.getCustomerEmail(),
                    subject,
                    message
            );

            System.out.println("Notification email sent successfully.");

        } catch (Exception exception) {
            throw new RuntimeException(
                    "Failed to process notification event",
                    exception
            );
        }
    }
}
