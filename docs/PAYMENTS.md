# Payments — sandbox, Razorpay and Stripe (test mode), explained simply

BookKaro supports three kinds of payment. All of them are **test mode** — no real money ever moves.

| Option | Needs an account? | What the customer sees | Best for |
|---|---|---|---|
| **Sandbox Card / UPI** (built in) | no | a form on our page; instant result | learning the saga, offline demos |
| **Razorpay** test mode | free Razorpay account (sign-up asks for an Indian phone number) | Razorpay's popup: card, UPI, netbanking, wallets | the real Indian checkout experience (like BookMyShow) |
| **Stripe** test mode | free Stripe account (works from the UK / anywhere) | redirect to Stripe's hosted page | if you can't create a Razorpay account |

Razorpay and Stripe appear on the checkout page **only when their test keys are set**.

---

## 1. The big idea: you never touch card numbers

With a hosted checkout, card details go **straight from the customer's browser to Razorpay/Stripe**.
Our servers only see an id and a status. That keeps us out of the heavy PCI-DSS compliance scope and is
how every real merchant works.

```mermaid
sequenceDiagram
    actor C as Customer (browser)
    participant UI as BookKaro React
    participant API as payment-service
    participant P as Razorpay / Stripe
    C->>UI: click Pay
    UI->>API: POST /api/v1/payments {method: RAZORPAY}
    API->>P: create order (amount in paise)  ← server decides the amount, never the browser
    P-->>API: order_id
    API-->>UI: INITIATED + checkout {keyId, orderId}
    UI->>P: open popup / redirect
    C->>P: enters card / UPI
    P-->>UI: payment_id + signature
    UI->>API: POST /payments/{id}/razorpay/verify
    API->>API: check HMAC signature with the SECRET key
    API-->>UI: SUCCEEDED → saga confirms the booking
    P--)API: webhook payment.captured (signed)  ← backup path, arrives even if the tab was closed
```

## 2. Three ways a payment can finish (and why we need all three)

| Path | When it helps | Code |
|---|---|---|
| **Browser callback** + signature check | normal case, instant | `PaymentController.verifyRazorpay`, `RazorpayGateway.verifyPaymentSignature` |
| **Webhook** from the provider | customer closed the tab, phone lost network | `PaymentWebhookController` |
| **Reconciliation job** (asks the provider every minute) | webhook lost too (no public URL in dev, server down) | `PaymentReconciliationJob` |

All three call the same idempotent `PaymentService.complete(...)`: whichever arrives first wins; the
others change nothing. Abandoned checkouts become FAILED after 40 minutes.

## 3. Signatures in one minute (HMAC)

Anyone on the internet can POST "payment succeeded" to our public webhook URL. So providers **sign**
their messages: `HMAC_SHA256(message, secret)`. Only Razorpay/Stripe and we know the secret; we recompute
the signature and compare.

| Message | Signed with | Header / field |
|---|---|---|
| Razorpay checkout result | `order_id + "|" + payment_id` with your **key secret** | `razorpay_signature` |
| Razorpay webhook | the **raw request body** with your **webhook secret** | `X-Razorpay-Signature` |
| Stripe webhook | `timestamp + "." + raw body` with `whsec_…` (rejected if older than 5 min) | `Stripe-Signature: t=…,v1=…` |

Details that matter (and are implemented in `Signatures` / the gateways):
- verify the **raw** body — re-serialised JSON has different bytes and a different signature;
- compare in **constant time** (`MessageDigest.isEqual`) so attackers can't guess byte by byte;
- the Stripe **timestamp** check stops "replay" of an old genuine message.

## 4. Money rules used here

- Amounts are sent in the **smallest unit**: ₹670.80 → `67080` paise. Never floating point (`double`) for money.
- The **server** creates the order with the amount from the database; the browser can't change it.
- The seat hold is 8 minutes, but a Stripe session lasts at least 30. If a payment completes after the
  hold expired, the booking saga **refunds it automatically** (`BookingConfirmationFailed` → `RefundListener`).
- Paying twice (two tabs) is recorded and the duplicate is **refunded by the saga** — we never reject money
  the provider already captured.
- Clicking *Pay* again reopens the **same** Razorpay order / Stripe page instead of creating a new one.

