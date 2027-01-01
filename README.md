# Build Answers for Gradle

[![CI](https://github.com/automatio-co/gradle-build-answers/actions/workflows/ci.yml/badge.svg)](https://github.com/automatio-co/gradle-build-answers/actions/workflows/ci.yml)

A Gradle plugin for the moment after `BUILD FAILED`. It keeps the errors of the failed build in a file. When you run `./gradlew askAboutFailure`, an AI agent at [automatio.ai](https://automatio.ai), a large language model with a web search, reads that file, looks through documentation, release notes and issue trackers for your versions, and tells you the likely cause and the fix, with links.

**Nothing is sent before you run that task**, unless you switch on `askOnFailure`. You can read the file first: it is exactly what leaves your computer. Passwords, tokens, mail addresses, private addresses and host names are replaced in the usual places. That does not find every secret. Your source code is not sent, apart from the lines a compiler or a test quotes in its error. The answer comes from a language model and can be wrong: check it before you act on it.

## Example

Spring Boot 3.1 with Gradle 9:

```
$ ./gradlew build
> Task :bootJar FAILED

To ask an AI agent why: run the task askAboutFailure. It sends this file to automatio.ai: build/reports/build-answers/last-failure.txt

* What went wrong:
Execution failed for task ':bootJar' (registered by plugin 'org.springframework.boot').
> 'java.lang.Integer org.gradle.api.file.CopyProcessingSpec.getDirMode()'
```

```
$ ./gradlew askAboutFailure
```

The answer of that run on 1 January 2027, shortened at the marks (1 min 54 s, 156 credits):

> **Cause.** Gradle 9.0 removed the long-deprecated Unix-mode file-permission API, including `CopyProcessingSpec.getDirMode()` ([9.0 upgrade guide](https://docs.gradle.org/current/userguide/upgrading_major_version_9.html#api_changes)). Spring Boot's 3.1.x plugin still references it: in 3.1.12, `BootArchiveSupport` [...] passes `copySpec::getDirMode` as a fallback `Supplier` ([3.1.12 source](https://github.com/spring-projects/spring-boot/blob/v3.1.12/spring-boot-project/spring-boot-tools/spring-boot-gradle-plugin/src/main/java/org/springframework/boot/gradle/tasks/bundling/BootArchiveSupport.java)). [...]
>
> **Fix** — either:
>
> 1. Keep Boot 3.1.12 and run the latest Gradle 8.x (works on Java 21): `./gradlew wrapper --gradle-version 8.14.9` [...]
> 2. Keep Gradle 9.9.4 and upgrade Spring Boot: Gradle 9 is officially supported from Boot 4.0 [...]

## Setup

In the `build.gradle.kts` of the **root** project:

```kotlin
plugins {
    id("io.github.automatio-co.build-answers") version "1.0.0"
}
```

Then make a key at [automatio.ai](https://automatio.ai) under Settings, API keys, with "Agent runs" ticked. Put it into the environment variable `AUTOMATIO_API_KEY`, or into `automatioApiKey=...` in `~/.gradle/gradle.properties`, never into a file of the project. It is free to start, with 1,000 credits and no card; paid plans start at $18 a month.

## What is kept

`build/reports/build-answers/last-failure.txt` holds:

- the versions of Gradle, Java and the plugins of the build, and the operating system
- the messages of the failure with all its causes
- the errors of the compilers of the failed tasks (Java, Kotlin, Groovy, Scala, KSP, kapt)
- the first five failed tests with the start of their traces
- at most 20,000 characters in all

The answer is in `answer.md` beside it. The same failure asked about twice on one day gets the same answer and costs nothing again.

## Settings

All of them are optional.

```kotlin
buildAnswers {
    hiddenNames = setOf("acme", "build-server-07")   // words to replace in the text
    question = "Why did this Gradle build fail? Answer in German."
    waitMinutes = 15
    askOnFailure = providers.environmentVariable("CI").map { true }.orElse(false)
}
```

`askOnFailure` asks about **every** failed build at once and prints the answer at its end, for a CI server. It is off by default, because each new failure spends credits and the build waits for the answer. Trouble with the question never changes the result of the build.

## Good to know

- Works with Gradle 8.1 and newer, on Java 11 and newer. Tested in real builds with Gradle 8.1, 8.5, 8.14 and 9.9 on Linux, and with 9.9 on macOS and Windows.
- Supports the configuration cache. It does not support isolated projects yet.
- Compile tasks get one more action, so their keys in the build cache differ from those of a build without the plugin.
- Tests are read from `build/test-results/<task>`, where Gradle puts them unless told otherwise.
- A proxy is taken from `systemProp.https.proxyHost`, as in the rest of the build.

## Development

`./gradlew` is not included; use Gradle 9: `gradle build`. The tests run real builds against a small web server that stands in for automatio.ai, so they need no key.

## Licence

MIT. Made by [Automatio](https://automatio.ai), support@automatio.ai. Gradle is a trademark of Gradle, Inc., which is not involved in this plugin.
