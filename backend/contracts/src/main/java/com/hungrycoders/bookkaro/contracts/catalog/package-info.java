/**
 * CONTRACT of the catalog-service: everything other services may know about it.
 * <ul>
 *   <li>Events it publishes: ShowScheduled, ShowCancelled (topic "catalog-events")</li>
 *   <li>What others may ask it over HTTP: CatalogQueries -> CatalogClient</li>
 * </ul>
 * Its entities, repositories and services stay private inside catalog-service.
 */
package com.hungrycoders.bookkaro.contracts.catalog;
