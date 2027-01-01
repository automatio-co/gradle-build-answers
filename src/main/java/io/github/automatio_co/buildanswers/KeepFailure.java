// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.nio.file.Path;
import org.gradle.api.flow.BuildWorkResult;
import org.gradle.api.flow.FlowAction;
import org.gradle.api.flow.FlowParameters;
import org.gradle.api.logging.Logger;
import org.gradle.api.logging.Logging;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.services.ServiceReference;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Optional;

/** Runs at the end of each build. After a failure it writes down what the agent would be sent. */
public abstract class KeepFailure implements FlowAction<KeepFailure.Parameters> {
    private static final Logger LOG = Logging.getLogger(KeepFailure.class);

    /** What Gradle hands over. */
    public interface Parameters extends FlowParameters {
        @Input
        Property<BuildWorkResult> getResult();

        @ServiceReference
        Property<ErrorOutput> getErrors();

        @Input
        Property<String> getFolder();

        @Input
        Property<String> getProjectFolder();

        @Input
        MapProperty<String, String> getBuildFolders();

        @Input
        ListProperty<String> getPlugins();

        @Input
        Property<String> getGradleVersion();

        @Input
        SetProperty<String> getHiddenNames();

        @Input
        Property<Boolean> getAskOnFailure();

        @Input
        @Optional
        Property<String> getApiKey();

        @Input
        Property<String> getQuestion();

        @Input
        Property<Integer> getWaitMinutes();

        @Input
        Property<String> getEndpoint();
    }

    @Override
    public void execute(Parameters parameters) {
        Throwable failure = parameters.getResult().get().getFailure().orElse(null);
        if (failure == null) {
            return;
        }
        try {
            Material material = new Material(parameters);
            String text = material.describe(failure);
            if (text == null) {
                return;
            }
            Report report = new Report(Path.of(parameters.getFolder().get()));
            report.keepFailure(text);
            if (parameters.getAskOnFailure().get()) {
                LOG.quiet("\nAsking an AI agent at automatio.ai about this failure ...");
                LOG.quiet(report.ask(new AutomatioClient(parameters.getEndpoint().get(), parameters.getApiKey().getOrNull()),
                        parameters.getQuestion().get(), parameters.getWaitMinutes().get()));
            } else {
                LOG.lifecycle("\nTo ask an AI agent why: run the task {}. It sends this file to automatio.ai: {}",
                        BuildAnswersPlugin.TASK, report.failureFile());
            }
        } catch (Exception e) {
            // The build has failed already. Its own error is the one that counts.
            LOG.warn("Build Answers: {}", e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }
}
