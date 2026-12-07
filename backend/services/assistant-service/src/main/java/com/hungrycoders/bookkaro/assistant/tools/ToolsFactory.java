package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.service.ActionService;
import com.hungrycoders.bookkaro.assistant.repository.PendingActionStore;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.Channel;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.Session;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * <b>Factory</b>: builds a {@link BookKaroTools} for one caller. The chat and the MCP server use the SAME
 * tool code - only the session (who + which channel) differs. Holds the shared dependencies so the tool
 * class itself stays small.
 */
@Component
public class ToolsFactory {

    private final CatalogQueries catalog;
    private final BookingQueries bookingQueries;
    private final BookingCommands bookingCommands;
    private final PendingActionStore actions;
    private final ActionService actionService;
    private final Clock clock;

    ToolsFactory(CatalogQueries catalog, BookingQueries bookingQueries, BookingCommands bookingCommands,
                 PendingActionStore actions, ActionService actionService, Clock clock) {
        this.catalog = catalog;
        this.bookingQueries = bookingQueries;
        this.bookingCommands = bookingCommands;
        this.actions = actions;
        this.actionService = actionService;
        this.clock = clock;
    }

    /** One chat turn of a signed-in customer. The findings feed the UI's show and confirm cards. */
    public BookKaroTools forChat(long userId, String conversationKey, ToolFindings findings) {
        return new BookKaroTools(this, new Session(userId, conversationKey, Channel.CHAT, findings));
    }

    /** One MCP tool call. userId is null for anonymous clients: they get the read-only tools' data only. */
    public BookKaroTools forMcp(Long userId) {
        return new BookKaroTools(this, new Session(userId, "mcp:" + userId, Channel.MCP, ToolFindings.discard()));
    }

    CatalogQueries catalog() { return catalog; }
    BookingQueries bookingQueries() { return bookingQueries; }
    BookingCommands bookingCommands() { return bookingCommands; }
    PendingActionStore actions() { return actions; }
    ActionService actionService() { return actionService; }
    Clock clock() { return clock; }
}
