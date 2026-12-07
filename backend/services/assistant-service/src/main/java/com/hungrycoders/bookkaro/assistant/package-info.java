/**
 * ASSISTANT SERVICE - the Gen AI part of BookKaro, built with Spring AI.
 *
 * <pre>
 * controller/   AssistantController (chat, confirm/reject, models), AiAdminController (documents, model downloads)
 * service/      AssistantService (the chat "agent"), ActionService (runs confirmed actions), AiModelService,
 *               SmartSearchService (structured output), AiDiagnostics
 * rag/          Retrieval-Augmented Generation: documents -> chunks -> keyword or pgvector search
 * tools/        Tool calling: the LLM asks OUR code for live data and can PREPARE a booking or cancellation
 * mcp/          The same tools + documents + prompt templates for external AI clients (MCP server)
 * repository/   chat memory + pending actions (plain JDBC)
 * entity/       PendingAction           dto/  AssistantReply           config/  beans + properties
 * </pre>
 * It talks to other services only through their contracts over HTTP (CatalogQueries, BookingQueries,
 * BookingCommands, PaymentCommands). The model may hold seats (they auto-expire) but money moves only
 * after a human confirms - in the chat UI, or in an MCP client that asks before a destructive tool.
 */
package com.hungrycoders.bookkaro.assistant;
