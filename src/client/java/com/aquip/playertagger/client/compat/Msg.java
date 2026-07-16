package com.aquip.playertagger.client.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Version-independent styled text: an ordered list of coloured spans. Shared code
 * builds messages as {@code Msg} values and each version family converts them to the
 * game's {@code Text} type ({@code LiteralText} on 1.18, {@code Text.literal} later) —
 * keeping every Minecraft symbol out of the shared classes so the single jar loads on
 * all supported versions.
 */
public final class Msg {

    /** One run of text in a single colour. */
    public static final class Span {
        public final String text;
        public final TagColor color;

        Span(String text, TagColor color) {
            this.text = text;
            this.color = color;
        }
    }

    private final List<Span> spans;

    private Msg(List<Span> spans) {
        this.spans = spans;
    }

    public static Msg of(String text) {
        return of(text, TagColor.NONE);
    }

    public static Msg of(String text, TagColor color) {
        List<Span> spans = new ArrayList<>(1);
        spans.add(new Span(text, color));
        return new Msg(spans);
    }

    /** Returns a new message with {@code text} appended in {@code color}. */
    public Msg then(String text, TagColor color) {
        List<Span> next = new ArrayList<>(this.spans);
        next.add(new Span(text, color));
        return new Msg(next);
    }

    public List<Span> spans() {
        return Collections.unmodifiableList(spans);
    }

    /** The plain concatenated text, without colour information. */
    public String raw() {
        StringBuilder sb = new StringBuilder();
        for (Span span : spans) {
            sb.append(span.text);
        }
        return sb.toString();
    }
}
