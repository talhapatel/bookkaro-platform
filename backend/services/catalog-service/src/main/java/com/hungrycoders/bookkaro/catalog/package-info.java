/**
 * Catalog service: cities, venues, screens, seats, movies and shows.
 * <pre>
 * City 1--* Venue 1--* Screen 1--* Seat
 *                         |
 * Movie 1-----------------*-- Show
 * </pre>
 * Read-heavy and cached. Owns catalog_db (schema {@code catalog}). Publishes show events; does not call
 * booking-service.
 */
package com.hungrycoders.bookkaro.catalog;
