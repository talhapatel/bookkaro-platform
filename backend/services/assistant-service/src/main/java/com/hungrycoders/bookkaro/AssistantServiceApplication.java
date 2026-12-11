package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * assistant-service: the Gen AI assistant: chat agent with tool calling, RAG over policy documents, MCP server.
 *
 * <p>In the root package so component scanning picks up both this service and the common library.
 */
@SpringBootApplication
public class AssistantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantServiceApplication.class, args);
    }
}
