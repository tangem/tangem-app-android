package com.tangem.plugin.configuration.configurations

import com.tangem.plugin.configuration.utils.findLibrary
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.TestDescriptor
import org.gradle.api.tasks.testing.TestListener
import org.gradle.api.tasks.testing.TestResult
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import java.io.Serializable

internal fun Project.configureUnitTests() {
    // JUnit 5 (Jupiter) runtime engine — required for the JUnit Platform to discover & run Jupiter tests.
    // Paired with useJUnitPlatform() below so modules never end up with the platform but no engine
    // (which silently runs zero tests). The Jupiter API itself is provided per-module via :test:core
    // or an explicit deps.test.junit5 declaration.
    dependencies.add("testRuntimeOnly", findLibrary("test-junit5-engine"))

    val heapSize = unitTestMaxHeapSize()
    val forkJvmArgs = unitTestJvmArgs()
    tasks.withType(Test::class.java).configureEach {
        heapSize?.let { maxHeapSize = it }
        jvmArgs(forkJvmArgs)
        // Gradle passes the machine's locale to the test JVM, and en_IL formats "$1" as "US$1".
        systemProperty("user.language", TEST_LOCALE_LANGUAGE)
        systemProperty("user.country", TEST_LOCALE_COUNTRY)
        println("Test task scheduled: $path, max heap ${maxHeapSize ?: "default"}")
        // Run unit tests on the JUnit Platform (JUnit 5 / Jupiter). Without this the default JUnit 4
        // runner is used, which does not discover `org.junit.jupiter.api.Test` tests.
        useJUnitPlatform()
        testLogging {
            exceptionFormat = TestExceptionFormat.FULL
            showStandardStreams = true
            events(TestLogEvent.PASSED, TestLogEvent.SKIPPED, TestLogEvent.FAILED)
        }
        addTestListener(TestSuiteLogger(path))
    }

    // Test source sets inherit the main kapt processors, but no unit test uses generated code.
    tasks.named { it.isUnitTestKaptTask() }.configureEach { enabled = false }
}

private fun String.isUnitTestKaptTask(): Boolean {
    return startsWith("kapt") && (endsWith("UnitTestKotlin") || this in JVM_TEST_KAPT_TASKS)
}

private val JVM_TEST_KAPT_TASKS = setOf("kaptGenerateStubsTestKotlin", "kaptTestKotlin")

private fun Project.unitTestMaxHeapSize(): String? {
    // `:` separates a key from its value in .properties files.
    val modulePath = path.removePrefix(":").replace(':', '.')
    return providers.gradleProperty("$MAX_HEAP_SIZE_PROPERTY.$modulePath").orNull?.trim()
}

private fun Project.unitTestJvmArgs(): List<String> {
    return providers.gradleProperty(JVM_ARGS_PROPERTY).orNull.orEmpty().split(' ').filter(String::isNotBlank)
}

private const val MAX_HEAP_SIZE_PROPERTY = "unitTest.maxHeapSize"
private const val JVM_ARGS_PROPERTY = "unitTest.jvmArgs"
private const val TEST_LOCALE_LANGUAGE = "en"
private const val TEST_LOCALE_COUNTRY = "US"

private class TestSuiteLogger(private val taskPath: String) : TestListener, Serializable {
    override fun beforeSuite(suite: TestDescriptor) {}

    override fun afterSuite(suite: TestDescriptor, result: TestResult) {
        if (suite.parent == null) {
            val output =
                "$taskPath - Results: ${result.resultType} (${result.testCount} tests, ${result.successfulTestCount} passed, ${result.failedTestCount} failed, ${result.skippedTestCount} skipped)"
            val startItem = "| "
            val endItem = " |"
            val repeatLength = startItem.length + output.length + endItem.length
            println(
                "\n" + "-".repeat(repeatLength) + "\n" + startItem + output + endItem + "\n" + "-".repeat(
                    repeatLength,
                ),
            )
        }
    }

    override fun beforeTest(testDescriptor: TestDescriptor) {}
    override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {}

    companion object {
        private const val serialVersionUID = 1L
    }
}