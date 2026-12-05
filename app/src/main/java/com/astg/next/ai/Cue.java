package com.astg.next.ai;

/** One subtitle line with its time. */
public final class Cue {
    public final long startMs;
    public final long endMs;
    public final String text;

    public Cue(final long startMs, final long endMs, final String text) {
        this.startMs = startMs;
        this.endMs = endMs;
        this.text = text;
    }
}
