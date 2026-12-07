-- Hosted checkouts (Razorpay / Stripe): the provider's order/session id and what the browser needs to resume it.
alter table payment.payment add column provider_order_id varchar(100);
alter table payment.payment add column checkout_params text;
create index idx_payment_provider_order on payment.payment (provider_order_id);
create index idx_payment_initiated on payment.payment (status, created_at);

-- With hosted checkouts a customer can (rarely) pay twice, e.g. in two browser tabs. We now RECORD both
-- payments and let the saga refund the duplicate (BookingConfirmationFailed -> RefundListener),
-- instead of a unique index that would reject money the provider already captured.
drop index payment.uk_payment_one_success;
