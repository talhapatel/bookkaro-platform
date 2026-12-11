/**
 * Assistant service (Spring AI).
 *
 * <pre>
 * controller/   chat, confirm/reject, model list; admin endpoints for documents and model downloads
 * service/      AssistantService (the chat flow), ChatAgent (one AI call), ActionService (confirmed actions)
 * prompt/       PromptTemplates: loads src/main/resources/prompts/*.txt
 * rag/          policy documents and keyword search (TF-IDF)
 * tools/        tools for live data and for preparing bookings and cancellations
 * mcp/          the same tools, documents and prompts exposed over MCP
 * entity/       JPA entities: chat messages, pending actions, uploaded documents
 * repository/   Spring Data JPA repositories
 * </pre>
 * Other services are reached only through their HTTP contracts. The model can hold seats (they expire), but
 * payments and cancellations require explicit user confirmation.
 */
package com.hungrycoders.bookkaro.assistant;
