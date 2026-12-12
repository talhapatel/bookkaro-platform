package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.config.AssistantProperties;
import com.hungrycoders.bookkaro.assistant.tools.ToolFindings;
import com.hungrycoders.bookkaro.common.ratelimit.RateLimiter;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.common.security.Role;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The small deterministic rules around the LLM - cheap to test, and they matter most for safety. */
class AssistantRulesTest {

    @Test
    void onlyShortExactAnswersConfirmOrReject() {
        assertThat(ConfirmationIntent.of("Yes!")).isEqualTo(ConfirmationIntent.YES);
        assertThat(ConfirmationIntent.of("  go ahead ")).isEqualTo(ConfirmationIntent.YES);
        assertThat(ConfirmationIntent.of("no thanks")).isEqualTo(ConfirmationIntent.NO);
        // a new request, not an answer to the card:
        assertThat(ConfirmationIntent.of("yes but make it 3 seats")).isEqualTo(ConfirmationIntent.NONE);
        assertThat(ConfirmationIntent.of("cancel my booking for Sunday")).isEqualTo(ConfirmationIntent.NONE);
    }

    @Test
    void aFallbackModelStartsWithoutToolsFromTheFailedAttempt() throws Exception {
        var agent = mock(ChatAgent.class);
        var models = mock(AiModelService.class);
        var user = new AuthenticatedUser(42, "customer@example.com", "Customer", Role.CUSTOMER);
        when(agent.isAvailable()).thenReturn(true);
        when(models.resolve(null)).thenReturn("primary");
        when(models.smallerModelThan("primary")).thenReturn(Optional.of("fallback"));
        when(agent.ask(eq(user), eq("Pune"), eq("Can I get a refund?"), eq("42:chat"), any(), eq("primary")))
                .thenAnswer(call -> {
                    call.<ToolFindings>getArgument(4).used("searchPolicies");
                    throw new IllegalStateException("Primary model failed after requesting a policy");
                });
        when(agent.ask(eq(user), eq("Pune"), eq("Can I get a refund?"), eq("42:chat"), any(), eq("fallback")))
                .thenReturn("Refunds depend on the booking.");
        var service = new AssistantService(agent, null, null, null, null, null,
                CircuitBreakerRegistry.ofDefaults(), mock(RateLimiter.class), mock(AiDiagnostics.class), models,
                new AssistantProperties(null, 0, 0, 0, null, null), new SimpleMeterRegistry());

        var reply = service.chat(user, "chat", "Can I get a refund?", "Pune");

        assertThat(reply.answer()).isEqualTo("Refunds depend on the booking.");
        assertThat(reply.toolsUsed()).containsExactly("model:fallback");
    }

}
