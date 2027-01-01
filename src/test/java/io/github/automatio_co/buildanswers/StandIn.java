// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import com.sun.net.httpserver.HttpServer;
import groovy.json.JsonSlurper;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Answers instead of automatio.ai, and keeps what was sent. */
final class StandIn implements AutoCloseable {
    final List<Map<?, ?>> questions = new CopyOnWriteArrayList<>();
    final List<String> keys = new CopyOnWriteArrayList<>();
    volatile int status = 200;
    volatile String state = "completed";
    private final HttpServer server;

    StandIn() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/agent", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            keys.add(exchange.getRequestHeaders().getFirst("Authorization"));
            String answer;
            if (exchange.getRequestMethod().equals("POST")) {
                questions.add((Map<?, ?>) new JsonSlurper().parseText(body));
                answer = "{\"jobId\":\"job-1\",\"status\":\"running\"}";
            } else {
                answer = "{\"jobId\":\"job-1\",\"status\":\"" + state + "\",\"result\":\"Use a newer plugin.\",\"creditsSpent\":31}";
            }
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/agent";
    }

    String goal() {
        return (String) questions.get(questions.size() - 1).get("goal");
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
