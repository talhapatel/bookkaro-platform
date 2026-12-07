/**
 * IDENTITY module (private implementation).
 *
 * <pre>
 * controller/   AuthController                     (HTTP)
 * service/      AuthService, UserDirectoryService  (use cases, transactions)
 * repository/   UserRepository                     (database)
 * entity/       User                               (the data)
 * config/       which endpoints are public
 * </pre>
 * Owns Postgres schema {@code identity}. No other module reads these tables.
 */
package com.hungrycoders.bookkaro.identity;
