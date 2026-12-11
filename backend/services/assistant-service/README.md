# assistant-service (port 8086)

**Why a separate service:** Very different technology (LLMs) with heavy, unpredictable load. Isolated so a slow model never hurts booking. See docs/AI.md.

| | |
|---|---|
| Owns (database `assistant_db`) | chat memory, pending actions (AI prepared, human must confirm), RAG documents |
| Public API (through the gateway) | `POST /api/v1/assistant/chat`, `/actions/{id}/confirm|reject`, `/smart-search`, `/status`, `/models`; MCP at `/api/v1/mcp`; admin `/api/v1/admin/ai/**` |
| Internal API (service token only) | - |
| Publishes (Kafka) | - |
| Listens to (Kafka) | - |
| Calls over HTTP | catalog (search), booking (hold, cancel, my bookings), payment (pay after Confirm) |
| Read first | `AssistantService` (AI first → smaller model → "AI not responding") → `ChatAgent` → `tools/BookKaroTools` → `service/ActionService` |

Test alone: `cd backend && ./mvnw -pl services/assistant-service -am verify` · in IntelliJ run
`AssistantServiceApplication` (see README.md, "Run a service from IntelliJ"). Design: docs/ARCHITECTURE.md.
