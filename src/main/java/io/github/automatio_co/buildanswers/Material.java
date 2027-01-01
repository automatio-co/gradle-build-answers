// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/** Puts together what a person would paste into a question: versions, messages, errors of compilers, failed tests. */
final class Material {
    private static final int LIMIT = 20_000;
    private static final int MAX_TESTS = 5;
    private static final Pattern TASK = Pattern.compile("task '(:[^']+)'");

    private final KeepFailure.Parameters parameters;

    Material(KeepFailure.Parameters parameters) {
        this.parameters = parameters;
    }

    /** Null when the question itself failed: then the failure before it stays. */
    String describe(Throwable failure) {
        Set<String> messages = new LinkedHashSet<>();
        collect(failure, 0, messages);
        Set<String> tasks = new LinkedHashSet<>();
        for (String message : messages) {
            Matcher task = TASK.matcher(message);
            while (task.find()) {
                tasks.add(task.group(1));
            }
        }
        if (tasks.contains(":" + BuildAnswersPlugin.TASK)) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        text.append("Gradle ").append(parameters.getGradleVersion().get())
                .append(", Java ").append(System.getProperty("java.version"))
                .append(", ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.arch")).append('\n');
        List<String> plugins = parameters.getPlugins().get();
        if (!plugins.isEmpty()) {
            text.append("Plugins: ").append(String.join(", ", plugins)).append('\n');
        }
        text.append("\nWhat went wrong:\n").append(String.join("\n", messages)).append('\n');
        String said = text.toString();
        for (String task : tasks) {
            String errors = parameters.getErrors().get().of(task).strip();
            // Newer versions of Gradle repeat the errors of javac in the message.
            if (!errors.isEmpty() && !said.contains(errors.lines().findFirst().orElse(errors))) {
                text.append("\nErrors of ").append(task).append(":\n").append(errors).append('\n');
            }
            appendTests(task, text);
        }
        String all = text.length() > LIMIT ? text.substring(0, LIMIT) + "\n[...]" : text.toString();
        return Mask.hide(all.replace("\r", ""), names());
    }

    private Map<String, String> names() {
        Map<String, String> names = new LinkedHashMap<>();
        for (String name : parameters.getHiddenNames().get()) {
            names.put(name, "NAME");
        }
        String folder = parameters.getProjectFolder().get();
        names.put(folder, "PROJECT_DIR");
        names.put(folder.replace('\\', '/'), "PROJECT_DIR");
        return names;
    }

    private static void collect(Throwable problem, int depth, Set<String> messages) {
        if (problem == null || depth > 15 || messages.size() > 40) {
            return;
        }
        String message = problem.getMessage();
        // The name of a class from outside Gradle is often the part that can be looked up.
        boolean known = problem.getClass().getName().startsWith("org.gradle.");
        String line = message == null || message.isBlank() ? problem.getClass().getName()
                : known ? message.strip() : problem.getClass().getName() + ": " + message.strip();
        messages.add(line.length() > 6_000 ? line.substring(0, 6_000) + " [...]" : line);
        for (Throwable cause : causes(problem)) {
            collect(cause, depth + 1, messages);
        }
    }

    /** One problem can have several causes in Gradle, for example two dependencies that were not found. */
    private static List<Throwable> causes(Throwable problem) {
        List<Throwable> causes = new ArrayList<>();
        try {
            Object several = problem.getClass().getMethod("getCauses").invoke(problem);
            if (several instanceof Iterable) {
                for (Object cause : (Iterable<?>) several) {
                    if (cause instanceof Throwable) {
                        causes.add((Throwable) cause);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            causes.clear();
        }
        if (causes.isEmpty() && problem.getCause() != null) {
            causes.add(problem.getCause());
        }
        return causes;
    }

    /** Failed tests, from the files that Gradle writes for CI servers. */
    private void appendTests(String task, StringBuilder text) {
        int split = task.lastIndexOf(':');
        String folder = parameters.getBuildFolders().get().get(split == 0 ? ":" : task.substring(0, split));
        Path results = folder == null ? null : Path.of(folder, "test-results", task.substring(split + 1));
        if (results == null || !Files.isDirectory(results)) {
            return;
        }
        int shown = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(results, "TEST-*.xml")) {
            for (Path file : files) {
                NodeList failures = parse(file).getElementsByTagName("failure");
                for (int i = 0; i < failures.getLength(); i++) {
                    if (shown++ >= MAX_TESTS) {
                        text.append("\nMore tests failed.\n");
                        return;
                    }
                    Element failure = (Element) failures.item(i);
                    Element test = (Element) failure.getParentNode();
                    text.append("\nFailed test ").append(test.getAttribute("classname")).append(" > ").append(test.getAttribute("name"))
                            .append(":\n").append(start(failure.getTextContent())).append('\n');
                }
            }
        } catch (IOException | SAXException | ParserConfigurationException e) {
            text.append("\nThe results of the tests could not be read.\n");
        }
    }

    private static String start(String trace) {
        String[] lines = trace.strip().split("\n");
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < lines.length && i < 20 && kept.length() < 2_500; i++) {
            kept.append(lines[i]).append('\n');
        }
        return kept.toString().stripTrailing();
    }

    private static Element parse(Path file) throws IOException, SAXException, ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
    }
}
