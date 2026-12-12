package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Collects tool results for one model attempt. Access is shared by tool execution and the reply builder. */
public class ToolFindings {

    private static final int MAX_SHOWS = 6;

    private final List<BookKaroTools.ShowOption> shows = new ArrayList<>();
    private final List<PendingAction> actions = new ArrayList<>();
    private final List<String> toolsUsed = new ArrayList<>();
    private final Set<String> sources = new LinkedHashSet<>();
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

    public synchronized void addShows(List<BookKaroTools.ShowOption> found) {
        if (!recording) return;
        int count = Math.min(MAX_SHOWS - shows.size(), found.size());
        shows.addAll(found.subList(0, count));
    }

    synchronized void addAction(PendingAction action) {
        if (recording) actions.add(action);
    }

    public synchronized void used(String tool) {
        if (recording) toolsUsed.add(tool);
    }

    /** Records a section returned by the policy tool. The UI shows each source once. */
    synchronized void addSource(String citation) {
        if (recording) sources.add(citation);
    }

    public synchronized List<BookKaroTools.ShowOption> shows() {
        return List.copyOf(shows);
    }

    public synchronized List<PendingAction> actions() {
        return List.copyOf(actions);
    }

    public synchronized List<String> toolsUsed() {
        return List.copyOf(toolsUsed);
    }

    public synchronized List<String> sources() {
        return List.copyOf(sources);
    }
}
