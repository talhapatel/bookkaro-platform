/**
 * CATALOG SERVICE: everything a customer BROWSES before buying.
 *
 * <pre>
 * City 1--* Venue 1--* Screen 1--* Seat
 *                         |
 * Movie 1-----------------*-- Show (movie on a screen at a time, price per seat category)
 * </pre>
 * Read-heavy -> cached. Owns database catalog_db (schema {@code catalog}).
 * Announces new/cancelled shows with integration events; never calls booking-service.
 */
package com.hungrycoders.bookkaro.catalog;
