# The AI assistant

The assistant is its own service: `backend/services/assistant-service`. It owns no movies or seats. To find shows or
hold seats it calls catalog-service and booking-service, like the website does.

## 1. Words you need

| Word | Meaning |
|---|---|
| **LLM** | the AI model. It writes text, but knows nothing about our shows or seats. |
| **Prompt** | what we send: a **system** message (rules) + the chat history + the question |
| **Tool** | a Java method the model may ask us to run, e.g. `findShowtimes` |
| **RAG** | Retrieval-augmented generation. The assistant retrieves relevant policy passages so the model can answer from BookKaro's rules. |
| **MCP** | a standard way to offer our tools to other AI apps (e.g. Claude Desktop) |

## 2. What happens when you send a message

```mermaid
sequenceDiagram
    actor Customer
    participant Web as React AssistantWidget
    participant API as Gateway and AssistantController
    participant Service as AssistantService
    participant Spring as ChatAgent and Spring AI
    participant LLM as Configured chat model
    participant Tools as BookKaroTools

    Customer->>Web: Send a message
    Web->>API: POST /api/v1/assistant/chat with JWT and conversation ID
    API->>Service: Pass authenticated user and message
    Service->>Service: Validate message and apply rate limit
    alt Exact yes or no with a pending action
        Service->>Service: ActionService confirms or rejects the owned action
        Service-->>Web: Action result
    else Regular chat with a model configured
        Service->>Spring: Start a model attempt
        Spring->>Spring: Load history and fill chat-system.txt
        Spring->>LLM: System prompt, chat history, question and tool schemas
        loop While the model requests a tool
            LLM-->>Spring: Tool name and arguments
            Spring->>Tools: Run the registered Java method
            Tools-->>Spring: Show data, prepared action or policy sections
            Spring->>LLM: Add tool result to this attempt
        end
        LLM-->>Spring: Final answer
        Spring->>Spring: Save question and answer in Postgres
        Spring-->>Service: Answer plus findings from this attempt
        Service-->>Web: Answer, show cards, confirmation cards and sources
    end
```

1. `AssistantService` handles validation, the rate limit and plain-text confirmations. The model-free confirmation path runs before ordinary chat.
2. `ChatAgent` sends the system prompt, recent conversation and available tools. Tool descriptions and parameter schemas tell the LLM what each tool can do. The rules in `chat-system.txt` tell it which tool to choose for a question.
3. The LLM returns a tool request when it needs data. Spring AI maps that request to a registered Java method and passes the result back to the LLM. The authenticated user ID comes from the server session bound by `ToolsFactory`.
4. If a model attempt fails, `AssistantService` can try the configured fallback with fresh tool results. If the failed attempt already prepared a booking or cancellation, it returns the existing confirmation card instead. With no model or successful attempt, the service returns an availability message.

## 3. The main classes

| Class | Job |
|---|---|
| `AssistantService` | the flow above: checks, pick model, fallback |
| `ChatAgent` | calls the chat model for a conversation (timeout, memory and tool execution) |
| `PromptTemplates` | loads a prompt file and fills the `{placeholders}` |
| `BookKaroTools` | the tools the model can call |
| `ActionService` | runs a confirmed action (pay, cancel). Plain Java, no AI. |
| `PolicyKnowledgeBase` | retrieves policy passages using pgvector or keyword search |
| `SmartSearchService` | turns "funny hindi movie in Pune" into search filters |
| `AiDiagnostics` | warms up the chat model with a fixed prompt and reports readiness |
| `BookKaroMcpServer` | offers the same tools over MCP |

```
assistant/
├── controller/   REST endpoints
├── service/      AssistantService, ChatAgent, ActionService, SmartSearchService
├── prompt/       PromptTemplates
├── tools/        BookKaroTools
├── rag/          PolicyKnowledgeBase, KeywordKnowledgeBase, documents
├── entity/       JPA entities: ChatMessage, PendingAction, PolicyDocumentEntity, PolicyChunkVector
├── repository/   Spring Data JPA repositories
└── mcp/          BookKaroMcpServer
```

## 4. Prompts live in text files

The prompts are not in Java code. They are in `src/main/resources/prompts/`:

| File | Used for | Placeholders |
|---|---|---|
| `chat-system.txt` | rules for the chat, and which tool to use for which question | `{today}`, `{customer}`, `{city}`, `{notes}` |
| `smart-search.txt` | turning a search sentence into filters | `{cities}`, `{languages}`, `{genres}` |

