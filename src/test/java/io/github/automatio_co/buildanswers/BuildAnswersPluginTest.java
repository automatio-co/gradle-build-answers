// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs real builds with Gradle. */
class BuildAnswersPluginTest {
    private static final String GRADLE = System.getProperty("gradleVersion");

    private static final String KOTLIN = GRADLE.startsWith("8.") ? "2.1.21" : "2.5.0";
    private static final String REPOSITORY = System.getProperty("repository").replace('\\', '/');

    @TempDir
    Path folder;
    private StandIn automatio;

    @BeforeEach
    void start() throws IOException {
        automatio = new StandIn();
        write("settings.gradle", "pluginManagement { repositories { maven { url = uri('" + REPOSITORY + "') }; gradlePluginPortal() } }\n"
                + "rootProject.name = 'shop'\ninclude 'app'");
        write("build.gradle", "plugins { id 'io.github.automatio-co.build-answers' version '1.0.0' }\n"
                + "buildAnswers { endpoint = '" + automatio.url() + "'; hiddenNames = ['acme'] }\n");
        write("app/build.gradle", "plugins { id 'java' }\nrepositories { mavenCentral() }\n");
    }

    @AfterEach
    void stop() {
        automatio.close();
    }

    private void write(String file, String text) throws IOException {
        Path path = folder.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }

    private void append(String file, String text) throws IOException {
        Files.writeString(folder.resolve(file), Files.readString(folder.resolve(file)) + text);
    }

    private String kept() throws IOException {
        return Files.readString(folder.resolve("build/reports/build-answers/last-failure.txt"));
    }

    private GradleRunner gradle(String key, String... arguments) {
        List<String> all = new ArrayList<>(List.of(arguments));
        all.add("--configuration-cache");
        Map<String, String> environment = new HashMap<>(System.getenv());
        environment.remove("AUTOMATIO_API_KEY");
        if (key != null) {
            environment.put("AUTOMATIO_API_KEY", key);
        }
        return GradleRunner.create().withProjectDir(folder.toFile()).withGradleVersion(GRADLE)
                .withEnvironment(environment).withArguments(all);
    }

    @Test
    void asksAboutAnErrorOfTheCompiler() throws IOException {
        write("app/src/main/java/acme/Cart.java", "package acme;\nclass Cart { int total = \"12\"; }\n");
        for (String cache : List.of("Configuration cache entry stored", "Configuration cache entry reused")) {
            BuildResult failed = gradle(null, "build").buildAndFail();
            assertTrue(failed.getOutput().contains("run the task askAboutFailure"), failed.getOutput());
            assertTrue(failed.getOutput().contains(cache), failed.getOutput());
            assertTrue(kept().contains("error: incompatible types: String cannot be converted to int"), kept());
        }
        assertEquals(0, automatio.questions.size());
        assertTrue(kept().startsWith("Gradle " + GRADLE + ", Java "), kept());
        assertTrue(kept().contains("PROJECT_DIR"), kept());
        assertFalse(kept().contains(folder.toString()), kept());
        assertFalse(kept().contains("acme"), kept());
        assertEquals(1, kept().split("incompatible types", -1).length - 1, kept());

        BuildResult asked = gradle("aut_test_1", "askAboutFailure").build();
        assertTrue(asked.getOutput().contains("Use a newer plugin."), asked.getOutput());
        assertTrue(asked.getOutput().contains("https://automatio.ai/chat/job-1 (31 credits)"), asked.getOutput());
        assertTrue(automatio.goal().startsWith(Goal.QUESTION), automatio.goal());
        assertTrue(automatio.goal().endsWith(kept().strip()), automatio.goal());
        assertEquals(List.of("Bearer aut_test_1"), automatio.keys.stream().distinct().collect(java.util.stream.Collectors.toList()));

        gradle("aut_test_1", "askAboutFailure").build();
        assertEquals(1, automatio.questions.stream().map(question -> question.get("idempotencyKey")).distinct().count());
    }

