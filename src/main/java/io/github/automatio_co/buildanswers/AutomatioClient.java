// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import groovy.json.JsonException;
import groovy.json.JsonOutput;
import groovy.json.JsonSlurper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Starts a question at automatio.ai and waits for its answer. */
final class AutomatioClient {
    /** What came back. */
    static final class Answer {
        final String text;
        final String url;
        final int credits;

        Answer(String text, String url, int credits) {
            this.text = text;
            this.url = url;
            this.credits = credits;
        }
    }

    private static final String KEYS = "https://automatio.ai/integrations?tab=api-keys";
    private static final Duration PAUSE = Duration.ofSeconds(5);

    private final String endpoint;
    private final String apiKey;
    // It takes the proxy of the build (systemProp.https.proxyHost) and follows no redirect, so the key goes to one address only.
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    AutomatioClient(String endpoint, String apiKey) throws IOException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IOException("No API key. Make one at " + KEYS + " with \"Agent runs\" ticked and put it into the "
                    + "environment variable AUTOMATIO_API_KEY or into automatioApiKey in ~/.gradle/gradle.properties.");
        }
        this.endpoint = endpoint;
        this.apiKey = apiKey.strip();
    }

    Answer ask(String goal, String id, int waitMinutes) throws IOException, InterruptedException {
        // The server answers a repeated id with the job it already started, so nothing runs twice.
        String job = String.valueOf(send(HttpRequest.newBuilder(URI.create(endpoint))
                .POST(HttpRequest.BodyPublishers.ofString(JsonOutput.toJson(Map.of("goal", goal, "idempotencyKey", id))))).get("jobId"));
        // It becomes a part of an address.
        if (!job.matches("[\\w-]{1,100}")) {
            throw new IOException("automatio.ai sent no id of a job.");
        }
        String url = "https://automatio.ai/chat/" + job;
        long until = System.nanoTime() + Duration.ofMinutes(waitMinutes).toNanos();
        while (System.nanoTime() < until) {
            Map<?, ?> state = send(HttpRequest.newBuilder(URI.create(endpoint + "/" + job)).GET());
            if ("completed".equals(state.get("status"))) {
                Object text = state.get("result") != null ? state.get("result") : state.get("resultWithheld");
                Object credits = state.get("creditsSpent");
                return new Answer(text == null ? "The answer is empty." : text.toString().strip(), url,
                        credits instanceof Number ? ((Number) credits).intValue() : 0);
            }
            if (!"running".equals(state.get("status"))) {
                throw new IOException("The agent gave no answer (" + state.get("status") + "): " + url);
            }
            Thread.sleep(PAUSE.toMillis());
        }
        throw new IOException("No answer after " + waitMinutes + " minutes. Look here later: " + url);
    }

    private Map<?, ?> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        HttpRequest ready = request.header("Authorization", "Bearer " + apiKey).header("Content-Type", "application/json")
                .header("Accept", "application/json").header("User-Agent", "gradle-build-answers").timeout(Duration.ofSeconds(30)).build();
        for (int attempt = 1; ; attempt++) {
            String problem;
            try {
                HttpResponse<String> response = http.send(ready, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status != 429 && status < 500) {
                    return parse(status, response.body());
                }
                problem = "automatio.ai has a problem or too many requests (" + status + ").";
            } catch (IOException e) {
                if (e instanceof Refused) {
                    throw e;
                }
                problem = "automatio.ai cannot be reached: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            if (attempt == 4) {
                throw new IOException(problem);
            }
            Thread.sleep(2_000L * attempt);
        }
    }

    private static Map<?, ?> parse(int status, String body) throws IOException {
        switch (status) {
            case 401:
                throw new Refused("The API key is wrong or was deleted. Make another one at " + KEYS);
            case 402:
                throw new Refused("The Automatio account has no credits left, or the key has reached its limit.");
            case 403:
                throw new Refused("This API key may not run the agent. Make one with \"Agent runs\" ticked at " + KEYS);
            default:
        }
        if (status < 200 || status >= 300) {
            throw new Refused("automatio.ai refused the question (" + status + ").");
        }
        try {
            Object answer = new JsonSlurper().parseText(body);
            if (answer instanceof Map) {
                return (Map<?, ?>) answer;
            }
        } catch (JsonException | IllegalArgumentException e) {
            throw new IOException("the answer is not JSON", e);
        }
        throw new IOException("the answer is not an object");
    }

    /** The same request would fail again. */
    private static final class Refused extends IOException {
        Refused(String message) {
            super(message);
        }
    }
}
