# assistant module

Gen AI: the chat assistant (RAG + tool calling + human confirmation), smart search and the MCP server.

Same layout as every module - see [docs/CODE_STRUCTURE.md](../../../docs/CODE_STRUCTURE.md).

```
assistant-core/
  config/            Spring configuration
      AssistantConfig, AssistantProperties
  controller/        REST endpoints
      AiAdminController, AssistantController
  dto/               response records returned by the API
      AssistantReply
  entity/            JPA entities + enums
      PendingAction
  mcp/               MCP server: tools, resources, prompts
      BookKaroMcpServer
  rag/               RAG: documents, chunking, keyword + vector search
      KeywordKnowledgeBase, PgVectorKnowledgeBase, PolicyChunk, PolicyDocument, PolicyDocumentLoader, PolicyDocumentService, PolicyKnowledgeBase, RetrievedChunk, UpgradingKnowledgeBase
  repository/        database access
      JdbcChatMemoryRepository, PendingActionStore
  service/           business use cases (start reading here)
      ActionService, AiDiagnostics, AiModelService, AssistantService, ConfirmationIntent, SmartSearchService
  tools/             methods the LLM may call
      BookKaroTools, ToolFindings, ToolsFactory
  resources/db/migration/assistant/   V60_0__assistant_schema.sql, V60_1__assistant_pending_action.sql, V60_2__assistant_policy_document.sql
```
