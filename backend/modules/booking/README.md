# booking module

Seat inventory, seat holds, pricing, bookings, cancellations and refunds - the heart of the app.

Same layout as every module - see [docs/CODE_STRUCTURE.md](../../../docs/CODE_STRUCTURE.md).

```
booking-api/
  api/               PUBLIC contract: the only thing other modules may use
      BookingCancelled, BookingCommands, BookingConfirmationFailed, BookingConfirmed, BookingExpired, BookingQueries
booking-core/
  config/            Spring configuration
      BookingPublicEndpoints
  controller/        REST endpoints
      BookingAdminController, BookingController
  dto/               response records returned by the API
      BookingViews
  entity/            JPA entities + enums
      BookedSeat, Booking, BookingStatus, Coupon, SeatStatus, ShowInfo, ShowSeat
  event/             reacts to other modules' events
      PaymentEventsListener, ShowInventoryProjector
  repository/        database access
      BookingRepository, CouponRepository, ShowInfoRepository, ShowSeatRepository
  rules/             pure business rules (no Spring)
      BestSeatFinder
  rules/pricing/     price calculation (chain of rules)
      ConvenienceFeeRule, CouponDiscountRule, DiscountStrategy, PriceBreakdown, PricingContext, PricingEngine, PricingRule, SeatPriceRule
  rules/refund/      refund policy
      RefundPolicy, RefundQuote, TieredRefundPolicy
  scheduler/         background jobs
      HoldExpiryScheduler
  service/           business use cases (start reading here)
      BookingCommandService, BookingQueryService, BookingService, OfferService, SeatMapService
  resources/db/migration/booking/   V30_0__booking_schema.sql
```
