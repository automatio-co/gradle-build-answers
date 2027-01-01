// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.gradle.api.services.BuildService;
import org.gradle.api.services.BuildServiceParameters;

/** What compilers wrote to the error output in this build. */
public abstract class ErrorOutput implements BuildService<BuildServiceParameters.None> {
    private static final int LIMIT = 8_000;

    private final Map<String, StringBuffer> texts = new ConcurrentHashMap<>();

    void add(String task, CharSequence text) {
        StringBuffer kept = texts.computeIfAbsent(task, path -> new StringBuffer());
        // The first errors count: the others often follow from them.
        if (kept.length() < LIMIT) {
            kept.append(text);
        }
    }

    String of(String task) {
        StringBuffer kept = texts.get(task);
        return kept == null ? "" : kept.toString();
    }
}
