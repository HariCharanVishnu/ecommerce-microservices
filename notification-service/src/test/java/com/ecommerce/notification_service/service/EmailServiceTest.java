package com.ecommerce.notification_service.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class EmailServiceTest {

    @Autowired
    private EmailService emailService;

    @Test
    void shouldSendTestEmail() {

        emailService.sendEmail(
                "YOUR_GMAIL_ADDRESS@gmail.com",
                "Ecommerce Notification SMTP Test",
                "SMTP configuration is working successfully!"
        );
    }
}