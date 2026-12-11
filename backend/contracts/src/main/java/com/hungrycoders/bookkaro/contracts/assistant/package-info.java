/**
 * CONTRACT of the assistant-service: everything other services may know about it.
 * <ul>
 *   <li>Events it publishes: PolicyDocumentChanged (topic "assistant-events"). Today only the assistant itself
 *       listens: an upload is saved with an outbox event, and the embedding runs when the event comes back
 *       from Kafka.</li>
 * </ul>
 */
package com.hungrycoders.bookkaro.contracts.assistant;
