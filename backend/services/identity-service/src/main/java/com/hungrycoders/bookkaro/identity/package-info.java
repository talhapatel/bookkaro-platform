/**
 * IDENTITY SERVICE (private implementation).
 *
 * <pre>
 * controller/   AuthController                     (HTTP)
 * service/      AuthService, UserDirectoryService  (use cases, transactions)
 * repository/   UserRepository                     (database)
 * entity/       User                               (the data)
 * config/       which endpoints are public
 * </pre>
 * Owns database identity_db (schema {@code identity}). No other service reads these tables.
 */
package com.hungrycoders.bookkaro.identity;