```java
String system = prompts.render("chat-system", Map.of(
        "today", today, "customer", name, "city", city, "notes", notes));
```

To change how the AI behaves, edit the text file. No Java change needed.

## 5. Tools: the AI can look things up and prepare a booking

| Tool | Kind | What it does |
|---|---|---|
| `searchMovies` | read | movies with upcoming shows (no times) |
| `findShowtimes` | read | shows for a city, movie and day. No day = next 7 days. Nothing on that day? It returns the next available shows with a note. |
| `searchPolicies` | read | the 1-2 policy sections that answer a question (RAG) |
| `checkSeatAvailability` | read | free seats per category |
| `myBookings` | read | your bookings (user comes from the login token, never from the AI) |
| `holdSeats` | **prepare** | holds the best seats for 8 minutes and creates a pending action |
| `requestCancellation` | **prepare** | works out the refund and creates a pending action |

### Safety: the AI prepares, you confirm

![The AI prepares, you confirm](images/diagrams/ai-prepare-confirm.png)

The chat tools can prepare an action. `ActionService` verifies ownership and executes it after the customer confirms through a card or a recognized short reply. A database status transition prevents two confirmations from both executing the same action. If a downstream response is lost, **Check action status** looks up the owned booking and recovers a confirmed or cancelled outcome without issuing another command.

**Never "not available" after checking one day.** If the customer asks about tonight and there's nothing,
`findShowtimes` returns the next shows with a note like "No shows on Fri 11 Dec. These are the next available
shows." So the AI can say "Nothing tonight, but it's on Sunday at 5 PM".

## 6. RAG: answers from our own policy documents

Documents: `src/main/resources/assistant/policies/*.md` (refunds, holds, tickets, offers, support), plus any an
admin uploads in **Admin → AI & RAG**.

### How a policy question reaches RAG

For a question such as “Do I get the convenience fee back if I cancel?”, the prompt guides the LLM to request `searchPolicies`. The tool sends the search text to `PolicyKnowledgeBase`. The LLM gets the selected passages as tool results, and the chat response includes the citations returned by the tool.

```mermaid
flowchart TD
    Ask["Customer asks about a refund"] --> LLM["Chat LLM requests searchPolicies"]
    LLM --> Tool["Spring AI calls BookKaroTools.searchPolicies"]
    Tool --> Search["PolicyKnowledgeBase"]
    Search --> Ready{"Embedding model available and every enabled document indexed?"}
    Ready -->|Yes| Query["Embed the question using the same model as the stored vectors"]
    Query --> SQL["PostgreSQL and pgvector rank matching sections"]
    Ready -->|No| Keywords["Rank enabled Markdown sections by keyword"]
    Query -->|Provider fails| Keywords
    SQL -->|No results or search fails| Keywords
    SQL -->|Matches| Passages["Return the highest-ranked passages"]
    Keywords --> Passages
    Passages --> Answer["Spring AI passes passages to the LLM for the answer"]
    Passages --> Sources["Chat UI displays the returned section names"]
```

Vector search uses pgvector cosine distance and filters to the configured model and enabled documents. Keyword search uses term frequency and inverse document frequency (TF-IDF) over enabled policy text. The admin page displays the current readiness-based search mode.

### How an admin stores and indexes a policy

```mermaid
sequenceDiagram
    actor Admin
    participant API as AiAdminController
    participant Docs as PolicyDocumentService
    participant DB as PostgreSQL
    participant Job as PolicyEmbeddingJob
    participant Model as Embedding provider
    participant Store as PolicyEmbeddingResultStore

    Admin->>API: Upload or replace a Markdown policy
    API->>Docs: Save policy and uploader
    Docs->>DB: Store original text with a new PENDING revision
    API-->>Admin: Return saved document status
    Note over Job: The scheduled job or Embed now starts indexing
    Job->>DB: Read the pending revision
    Job->>Job: Split Markdown into policy sections
    Job->>Model: Request one vector per section
    Model-->>Job: Vectors or provider error
    Job->>Store: Submit result for this revision
    Store->>DB: Lock and check the current document revision
    alt The document still matches the pending revision
        Store->>DB: Commit replacement vectors and EMBEDDED status, or record FAILED
        Store->>DB: Write an outbox event for an uploaded document
    else The document changed or was deleted
        Store-->>Job: Discard the old result
    end
```

