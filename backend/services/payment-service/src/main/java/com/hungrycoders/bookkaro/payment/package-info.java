/**
 * PAYMENT SERVICE: takes money through pluggable gateways (mock card + mock UPI here;
 * Razorpay / Stripe adapters in real life) and announces the outcome with events.
 *
 * <pre>
 * controller/   PaymentController, PaymentWebhookController
 * service/      PaymentService (charge, complete)
 * gateway/      PaymentGateway port + adapters  (Strategy + Adapter + Circuit Breaker)
 * event/        RefundListener (saga compensation)      scheduler/  PaymentReconciliationJob
 * repository/   PaymentRepository     entity/  Payment, PaymentStatus     dto/  PaymentView
 * </pre>
 * Owns database payment_db (schema {@code payment}). Calls booking-service (BookingClient) before charging.
 */
package com.hungrycoders.bookkaro.payment;
