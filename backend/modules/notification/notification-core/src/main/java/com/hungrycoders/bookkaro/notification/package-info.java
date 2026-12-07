/**
 * NOTIFICATION module: a pure event CONSUMER. It never gets called directly by other modules -
 * it just listens (<b>Observer</b> / publish-subscribe) and sends messages through channels.
 * This is the easiest module to extract first into a microservice. Owns schema {@code notification}.
 */
package com.hungrycoders.bookkaro.notification;
