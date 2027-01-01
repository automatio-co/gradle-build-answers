// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.io.IOException;
import java.nio.file.Files;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;

/** Sends the errors of the last failed build to the agent and shows its answer. */
@UntrackedTask(because = "it asks a service on the web")
public abstract class AskAboutFailure extends DefaultTask {
    @Internal
    public abstract DirectoryProperty getFolder();

    @Internal
    public abstract Property<String> getApiKey();

    @Internal
    public abstract Property<String> getQuestion();

    @Internal
    public abstract Property<Integer> getWaitMinutes();

    @Internal
    public abstract Property<String> getEndpoint();

    @TaskAction
    void ask() throws InterruptedException {
        Report report = new Report(getFolder().get().getAsFile().toPath());
        if (!Files.exists(report.failureFile())) {
            throw new GradleException("There is no failed build to ask about yet: " + report.failureFile() + " does not exist.");
        }
        getLogger().lifecycle("Sending {} to automatio.ai. An answer takes a few minutes.", report.failureFile());
        try {
            getLogger().quiet(report.ask(new AutomatioClient(getEndpoint().get(), getApiKey().getOrNull()),
                    getQuestion().get(), getWaitMinutes().get()));
        } catch (IOException e) {
            throw new GradleException(e.getMessage(), e);
        }
    }
}
