/**
 * SHARED KERNEL.
 *
 * <p>The small set of technical building blocks every module needs: error model,
 * security (JWT), integration events + transactional outbox, idempotency and web plumbing.
 *
 * <p>Golden rule: NO business logic here. If you are tempted to put "Booking" or "Movie"
 * in this module, it belongs in a business module instead. In a microservice world this
 * module becomes a small internal library (a "chassis") that every service depends on.
 */
package com.hungrycoders.bookkaro.common;
