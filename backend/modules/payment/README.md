# payment module

Takes payments through gateways (sandbox card/UPI, Razorpay, Stripe), webhooks, reconciliation.

Same layout as every module - see [docs/CODE_STRUCTURE.md](../../../docs/CODE_STRUCTURE.md).

```
payment-api/
  api/               PUBLIC contract: the only thing other modules may use
      PaymentCommands, PaymentFailed, PaymentMethod, PaymentRefunded, PaymentSucceeded
payment-core/
  config/            Spring configuration
      PaymentConfig, PaymentProperties
  controller/        REST endpoints
      PaymentController, PaymentWebhookController
  dto/               response records returned by the API
      PaymentView
  entity/            JPA entities + enums
      Payment, PaymentStatus
  event/             reacts to other modules' events
      RefundListener
  gateway/           one adapter per payment provider
      MockCardGateway, MockUpiGateway, PaymentGateway, PaymentGatewayRouter, Signatures
  gateway/razorpay/  Razorpay test-mode adapter
      RazorpayGateway
  gateway/stripe/    Stripe test-mode adapter
      StripeGateway
  repository/        database access
      PaymentRepository
  scheduler/         background jobs
      PaymentReconciliationJob
  service/           business use cases (start reading here)
      PaymentService
  resources/db/migration/payment/   V40_0__payment_schema.sql, V40_1__hosted_payments.sql
```
