package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Collects what the tools did during ONE chat turn, so the UI can render more than text:
 * clickable show cards and "Confirm" cards for actions the AI prepared.
 */
public class ToolFindings {

    private final List<BookKaroTools.ShowOption> shows = Collections.synchronizedList(new ArrayList<>());
    private final List<PendingAction> actions = Collections.synchronizedList(new ArrayList<>());
    private final List<String> toolsUsed = Collections.synchronizedList(new ArrayList<>());
    private final boolean recording;

    public ToolFindings() {
        this(true);
    }

    private ToolFindings(boolean recording) {
        this.recording = recording;
    }

    /** For callers that render nothing (MCP): remember nothing. */
    public static ToolFindings discard() {
        return new ToolFindings(false);
    }

    public void addShows(List<BookKaroTools.ShowOption> found) {
        if (!recording) return;
        found.stream().limit(6 - Math.min(6, shows.size())).forEach(shows::add);
    }

    void addAction(PendingAction action) {
        if (recording) actions.add(action);
    }

    public void used(String tool) {
        if (recording) toolsUsed.add(tool);
    }

    public List<BookKaroTools.ShowOption> shows() {
        return List.copyOf(shows);
    }

    public List<PendingAction> actions() {
        return List.copyOf(actions);
    }

    public List<String> toolsUsed() {
        return List.copyOf(toolsUsed);
    }
}
