// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;

/** Settings of the plugin, in the block {@code buildAnswers} of the root project. */
public interface BuildAnswersExtension {
    /** API key of automatio.ai. By default the environment variable AUTOMATIO_API_KEY or the Gradle property automatioApiKey. */
    Property<String> getApiKey();

    /** Asks about every failed build at once, for a CI server. Off by default: each question spends credits. */
    Property<Boolean> getAskOnFailure();

    /** What the agent is asked. */
    Property<String> getQuestion();

    /** Words to replace in the text that is sent, for example names of customers and of servers. */
    SetProperty<String> getHiddenNames();

    /** How long to wait for the answer. */
    Property<Integer> getWaitMinutes();

    /** Address of the API, for tests. */
    Property<String> getEndpoint();
}