## 5. Set up Razorpay test mode (≈5 minutes)

1. Sign up at **dashboard.razorpay.com** (only email verification is needed for test mode).
2. Switch the dashboard to **Test Mode** (toggle at the top).
3. **Account & Settings → API Keys → Generate Key**. Copy `Key Id` (`rzp_test_…`) and `Key Secret`.
4. Put them in `bookkaro-platform/.env` (copy from `.env.example`):
   ```
   RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxx
   RAZORPAY_KEY_SECRET=xxxxxxxxxxxxxxxxxxxx
   ```
5. `docker compose up -d` again (it restarts payment-service with the new keys) → the checkout page now shows **🟦 Razorpay**.
6. Pay with test card **4111 1111 1111 1111** (any future expiry, any CVV; on the OTP screen choose *Success*)
   or UPI **success@razorpay** / **failure@razorpay**.

**Webhooks (optional):** Razorpay must reach your laptop, so expose it with a tunnel
(`ngrok http 3000` or `cloudflared tunnel --url http://localhost:3000` - the gateway routes `/api/v1/webhooks` to payment-service). In the dashboard:
**Webhooks → Add** → URL `https://<tunnel>/api/v1/webhooks/razorpay`, events **payment.captured** and
**order.paid**, type any secret → put the same text in `RAZORPAY_WEBHOOK_SECRET`.
Without webhooks everything still works through the browser callback and the reconciliation job.

## 6. Set up Stripe test mode (≈5 minutes)

1. Sign up at **dashboard.stripe.com** (no business verification needed for test mode).
2. **Developers → API keys**: copy the **Secret key** `sk_test_…` into `.env`:
   ```
   STRIPE_SECRET_KEY=sk_test_xxxxxxxxxxxxxxxx
   ```
3. `docker compose up -d` again → the checkout page shows **🟪 Stripe**.
4. Pay with **4242 4242 4242 4242**, any future date, any CVC. Declined card: **4000 0000 0000 0002**.
   3-D Secure challenge: **4000 0025 0000 3155**.
5. You are redirected back; the page asks payment-service to *refresh* the payment and the booking confirms.

**Webhooks (optional, no tunnel needed):** install the Stripe CLI, then
```bash
stripe login
stripe listen --forward-to localhost:3000/api/v1/webhooks/stripe
```
It prints `whsec_…` → put it in `STRIPE_WEBHOOK_SECRET` and run `docker compose up -d` again. Try `stripe trigger checkout.session.completed`.

> Currency: sessions are created in **INR** (`STRIPE_CURRENCY=inr`). If your Stripe account refuses INR,
> set `STRIPE_CURRENCY=gbp` — fine for testing, the number is then treated as pence.

## 7. Refunds

Cancelling a paid booking publishes `BookingCancelled`; `RefundListener` calls the refund API of **the
gateway that took the money** (`/v1/payments/{id}/refund` on Razorpay, `/v1/refunds` on Stripe), in paise,
for the amount the refund policy allows. You can see refunds in each dashboard's Test Mode.

## 8. How it's tested (no internet, no keys)

| Test | What it proves |
|---|---|
| `RazorpayGatewayTest`, `StripeGatewayTest` | exact HTTP requests (URL, auth header, amount in paise, form fields) via `MockRestServiceServer`; signature checks against values computed independently in Python; expired/tampered webhooks rejected |
| `PaymentReconciliationJobTest` | paid → completed, still pending → left alone, abandoned → failed |
| `HostedPaymentIT` | full flows against `FakePaymentProviders` (a tiny HTTP server pretending to be Razorpay + Stripe): popup + forged/genuine signature, webhook (incl. unsigned and duplicate), Stripe redirect + refresh, expired session, refund |

## 9. Production checklist (what a real launch adds)

- Live keys only in a secret manager; rotate them; separate test/live environments.
- Webhook endpoint on HTTPS, signature verification (done), event-id deduplication table, alerting on failures.
- Daily **settlement reconciliation**: compare provider reports with your payments table.
- Handle partial refunds, chargebacks/disputes, and payment-method-specific flows (UPI collect timeouts, 3-D Secure).
- PCI scope: keep using hosted checkout/elements so card data never touches your servers.
