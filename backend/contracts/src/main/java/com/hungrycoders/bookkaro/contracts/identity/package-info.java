/**
 * CONTRACT of the identity-service: everything other services may know about it.
 * <ul>
 *   <li>Events it publishes: UserRegistered (Kafka topic "identity-events")</li>
 *   <li>What others may ask it over HTTP: UserDirectory -> IdentityClient</li>
 * </ul>
 * Its entities, repositories and services stay private inside identity-service.
 */
package com.hungrycoders.bookkaro.contracts.identity;
