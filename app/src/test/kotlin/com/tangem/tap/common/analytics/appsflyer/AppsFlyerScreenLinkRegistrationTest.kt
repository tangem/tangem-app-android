package com.tangem.tap.common.analytics.appsflyer

import com.google.common.truth.Truth.assertWithMessage
import com.tangem.core.navigation.deeplink.DeepLinkKey
import com.tangem.domain.appsflyer.AppsFlyerScreenLink
import dagger.Module
import io.github.classgraph.ClassGraph
import org.junit.jupiter.api.Test

/**
 * The hosts a OneLink may open are listed apart from the deep link handlers of their features, so a host whose
 * handler was renamed or removed fails here instead of opening nothing.
 */
internal class AppsFlyerScreenLinkRegistrationTest {

    @Test
    fun `GIVEN allowed OneLink hosts WHEN matched against registered deep link keys THEN each has a handler`() {
        // Arrange
        val registeredKeys = ClassGraph()
            .enableClassInfo()
            .enableAnnotationInfo()
            .acceptPackages(ROOT_PACKAGE)
            .filterClasspathElements { path -> GRADLE_CACHE !in path }
            .scan()
            .use { scan ->
                scan.getClassesWithAnnotation(Module::class.java)
                    .flatMap { module -> module.loadClass().declaredMethods.asList() }
                    .mapNotNull { method -> method.getAnnotation(DeepLinkKey::class.java)?.value }
                    .toSet()
            }

        // Act
        val unregisteredHosts = AppsFlyerScreenLink.ALLOWED_HOSTS
            .filterNot { host -> "tangem://$host" in registeredKeys }

        // Assert
        assertWithMessage("Deep link keys found in modules").that(registeredKeys).isNotEmpty()
        assertWithMessage("OneLink hosts without a deep link handler").that(unregisteredHosts).isEmpty()
    }

    private companion object {
        const val ROOT_PACKAGE = "com.tangem"

        /** Third-party and in-house SDK jars hold no deep link bindings but would exhaust the heap. */
        const val GRADLE_CACHE = "/caches/"
    }
}