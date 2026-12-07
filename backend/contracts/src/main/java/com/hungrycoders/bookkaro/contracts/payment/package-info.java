/**
 * CONTRACT of the payment-service: everything other services may know about it.
 * <ul>
 *   <li>Events it publishes: PaymentSucceeded, PaymentFailed, PaymentRefunded (topic "payment-events")</li>
 *   <li>What others may ask it over HTTP: PaymentCommands -> PaymentClient</li>
 * </ul>
 * Its entities, repositories and services stay private inside payment-service.
 */
package com.hungrycoders.bookkaro.contracts.payment;
