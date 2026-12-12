# assistant-service (port 8086)

**Why a separate service:** Very different technology (LLMs) with heavy, unpredictable load. Isolated so a slow model never hurts booking. See docs/AI.md.

| | |
|---|---|
| Owns (database `assistant_db`) | chat memory, pending actions (AI prepared, human must confirm), RAG documents |
| Public API (through the gateway) | `POST /api/v1/assistant/chat`, `/actions/{id}/confirm|reject`, `/smart-search`, `/status`, `/models`; MCP at `/api/v1/mcp`; admin `/api/v1/admin/ai/**` |
| Internal API (service token only) | - |
| Publishes (Kafka) | Policy embedding results for uploader notifications |
| Listens to (Kafka) | - |
| Calls over HTTP | catalog (search), booking (hold, cancel, my bookings), payment (pay after Confirm) |
| Read first | `AssistantService` (AI first → smaller model → "AI not responding") → `ChatAgent` → `tools/BookKaroTools` → `service/ActionService` |

## Read the code

- Start with `service/AssistantService` for the chat flow. `ChatAgent` calls the model with the tools in `BookKaroTools`. `ActionService` handles confirmation before a booking action.
- For RAG, follow `rag/PolicyDocumentService` to save a policy, `PolicyEmbeddingJob` to index it, then `PolicyKnowledgeBase` to retrieve sections. `PolicyVectorIndex` searches pgvector. `KeywordKnowledgeBase` covers policies when vectors are unavailable.
- The service defaults live in [application.yml](src/main/resources/application.yml). On Kubernetes, keep the assistant provider and model overrides in `assistant-settings`. See the [AI guide](../../../docs/AI.md#8-choosing-the-model).

Test alone: `cd backend && ./mvnw -pl services/assistant-service -am verify` · in IntelliJ run
`AssistantServiceApplication` (see README.md, "Run a service from IntelliJ"). Design: docs/ARCHITECTURE.md.
