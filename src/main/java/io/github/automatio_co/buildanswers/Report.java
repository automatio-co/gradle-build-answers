// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** The two files of the plugin: what is sent, and what came back. */
final class Report {
    private final Path failure;
    private final Path answer;

    Report(Path folder) {
        failure = folder.resolve("last-failure.txt");
        answer = folder.resolve("answer.md");
    }

    Path failureFile() {
        return failure;
    }

    void keepFailure(String text) throws IOException {
        Files.createDirectories(failure.getParent());
        Files.write(failure, text.getBytes(StandardCharsets.UTF_8));
        Files.deleteIfExists(answer);
    }

    /** Sends the kept failure and waits. Returns what to show. */
    String ask(AutomatioClient client, String question, int waitMinutes) throws IOException, InterruptedException {
        String goal = Goal.build(question, new String(Files.readAllBytes(failure), StandardCharsets.UTF_8));
        // The same failure on the same day gets the answer it already has, and costs nothing twice.
        String id = "gradle-" + hash(goal + LocalDate.now(ZoneOffset.UTC));
        AutomatioClient.Answer result = client.ask(goal, id, waitMinutes);
        String text = result.text + "\n\n" + result.url + " (" + result.credits + " credits). "
                + "A language model wrote this: check it before you act on it.";
        Files.write(answer, (text + "\n").getBytes(StandardCharsets.UTF_8));
        return "\n" + text;
    }

    private static String hash(String text) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte part : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) {
                hex.append(String.format("%02x", part));
            }
            return hex.substring(0, 40);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
