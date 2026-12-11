package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.service.ActionService;
import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import com.hungrycoders.bookkaro.assistant.repository.PendingActionStore;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.Channel;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.Session;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Builds {@link BookKaroTools} per caller. Chat and MCP share the same tools with a different session. */
@Component
public class ToolsFactory {

    private final CatalogQueries catalog;
    private final BookingQueries bookingQueries;
    private final BookingCommands bookingCommands;
    private final PendingActionStore actions;
    private final ActionService actionService;
    private final PolicyKnowledgeBase policies;
    private final Clock clock;

    ToolsFactory(CatalogQueries catalog, BookingQueries bookingQueries, BookingCommands bookingCommands,
                 PendingActionStore actions, ActionService actionService, PolicyKnowledgeBase policies, Clock clock) {
        this.catalog = catalog;
        this.bookingQueries = bookingQueries;
        this.bookingCommands = bookingCommands;
        this.actions = actions;
        this.actionService = actionService;
        this.policies = policies;
        this.clock = clock;
    }

    /** Tools for one chat turn of a signed-in user. */
    public BookKaroTools forChat(long userId, String conversationKey, ToolFindings findings) {
        return new BookKaroTools(this, new Session(userId, conversationKey, Channel.CHAT, findings));
    }

    /** Tools for one MCP call. userId is null for anonymous clients, which only get read-only tools. */
    public BookKaroTools forMcp(Long userId) {
        return new BookKaroTools(this, new Session(userId, "mcp:" + userId, Channel.MCP, ToolFindings.discard()));
    }

    CatalogQueries catalog() { return catalog; }
    BookingQueries bookingQueries() { return bookingQueries; }
    BookingCommands bookingCommands() { return bookingCommands; }
    PendingActionStore actions() { return actions; }
    ActionService actionService() { return actionService; }
    PolicyKnowledgeBase policies() { return policies; }
    Clock clock() { return clock; }
}
