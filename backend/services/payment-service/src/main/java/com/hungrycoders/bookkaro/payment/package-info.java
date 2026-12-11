/**
 * Payment service: charges bookings through pluggable providers and publishes the outcome as events.
 *
 * <pre>
 * controller/   PaymentController, PaymentWebhookController
 * service/      PaymentService
 * gateway/      PaymentGateway and provider adapters
 * event/        RefundListener (saga compensation)
 * scheduler/    PaymentReconciliationJob
 * </pre>
 * Owns payment_db. Calls booking-service before charging.
 */
package com.hungrycoders.bookkaro.payment;
