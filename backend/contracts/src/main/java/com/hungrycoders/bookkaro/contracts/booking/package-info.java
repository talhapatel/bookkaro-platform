/**
 * CONTRACT of the booking-service: everything other services may know about it.
 * <ul>
 *   <li>Events it publishes: BookingConfirmed, BookingCancelled, BookingExpired, BookingConfirmationFailed (topic "booking-events")</li>
 *   <li>What others may ask it over HTTP: BookingQueries + BookingCommands -> BookingClient</li>
 * </ul>
 * Its entities, repositories and services stay private inside booking-service.
 */
package com.hungrycoders.bookkaro.contracts.booking;
