-- Policy documents uploaded by an admin (Admin > AI & RAG). Built-in documents stay in the jar
-- (resources/assistant/policies/*.md); both are chunked and indexed together.
create table assistant.policy_document (
    name       varchar(60)  primary key,     -- e.g. "food-and-beverages" (also the MCP resource name)
    title      varchar(120) not null,
    content    text         not null,        -- Markdown; "## " headings become RAG chunks
    created_at timestamptz  not null,
    updated_at timestamptz  not null
);
