/**
 * Browser side of the hosted checkouts.
 *  - Razorpay: load checkout.js, open the popup with the order created by OUR server, then send the
 *    signed result back to our server for verification (never trust the browser alone).
 *  - Stripe: just redirect to the hosted page; Stripe sends the customer back to /checkout/... afterwards.
 */
const scripts = {}

function loadScript(src) {
  scripts[src] ??= new Promise((resolve, reject) => {
    const el = document.createElement('script')
    el.src = src
    el.onload = resolve
    el.onerror = () => reject(new Error('Could not load the payment window. Check your internet connection.'))
    document.body.appendChild(el)
  })
  return scripts[src]
}

/** Resolves with {razorpayOrderId, razorpayPaymentId, razorpaySignature}; rejects if the customer closes the popup. */
export async function openRazorpay(checkout, user) {
  await loadScript('https://checkout.razorpay.com/v1/checkout.js')
  return new Promise((resolve, reject) => {
    const popup = new window.Razorpay({
      key: checkout.keyId,                 // public key id; the secret stays on the server
      order_id: checkout.orderId,          // created by our backend -> amount cannot be tampered with
      amount: checkout.amount,
      currency: checkout.currency,
      name: 'BookKaro',
      description: checkout.description,
      prefill: { name: user?.name, email: user?.email },
      theme: { color: '#e11d48' },
      handler: (response) => resolve({
        razorpayOrderId: response.razorpay_order_id,
        razorpayPaymentId: response.razorpay_payment_id,
        razorpaySignature: response.razorpay_signature,
      }),
      modal: { ondismiss: () => reject(new Error('Payment window closed. Your seats are still held - you can try again.')) },
    })
    popup.on('payment.failed', (r) => console.info('Razorpay attempt failed (customer can retry in the popup):', r.error?.description))
    popup.open()
  })
}

export function redirectToStripe(checkout) {
  window.location.assign(checkout.redirectUrl)
}
