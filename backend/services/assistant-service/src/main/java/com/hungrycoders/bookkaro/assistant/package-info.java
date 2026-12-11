/**
 * Assistant service (Spring AI).
 *
 * <pre>
 * controller/   chat, confirm/reject, model list; admin endpoints for documents and model downloads
 * service/      AssistantService (agent), ActionService (confirmed actions), AiModelService, SmartSearchService
 * rag/          document chunking and retrieval (keyword or pgvector)
 * tools/        tools for live data and for preparing bookings and cancellations
 * mcp/          the same tools, documents and prompts exposed over MCP
 * repository/   chat memory and pending actions (JDBC)
 * </pre>
 * Other services are reached only through their HTTP contracts. The model can hold seats (they expire), but
 * payments and cancellations require explicit user confirmation.
 */
package com.hungrycoders.bookkaro.assistant;
