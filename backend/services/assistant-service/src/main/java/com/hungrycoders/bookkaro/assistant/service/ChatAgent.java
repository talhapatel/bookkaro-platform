package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.config.AssistantProperties;
import com.hungrycoders.bookkaro.assistant.prompt.PromptTemplates;
import com.hungrycoders.bookkaro.assistant.rag.RetrievedChunk;
import com.hungrycoders.bookkaro.assistant.tools.ToolFindings;
import com.hungrycoders.bookkaro.assistant.tools.ToolsFactory;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import jakarta.annotation.PreDestroy;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

/**
 * Asks the AI model one question.
 * <ol>
 *   <li>builds the system prompt from prompts/chat-system.txt</li>
 *   <li>sends it with the earlier messages of this chat and the tools the model may call</li>
 *   <li>waits at most the configured timeout</li>
 *   <li>saves the question and answer in chat memory</li>
 * </ol>
 */
@Component
class ChatAgent {

    private static final DateTimeFormatter TODAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);

    private final ChatClient chat;   // null when no AI model is configured
    private final PromptTemplates prompts;
    private final ToolsFactory tools;
    private final ChatMemory memory;
    private final AssistantProperties props;
    private final Clock clock;
    private final ExecutorService calls = Executors.newVirtualThreadPerTaskExecutor();

    ChatAgent(ObjectProvider<ChatModel> chatModel, ObjectProvider<ChatClient.Builder> chatClientBuilder,
              PromptTemplates prompts, ToolsFactory tools, ChatMemory memory, AssistantProperties props, Clock clock) {
        this.chat = chatModel.getIfAvailable() == null ? null : chatClientBuilder.getObject().build();
        this.prompts = prompts;
        this.tools = tools;
        this.memory = memory;
        this.props = props;
        this.clock = clock;
    }

    boolean isAvailable() {
        return chat != null;
    }

    String ask(AuthenticatedUser user, String city, String question, List<RetrievedChunk> policies,
               String memoryKey, ToolFindings findings, String model) throws Exception {
        List<Message> history = memory.get(memoryKey);
        String systemPrompt = prompts.render("chat-system", Map.of(
                "today", TODAY.format(LocalDate.now(clock)),
                "customer", user.name(),
                "city", city == null || city.isBlank() ? "not chosen yet" : city,
                "policies", policyText(policies),
                "notes", notes(history)));
        List<Message> earlierTurns = history.stream().filter(m -> !(m instanceof SystemMessage)).toList();

        Future<String> call = calls.submit(() -> chat.prompt()
                .system(systemPrompt)
                .messages(earlierTurns)
                .user(question)
                .options(ToolCallingChatOptions.builder().model(model))
                .tools(tools.forChat(user.id(), memoryKey, findings))
                .call()
                .content());

        String answer = waitFor(call);
        if (answer == null || answer.isBlank()) throw new IllegalStateException("Empty answer from model");
        memory.add(memoryKey, List.of(new UserMessage(question), new AssistantMessage(answer.strip())));
        return answer.strip();
    }

    private String waitFor(Future<String> call) throws Exception {
        try {
            return call.get(props.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);   // really stop the slow request
            throw e;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static String policyText(List<RetrievedChunk> policies) {
        if (policies.isEmpty()) return "(nothing relevant - do not answer policy questions from memory)";
        return policies.stream()
                .map(p -> "[" + p.chunk().citation() + "]\n" + p.chunk().content())
                .collect(Collectors.joining("\n\n"));
    }

    /** Notes saved earlier in this chat, e.g. which shows were listed (see ChatContextStore). */
    private static String notes(List<Message> history) {
        String notes = history.stream().filter(SystemMessage.class::isInstance)
                .map(Message::getText).collect(Collectors.joining("\n"));
        return notes.isEmpty() ? "(none)" : notes;
    }

    @PreDestroy
    void shutdown() {
        calls.shutdownNow();
    }
}