- Built-in Markdown policies are copied to `assistant.policy_document` at startup. Admin uploads go into the same table. It holds the full text and the enabled flag.
- `PolicyEmbeddingJob` calls the embedding provider outside a database transaction. `PolicyEmbeddingResultStore` uses a short transaction to apply the result, so a late provider response cannot overwrite a newer upload.
- `assistant.policy_chunk` holds the indexed sections and vectors. The admin listing joins both tables to show actual vector counts. Disabling a policy excludes it from retrieval. Deleting an upload also deletes its vector rows.
- A text or model change queues new embeddings. For a failed document, correct the provider configuration if needed, then use **Embed now**. The uploader gets an inbox notification through the outbox when indexing succeeds or fails.

Tests: `PolicyVectorSearchIT` (the job embeds built-ins; upload → job → vectors → search finds it; switched off →
skipped; deleted → vectors gone; a failing API → `FAILED` + message + keyword fallback; Embed now), `AiAdminIT`
(built-ins in the table, on/off, the "no model" message), `PolicyVectorIndexTest` (the model name is sent),
`PolicyRetrievalTest` (keyword search), `BookKaroToolsTest` (sources only when `searchPolicies` was used).

## 7. Data saved with JPA

All in `assistant_db`, schema `assistant`:

| Entity | Table | What |
|---|---|---|
| `ChatMessage` | `chat_message` | last 12 messages of each chat, so memory survives restarts |
| `PendingAction` | `pending_action` | what the AI prepared, waiting for your confirm |
| `PolicyDocumentEntity` | `policy_document` | every policy document (built-in + uploaded): **original text**, on/off, embedding status |
| `PolicyChunkVector` | `policy_chunk` | each policy section + its **vector**, for search |

Repositories are normal Spring Data interfaces, e.g. `PendingActionRepository extends JpaRepository<PendingAction, UUID>`.
Tables are created by Flyway (`db/migration/assistant/`), and JPA checks they match (`ddl-auto: validate`).

## 8. Choosing the model

The assistant's defaults are in [application.yml](../backend/services/assistant-service/src/main/resources/application.yml). On the live server, keep assistant overrides together in the private Kubernetes Secret `assistant-settings`. Docker Compose reads its local overrides from `.env`.

| Setup | Values |
|---|---|
| Live Gemini chat and embeddings | `AI_CHAT_PROVIDER=openai`, `AI_EMBEDDING_PROVIDER=openai`, `OPENAI_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai`, `OPENAI_API_KEY`, `OPENAI_CHAT_MODEL`, `EMBEDDING_MODEL=gemini-embedding-001` |
| Local chat with Groq | `AI_CHAT_PROVIDER=openai`, `GROQ_API_KEY`. Set `AI_EMBEDDING_PROVIDER=ollama` separately for vector search. |
| Local chat and embeddings with Ollama | `COMPOSE_PROFILES=full,ollama`, `AI_CHAT_PROVIDER=ollama`, `AI_EMBEDDING_PROVIDER=ollama`, `EMBEDDING_MODEL=nomic-embed-text` |
| Keyword search | `AI_EMBEDDING_PROVIDER=none` |

Follow [Update settings](DEPLOY.md#update-settings) to apply changed values and restart the assistant. In **Admin → AI & RAG**, open a policy and check its **Embedded** status and vector count. Use **Embed now** to retry a failed document after correcting the provider settings. While documents wait for vectors, policy questions use keyword search and can still cite their source sections.

The chat header shows the provider, the model and a green/yellow light. You can pick a smaller model there.
No model set? The chat says the AI is off and the rest of the app works.

| Symptom | Fix |
|---|---|
| "AI is off" | no AI key set: see the table above |
| "The AI assistant isn't responding" | the provider is down or out of free quota; try another model or provider |
| very slow with Ollama | pick a smaller model in the chat header |

## 9. MCP: the same tools for other AI apps

`BookKaroMcpServer` offers the tools at `http://localhost:3000/api/v1/mcp` (`search_movies`, `find_showtimes`,
`hold_seats`, `confirm_action`, ...). Test it with `npx @modelcontextprotocol/inspector`
(transport: Streamable HTTP). Send `Authorization: Bearer <token>` for your own bookings.

## 10. Protection

| Risk | What we do |
|---|---|
| Abuse / cost | 12 messages a minute per user, max 500 characters |
| Slow model | 60 s timeout per model, then a smaller model; circuit breaker per model |
| Made-up answers | tools for live data, RAG for rules, "don't invent" rules in the prompt |
| Trick messages | the AI can't pay or cancel; user id comes from the login token |
| Privacy | card numbers never reach the AI |
