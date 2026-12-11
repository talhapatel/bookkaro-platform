/**
 * Booking service.
 * <ul>
 *   <li>seat inventory: one ShowSeat per seat and show, built from catalog's ShowScheduled event</li>
 *   <li>holds: an atomic conditional update prevents two users from holding the same seat</li>
 *   <li>saga: confirm on PaymentSucceeded, compensate when the hold has expired</li>
 *   <li>pricing rules, discounts and refund policy</li>
 * </ul>
 * Owns booking_db. No synchronous calls to other services; communication is via Kafka.
 */
package com.hungrycoders.bookkaro.booking;
