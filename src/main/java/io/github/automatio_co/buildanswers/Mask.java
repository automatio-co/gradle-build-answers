// Copyright (c) 2027 Automatio OÜ
// SPDX-License-Identifier: MIT
package io.github.automatio_co.buildanswers;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Hides names, addresses and secrets in the usual places. It does not know every secret. */
final class Mask {
    private static final String HIDDEN = "…";
    private static final String SECRET_NAME =
            "token|secret|session|passw(?:or)?d|pwd|api[-_]?key|access[-_]?key|credentials?|authorization";

    private static final Pattern PUBLIC_HOST = Pattern.compile(
            "(^|\\.)(github\\.com|githubusercontent\\.com|gitlab\\.com|bitbucket\\.org|docker\\.io|docker\\.com|ghcr\\.io"
                    + "|quay\\.io|gcr\\.io|pkg\\.dev|mcr\\.microsoft\\.com|microsoft\\.com|nuget\\.org|npmjs\\.(org|com)|nodejs\\.org"
                    + "|yarnpkg\\.com|maven\\.org|apache\\.org|gradle\\.org|jetbrains\\.com|jitpack\\.io|google\\.com|android\\.com"
                    + "|pypi\\.org|pythonhosted\\.org|python\\.org|rubygems\\.org|crates\\.io|rust-lang\\.org|golang\\.org|go\\.dev"
                    + "|packagist\\.org|debian\\.org|ubuntu\\.com|alpinelinux\\.org|sonatype\\.org|spring\\.io|kotlinlang\\.org)$");

    private static final Pattern ASSIGNED = Pattern.compile(
            "((?:" + SECRET_NAME + ")[\\w-]*[\"']?\\s*[:=]\\s*[\"']?)(?:(?:bearer|basic)\\s+)?[^\\s\"',;&]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OPTION = Pattern.compile(
            "(--?[\\w-]*(?:" + SECRET_NAME + ")[\\w-]*\\s+)(?!-)\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern SCHEME =
            Pattern.compile("\\b(bearer|basic)\\s+[\\w+/=.~-]{8,}", Pattern.CASE_INSENSITIVE);
    private static final Pattern LOGIN_IN_URL = Pattern.compile("(?<=://)[^\\s/@]+@");
    private static final Pattern PARAMETER = Pattern.compile("([?&][^=&#\\s\"'<>]+)=[^&#\\s\"'<>]+");
    // The last part has no digits: webpack@5.61.0 names a version, and the version is what counts.
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@(?:[\\w-]+\\.)+[A-Za-z]{2,}\\b");
    private static final Pattern UUID =
            Pattern.compile("\\b[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern HASH = Pattern.compile("\\b[0-9a-f]{32,}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LONG_ID = Pattern.compile("\\b(?=[\\w-]*\\d)(?=[\\w-]*[A-Za-z])[\\w-]{40,}\\b");
    private static final Pattern KEY_BLOCK =
            Pattern.compile("-----BEGIN [A-Z ]+-----[\\s\\S]*?(-----END [A-Z ]+-----|$)");
    // A version can look the same (Chrome 120.0.6099.109): only private addresses, and others with a port or in a URL.
    private static final String OCTET = "(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)";
    private static final Pattern IP = Pattern.compile("(?<![\\w.-])(?!127\\.|0\\.0\\.0\\.0)"
            + "(?:(?:10|192\\.168|169\\.254|172\\.(?:1[6-9]|2\\d|3[01]))(?:\\." + OCTET + "){2,3}"
            + "|(?<=://)" + OCTET + "(?:\\." + OCTET + "){3}"
            + "|" + OCTET + "(?:\\." + OCTET + "){3}(?=:\\d))(?![\\w-]|\\.\\d)");
    private static final Pattern URL_HOST =
            Pattern.compile("\\b([a-z][a-z+.-]*://)([^\\s/\"'?#\\]),:]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOME =
            Pattern.compile("((?<![\\w.])/(?:home|Users)/|\\b[A-Za-z]:\\\\Users\\\\)[^/\\\\\\s:\"']+");

    private Mask() {
    }

    /** @param names names of this one build, and what stands in the text instead */
    static String hide(String text, Map<String, String> names) {
        String result = text;
        // The longest first: a longer name can start with a shorter one.
        List<String> own = names.keySet().stream()
                .filter(name -> name.length() > 2)
                .sorted(Comparator.comparingInt(String::length).reversed())
                .collect(Collectors.toList());
        for (String name : own) {
            result = Pattern.compile("(?<![\\w-])" + Pattern.quote(name) + "(?![\\w-])", Pattern.CASE_INSENSITIVE)
                    .matcher(result)
                    .replaceAll(names.get(name));
        }
        result = KEY_BLOCK.matcher(result).replaceAll(HIDDEN);
        result = LOGIN_IN_URL.matcher(result).replaceAll(HIDDEN + "@");
        result = ASSIGNED.matcher(result).replaceAll("$1" + HIDDEN);
        result = OPTION.matcher(result).replaceAll("$1" + HIDDEN);
        result = SCHEME.matcher(result).replaceAll("$1 " + HIDDEN);
        result = PARAMETER.matcher(result).replaceAll("$1=" + HIDDEN);
        result = EMAIL.matcher(result).replaceAll(HIDDEN);
        result = UUID.matcher(result).replaceAll(HIDDEN);
        result = HASH.matcher(result).replaceAll(HIDDEN);
        result = LONG_ID.matcher(result).replaceAll(HIDDEN);
        result = IP.matcher(result).replaceAll("IP");
        result = URL_HOST.matcher(result).replaceAll(Mask::hideHost);
        return HOME.matcher(result).replaceAll("$1USER");
    }

    private static String hideHost(MatchResult url) {
        String host = url.group(2).substring(url.group(2).indexOf('@') + 1).toLowerCase(Locale.ROOT);
        boolean shown = host.equals("ip") || host.equals("localhost") || host.equals("project_dir") || host.startsWith("127.")
                || PUBLIC_HOST.matcher(host).find();
        return Matcher.quoteReplacement(shown ? url.group() : url.group(1) + "host.example");
    }
}
