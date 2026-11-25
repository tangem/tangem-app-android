package com.tangem.tap.routing.utils

import com.google.common.truth.Truth.assertWithMessage
import com.tangem.common.routing.AppRoute
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.FeatureComponentFactory
import dagger.Module
import dagger.multibindings.ClassKey
import io.github.classgraph.ClassGraph
import io.github.classgraph.ClassInfo
import io.github.classgraph.ScanResult
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

/**
 * Scans the app's classpath, which holds every feature impl, so that an entry a feature forgot to bind fails here
 * instead of showing an error dialog at runtime.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class FeatureEntryRegistrationTest {

    private val scan: ScanResult = ClassGraph()
        .enableClassInfo()
        .enableAnnotationInfo()
        .acceptPackages(ROOT_PACKAGE)
        .filterClasspathElements { path -> GRADLE_CACHE !in path }
        .scan()

    @AfterAll
    fun closeScan() {
        scan.close()
    }

    @Test
    fun `GIVEN entries on the classpath WHEN matched against bound factory keys THEN each has exactly one factory`() {
        // Arrange
        val entries = entryClasses()
        val keys = boundFactoryKeys()

        // Act
        val mismatches = entries.mapNotNull { entry ->
            val matches = keys.filter { key -> key.isAssignableFrom(entry) }
            "${entry.name} -> ${matches.map(Class<*>::getName)}".takeIf { matches.size != 1 }
        }

        // Assert
        assertWithMessage("Feature entries found on the classpath").that(entries).isNotEmpty()
        assertWithMessage("Entries without exactly one FeatureComponentFactory").that(mismatches).isEmpty()
    }

    private fun entryClasses(): List<Class<*>> {
        val ownTestOutput = javaClass.protectionDomain.codeSource.location.toURI()

        return scan.getClassesImplementing(FeatureEntry::class.java)
            .filterNot { it.isInterface || it.isAbstract }
            .filterNot { it.extendsSuperclass(AppRoute::class.java) }
            .filterNot { it.classpathElementURI == ownTestOutput }
            .map(ClassInfo::loadClass)
    }

    private fun boundFactoryKeys(): Set<Class<*>> {
        return scan.getClassesWithAnnotation(Module::class.java)
            .flatMap { module -> module.loadClass().declaredMethods.asList() }
            .filter { method -> method.returnType == FeatureComponentFactory::class.java }
            .mapNotNull { method -> method.getAnnotation(ClassKey::class.java)?.value?.java }
            .toSet()
    }

    private companion object {
        const val ROOT_PACKAGE = "com.tangem"

        /** Third-party and in-house SDK jars hold no entries or factory bindings but would exhaust the heap. */
        const val GRADLE_CACHE = "/caches/"
    }
}