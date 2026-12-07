/**
 * COMMON LIBRARY (sometimes called a "microservice chassis").
 *
 * <p>The technical building blocks every BookKaro service needs, so each service only contains business code:
 * error model, JWT security, integration events + transactional outbox + Kafka, idempotency keys, caching,
 * circuit breakers, the service-to-service HTTP client and web plumbing.
 *
 * <p>Golden rule: NO business logic here. If you are tempted to put "Booking" or "Movie" in this library,
 * it belongs in a service instead. Keep it small: every change here means redeploying every service.
 */
package com.hungrycoders.bookkaro.common;
