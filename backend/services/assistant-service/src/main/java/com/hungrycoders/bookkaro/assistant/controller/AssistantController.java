package com.hungrycoders.bookkaro.assistant.controller;

import com.hungrycoders.bookkaro.assistant.service.ActionService;
import com.hungrycoders.bookkaro.assistant.service.AiModelService;
import com.hungrycoders.bookkaro.assistant.dto.AssistantReply;
import com.hungrycoders.bookkaro.assistant.service.AssistantService;
import com.hungrycoders.bookkaro.assistant.service.SmartSearchService;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/assistant")
class AssistantController {

    private final AssistantService assistant;
    private final SmartSearchService smartSearch;
    private final AiModelService models;

    AssistantController(AssistantService assistant, SmartSearchService smartSearch, AiModelService models) {
        this.assistant = assistant;
        this.smartSearch = smartSearch;
        this.models = models;
    }

    @GetMapping("/status")
    AssistantService.Status status() {
        return assistant.status();
    }

    /** Chat needs a signed-in user (tools can read "my bookings"; rate limits are per user). */
    @PostMapping("/chat")
    AssistantReply chat(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ChatRequest request) {
        return assistant.chat(user, request.conversationId(), request.message(), request.city(), request.model(),
                request.mode());
    }

    /** The "Confirm" button on a card the AI prepared. Plain Java runs the action - no LLM involved. */
    @PostMapping("/actions/{actionId}/confirm")
    ActionService.ActionResult confirm(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID actionId) {
        return assistant.confirmAction(user, actionId);
    }

    @PostMapping("/actions/{actionId}/reject")
    ActionService.ActionResult reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID actionId) {
        return assistant.rejectAction(user, actionId);
    }

    /** The chat's model picker: smaller models answer faster. */
    @GetMapping("/models")
    ModelsResponse models() {
        return new ModelsResponse(models.provider(), models.defaultModel(), models.models());
    }

    @DeleteMapping("/conversations/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void forget(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String conversationId) {
        assistant.forget(user, conversationId);
    }

    /** Natural-language movie search for the home page search bar (public, rate limited per IP). */
    @PostMapping("/smart-search")
    SmartSearchService.SmartSearchResult smartSearch(@Valid @RequestBody SearchRequest request,
                                                     HttpServletRequest http) {
        return smartSearch.search(request.query(), http.getRemoteAddr());
    }

    record ChatRequest(@Size(max = 64) String conversationId, @NotBlank @Size(max = 1000) String message,
                       @Size(max = 60) String city, @Size(max = 80) String model,
                       @jakarta.validation.constraints.Pattern(regexp = "^(auto|agent|guided)?$") String mode) {
    }

    record ModelsResponse(String provider, String defaultModel, List<AiModelService.ModelOption> models) {
    }

    record SearchRequest(@NotBlank @Size(max = 200) String query) {
    }
}
