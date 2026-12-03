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
    tasks.withType(Test::class.java).configureEach {
        heapSize?.let { maxHeapSize = it }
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
}

private fun Project.unitTestMaxHeapSize(): String? {
    // `:` separates a key from its value in .properties files.
    val modulePath = path.removePrefix(":").replace(':', '.')
    return providers.gradleProperty("$MAX_HEAP_SIZE_PROPERTY.$modulePath").orNull?.trim()
}

private const val MAX_HEAP_SIZE_PROPERTY = "unitTest.maxHeapSize"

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