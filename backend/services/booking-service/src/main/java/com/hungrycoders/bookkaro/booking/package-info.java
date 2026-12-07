/**
 * BOOKING SERVICE - the heart of the system and the hardest part to get right.
 *
 * <ul>
 *   <li><b>Seat inventory</b>: one {@code ShowSeat} row per seat per show, built from the catalog's
 *       ShowScheduled event (event-carried state transfer, no shared tables).</li>
 *   <li><b>Holds</b>: seats are HELD for a few minutes while the customer pays. An atomic conditional
 *       UPDATE guarantees two people can never hold the same seat.</li>
 *   <li><b>Saga</b>: PaymentSucceeded -> confirm, hold expired -> compensate (refund).</li>
 *   <li><b>Pricing</b> (chain of rules + discount strategies) and <b>refund policy</b> (strategy).</li>
 * </ul>
 * Owns database booking_db (schema {@code booking}). Calls nobody synchronously; talks with Kafka events.
 */
package com.hungrycoders.bookkaro.booking;
