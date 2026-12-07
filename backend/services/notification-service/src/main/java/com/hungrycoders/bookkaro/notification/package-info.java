/**
 * NOTIFICATION SERVICE: a pure event CONSUMER. It never gets called directly by other services -
 * it just listens (<b>Observer</b> / publish-subscribe) and sends messages through channels.
 * The loosest-coupled service of all. Owns database notification_db (schema {@code notification}).
 */
package com.hungrycoders.bookkaro.notification;