    @Test
    void readsTheErrorsOfKotlin() throws IOException {
        write("app/build.gradle", "plugins { id 'org.jetbrains.kotlin.jvm' version '" + KOTLIN + "' }\nrepositories { mavenCentral() }\n");
        write("app/src/main/kotlin/Cart.kt", "class Cart { val total: Int = \"12\" }\n");
        gradle(null, "assemble").buildAndFail();
        assertTrue(kept().contains("type mismatch"), kept());
        assertTrue(kept().contains("Errors of :app:compileKotlin:\ne: file://"), kept());
        assertTrue(kept().contains("PROJECT_DIR/app/src/main/kotlin/Cart.kt:1:"), kept());
        assertTrue(kept().contains("Plugins: org.jetbrains.kotlin.jvm " + KOTLIN), kept());
    }

    @Test
    void readsFailedTests() throws IOException {
        append("app/build.gradle", "dependencies { testImplementation 'junit:junit:4.13.2' }\n");
        write("app/src/test/java/CartTest.java",
                "public class CartTest { @org.junit.Test public void adds() { org.junit.Assert.assertEquals(\"total of password=hunter2\", 3, 4); } }\n");
        gradle(null, "check").buildAndFail();
        assertTrue(kept().contains("Failed test CartTest > adds"), kept());
        assertTrue(kept().contains("expected:<3> but was:<4>"), kept());
        assertFalse(kept().contains("hunter2"), kept());
    }

    @Test
    void namesEveryDependencyThatIsMissing() throws IOException {
        append("app/build.gradle", "dependencies { implementation 'org.slf4j:slf4j-api:0.0.1'; implementation 'junit:junit:0.0.2' }\n");
        write("app/src/main/java/Cart.java", "class Cart { }\n");
        gradle(null, "build").buildAndFail();
        assertTrue(kept().contains("Could not find org.slf4j:slf4j-api:0.0.1"), kept());
        assertTrue(kept().contains("Could not find junit:junit:0.0.2"), kept());
    }

    @Test
    void asksAtOnceWhenToldTo() throws IOException {
        append("build.gradle", "buildAnswers { askOnFailure = true }\ntasks.register('deploy') { doLast { throw new IllegalStateException('port 80 is in use') } }\n");
        BuildResult failed = gradle("aut_test_1", "deploy").buildAndFail();
        assertTrue(failed.getOutput().contains("Use a newer plugin."), failed.getOutput());
        assertTrue(automatio.goal().contains("java.lang.IllegalStateException: port 80 is in use"), automatio.goal());
        assertFalse(failed.getOutput().contains("aut_test_1"), failed.getOutput());

        // Trouble with the question is one line. The error of the build stays the one that counts.
        automatio.status = 402;
        failed = gradle("aut_test_1", "deploy").buildAndFail();
        assertTrue(failed.getOutput().contains("Build Answers: The Automatio account has no credits left"), failed.getOutput());
        assertTrue(failed.getOutput().contains("port 80 is in use"), failed.getOutput());
    }

    @Test
    void saysWhatIsMissing() throws IOException {
        assertTrue(gradle("aut_test_1", "askAboutFailure").buildAndFail().getOutput().contains("There is no failed build to ask about yet"));
        append("build.gradle", "tasks.register('deploy') { doLast { throw new IllegalStateException('port 80 is in use') } }\n");
        gradle(null, "deploy").buildAndFail();
        String before = kept();
        assertTrue(gradle(null, "askAboutFailure").buildAndFail().getOutput().contains("No API key. Make one at"));
        automatio.status = 401;
        assertTrue(gradle("aut_test_1", "askAboutFailure").buildAndFail().getOutput().contains("The API key is wrong or was deleted"));
        automatio.status = 200;
        automatio.state = "failed";
        assertTrue(gradle("aut_test_1", "askAboutFailure").buildAndFail().getOutput().contains("The agent gave no answer (failed)"));
        // A question that failed is not the next thing to ask about.
        assertEquals(before, kept());
    }

    @Test
    void staysSilentWhenTheBuildWorks() throws IOException {
        write("app/src/main/java/Cart.java", "class Cart { }\n");
        BuildResult works = gradle(null, "build").build();
        assertFalse(works.getOutput().contains("askAboutFailure"), works.getOutput());
        assertFalse(Files.exists(folder.resolve("build/reports/build-answers")));
    }

    @Test
    void belongsToTheRootProject() throws IOException {
        write("build.gradle", "");
        write("app/build.gradle", "plugins { id 'io.github.automatio-co.build-answers' version '1.0.0' }\n");
        assertTrue(gradle(null, "help").buildAndFail().getOutput().contains("to the root project"));
    }
}
