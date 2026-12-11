package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Collects tool results during one chat turn so the UI can show show cards, Confirm cards and policy sources. */
public class ToolFindings {

    private final List<BookKaroTools.ShowOption> shows = Collections.synchronizedList(new ArrayList<>());
    private final List<PendingAction> actions = Collections.synchronizedList(new ArrayList<>());
    private final List<String> toolsUsed = Collections.synchronizedList(new ArrayList<>());
    private final List<String> sources = Collections.synchronizedList(new ArrayList<>());
    private final boolean recording;

    public ToolFindings() {
        this(true);
    }

    private ToolFindings(boolean recording) {
        this.recording = recording;
    }

    /** No-op instance for callers without a UI (MCP). */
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

    /** A policy section the answer was based on (shown as a source under the answer). */
    void addSource(String citation) {
        if (recording && !sources.contains(citation)) sources.add(citation);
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

    public List<String> sources() {
        return List.copyOf(sources);
    }
}
