
package com.ecommerce.payment_service.controller;

import com.ecommerce.payment_service.dto.request.CreatePaymentRequest;
import com.ecommerce.payment_service.dto.request.VerifyPaymentRequest;
import com.ecommerce.payment_service.dto.response.PaymentResponse;
import com.ecommerce.payment_service.dto.response.PaymentStatusResponse;
import com.ecommerce.payment_service.dto.response.PaymentSummaryResponse;
import com.ecommerce.payment_service.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import com.ecommerce.payment_service.dto.RazorpayOrderResponse;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Validated
@Tag(name = "Payment Management", description = "APIs for payment creation, retrieval and tracking")
public class PaymentController {

    private final PaymentService paymentService;


    @PostMapping
    @Operation(summary = "Create a payment")
    public ResponseEntity<PaymentResponse> createPayment(
            @Valid @RequestBody CreatePaymentRequest request) {

        PaymentResponse response = paymentService.createPayment(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/razorpay-order")
    @Operation(summary = "Create a Razorpay payment order")
    public ResponseEntity<RazorpayOrderResponse> createRazorpayOrder(
            @Valid @RequestBody CreatePaymentRequest request) {

        RazorpayOrderResponse response =
                paymentService.createRazorpayOrder(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{paymentId}")
    @Operation(summary = "Get payment by ID")
    public ResponseEntity<PaymentResponse> getPaymentById(
            @PathVariable @Positive Long paymentId) {

        return ResponseEntity.ok(
                paymentService.getPaymentById(paymentId)
        );
    }

    @GetMapping("/number/{paymentNumber}")
    @Operation(summary = "Get payment by payment number")
    public ResponseEntity<PaymentResponse> getPaymentByNumber(
            @PathVariable String paymentNumber) {

        return ResponseEntity.ok(
                paymentService.getPaymentByNumber(paymentNumber)
        );
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "Get all payments for an order")
    public ResponseEntity<List<PaymentResponse>> getPaymentsByOrderId(
            @PathVariable @Positive Long orderId) {

        return ResponseEntity.ok(
                paymentService.getPaymentsByOrderId(orderId)
        );
    }

    @GetMapping("/customer/{customerId}")
    @Operation(summary = "Get customer payment history")
    public ResponseEntity<List<PaymentSummaryResponse>> getPaymentsByCustomerId(
            @PathVariable @Positive Long customerId) {

        return ResponseEntity.ok(
                paymentService.getPaymentsByCustomerId(customerId)
        );
    }

    @GetMapping("/{paymentId}/status")
    @Operation(summary = "Get payment status")
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(
            @PathVariable @Positive Long paymentId) {

        return ResponseEntity.ok(
                paymentService.getPaymentStatus(paymentId)
        );
    }

    @PostMapping("/verify")
    @Operation(summary = "Verify Razorpay payment signature")
    public ResponseEntity<PaymentResponse> verifyRazorpayPayment(
            @Valid @RequestBody VerifyPaymentRequest request) {

        PaymentResponse response =
                paymentService.verifyRazorpayPayment(request);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/webhook/razorpay")
    public ResponseEntity<String> handleRazorpayWebhook(
            @RequestBody String payload,
            @RequestHeader("X-Razorpay-Signature") String signature,
            @RequestHeader("X-Razorpay-Event-Id") String eventId
    ) {
        paymentService.handleRazorpayWebhook(payload, signature, eventId);
        return ResponseEntity.ok("Webhook received successfully");
    }
}
