package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * assistant-service: the Gen AI assistant: chat agent with tool calling, RAG over policy documents, MCP server.
 *
 * <p>This class sits in the ROOT package {@code com.hungrycoders.bookkaro} on purpose: component scanning then
 * finds this service's own code ({@code ...assistant}) AND the shared building blocks of the common library
 * ({@code ...common}) - and nothing else, because no other service's code is on the classpath.
 */
@SpringBootApplication
public class AssistantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantServiceApplication.class, args);
    }
}
