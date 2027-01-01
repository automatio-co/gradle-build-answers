// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.util.List;
import java.util.stream.Collectors;
import javax.inject.Inject;
import org.gradle.api.Action;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.Directory;
import org.gradle.api.flow.FlowProviders;
import org.gradle.api.flow.FlowScope;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.compile.AbstractCompile;

/** Keeps the errors of a failed build, and asks an AI agent at automatio.ai about them when told to. */
public abstract class BuildAnswersPlugin implements Plugin<Project> {
    static final String TASK = "askAboutFailure";
    private static final String ID = "io.github.automatio-co.build-answers";

    @Inject
    protected abstract FlowScope getFlowScope();

    @Inject
    protected abstract FlowProviders getFlowProviders();

    @Override
    public void apply(Project project) {
        if (project != project.getRootProject()) {
            throw new GradleException("Apply " + ID + " to the root project: it looks at the whole build.");
        }
        BuildAnswersExtension settings = project.getExtensions().create("buildAnswers", BuildAnswersExtension.class);
        settings.getApiKey().convention(project.getProviders().environmentVariable("AUTOMATIO_API_KEY")
                .orElse(project.getProviders().gradleProperty("automatioApiKey")));
        settings.getAskOnFailure().convention(false);
        settings.getQuestion().convention(Goal.QUESTION);
        settings.getWaitMinutes().convention(15);
        settings.getEndpoint().convention("https://automatio.ai/api/v1/agent");
        Provider<Directory> folder = project.getLayout().getBuildDirectory().dir("reports/build-answers");

        Provider<ErrorOutput> errors = project.getGradle().getSharedServices()
                .registerIfAbsent("automatioBuildAnswers", ErrorOutput.class, service -> { });
        project.allprojects(each -> each.getTasks().configureEach(task -> {
            if (isCompiler(task)) {
                task.usesService(errors);
                task.doFirst(new Listen(errors));
            }
        }));

        project.getTasks().register(TASK, AskAboutFailure.class, task -> {
            task.setGroup("help");
            task.setDescription("Sends the errors of the last failed build to an AI agent at automatio.ai and shows its answer.");
            task.getFolder().set(folder);
            task.getApiKey().set(settings.getApiKey());
            task.getQuestion().set(settings.getQuestion());
            task.getWaitMinutes().set(settings.getWaitMinutes());
            task.getEndpoint().set(settings.getEndpoint());
        });

        getFlowScope().always(KeepFailure.class, flow -> {
            KeepFailure.Parameters parameters = flow.getParameters();
            parameters.getResult().set(getFlowProviders().getBuildWorkResult());
            parameters.getErrors().set(errors);
            parameters.getFolder().set(folder.map(directory -> directory.getAsFile().getPath()));
            parameters.getProjectFolder().set(project.getProjectDir().getPath());
            project.allprojects(each -> parameters.getBuildFolders()
                    .put(each.getPath(), each.getLayout().getBuildDirectory().map(directory -> directory.getAsFile().getPath())));
            parameters.getPlugins().set(project.provider(() -> versions(project)));
            parameters.getGradleVersion().set(project.getGradle().getGradleVersion());
            parameters.getHiddenNames().set(settings.getHiddenNames());
            parameters.getAskOnFailure().set(settings.getAskOnFailure());
            parameters.getApiKey().set(settings.getApiKey());
            parameters.getQuestion().set(settings.getQuestion());
            parameters.getWaitMinutes().set(settings.getWaitMinutes());
            parameters.getEndpoint().set(settings.getEndpoint());
        });
    }

    /** Their errors reach the console only: the exception of a Kotlin compiler says "see log for more details". */
    private static boolean isCompiler(Task task) {
        return task instanceof AbstractCompile || task.getName().matches("(compile|ksp|kapt)[A-Z].*");
    }

    /** The plugins of the build with their versions: a cause is often known for one version only. */
    private static List<String> versions(Project project) {
        return project.getAllprojects().stream()
                .flatMap(each -> each.getBuildscript().getConfigurations().getByName("classpath").getAllDependencies().stream())
                .filter(dependency -> dependency.getVersion() != null && !dependency.getName().startsWith(ID))
                .map(dependency -> name(dependency.getGroup(), dependency.getName()) + " " + dependency.getVersion())
                .distinct()
                .sorted()
                .limit(40)
                .collect(Collectors.toList());
    }

    private static String name(String group, String name) {
        // The marker of a plugin: org.springframework.boot:org.springframework.boot.gradle.plugin
        return name.endsWith(".gradle.plugin") ? name.substring(0, name.length() - ".gradle.plugin".length())
                : group + ":" + name;
    }

    /** Runs before the compiler starts, so that its errors are kept. */
    static final class Listen implements Action<Task> {
        private final Provider<ErrorOutput> errors;

        Listen(Provider<ErrorOutput> errors) {
            this.errors = errors;
        }

        @Override
        public void execute(Task task) {
            String path = task.getPath();
            ErrorOutput output = errors.get();
            task.getLogging().addStandardErrorListener(text -> output.add(path, text));
        }
    }
}
