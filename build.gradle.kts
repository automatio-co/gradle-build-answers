import org.gradle.plugin.compatibility.compatibility

plugins {
    id("com.gradle.plugin-publish") version "2.2.1"
}

group = "io.github.automatio-co"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 11
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all,-serial,-processing", "-Werror"))
}

// The tests take the plugin from a repository, as a real build does.
val testRepository = layout.buildDirectory.dir("test-repository")
publishing {
    repositories {
        maven {
            name = "test"
            url = uri(testRepository)
        }
    }
}

tasks.test {
    useJUnitPlatform()
    dependsOn("publishAllPublicationsToTestRepository")
    systemProperty("repository", testRepository.get().asFile.path)
    // The version of Gradle the plugin is tried in. Without it, the one that runs this build.
    systemProperty("gradleVersion", providers.gradleProperty("testGradle").getOrElse(gradle.gradleVersion))
}

gradlePlugin {
    website = "https://github.com/automatio-co/gradle-build-answers"
    vcsUrl = "https://github.com/automatio-co/gradle-build-answers"
    plugins {
        create("buildAnswers") {
            id = "io.github.automatio-co.build-answers"
            implementationClass = "io.github.automatio_co.buildanswers.BuildAnswersPlugin"
            displayName = "Build Answers by Automatio"
            description = "Asks an AI agent (a large language model at automatio.ai) why a build failed and how to fix it. " +
                "The plugin keeps the errors of the failed tasks, compilers and tests in a file with names and secrets " +
                "hidden, and sends that file only when you run the task askAboutFailure."
            tags = listOf("ai", "build-failure", "troubleshooting", "diagnostics", "ci")
            compatibility {
                features {
                    configurationCache = true
                }
            }
        }
    }
}
