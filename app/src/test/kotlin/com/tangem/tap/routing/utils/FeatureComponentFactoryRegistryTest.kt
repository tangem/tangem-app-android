package com.tangem.tap.routing.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import io.mockk.mockk
import org.junit.jupiter.api.Test
import javax.inject.Provider

internal class FeatureComponentFactoryRegistryTest {

    private val context: AppComponentContext = mockk()

    @Test
    fun `GIVEN factory keyed by entry class WHEN create THEN that factory builds the screen`() {
        // Arrange
        val factory = RecordingFactory()
        val registry = FeatureComponentFactoryRegistry(mapOf(PlainEntry::class.java to Provider { factory }))

        // Act
        registry.create(context, PlainEntry)

        // Assert
        assertThat(factory.created).containsExactly(PlainEntry)
    }

    @Test
    fun `GIVEN factory keyed by sealed parent WHEN create subtype THEN parent factory builds the screen`() {
        // Arrange
        val factory = RecordingFactory()
        val registry = FeatureComponentFactoryRegistry(mapOf(SealedEntry::class.java to Provider { factory }))

        // Act
        registry.create(context, SealedEntry.First)
        registry.create(context, SealedEntry.Second(id = 1))

        // Assert
        assertThat(factory.created).containsExactly(SealedEntry.First, SealedEntry.Second(id = 1)).inOrder()
    }

    @Test
    fun `GIVEN no matching factory WHEN create THEN throws`() {
        // Arrange
        val registry = FeatureComponentFactoryRegistry(mapOf(SealedEntry::class.java to Provider { RecordingFactory() }))

        // Act
        val actual = runCatching { registry.create(context, PlainEntry) }.exceptionOrNull()

        // Assert
        assertThat(actual).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `GIVEN entry matched by two keys WHEN create THEN throws`() {
        // Arrange
        val registry = FeatureComponentFactoryRegistry(
            mapOf(
                SealedEntry::class.java to Provider { RecordingFactory() },
                SealedEntry.First::class.java to Provider { RecordingFactory() },
            ),
        )

        // Act
        val actual = runCatching { registry.create(context, SealedEntry.First) }.exceptionOrNull()

        // Assert
        assertThat(actual).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `GIVEN registered factory WHEN entries created repeatedly THEN factory is built once on first use`() {
        // Arrange
        var builds = 0
        val registry = FeatureComponentFactoryRegistry(
            mapOf(PlainEntry::class.java to Provider { RecordingFactory().also { builds++ } }),
        )
        val buildsBeforeCreate = builds

        // Act
        registry.create(context, PlainEntry)
        registry.create(context, PlainEntry)

        // Assert
        assertThat(buildsBeforeCreate).isEqualTo(0)
        assertThat(builds).isEqualTo(1)
    }

    private data object PlainEntry : FeatureEntry

    private sealed interface SealedEntry : FeatureEntry {
        data object First : SealedEntry
        data class Second(val id: Int) : SealedEntry
    }

    private class RecordingFactory : FeatureComponentFactory<FeatureEntry> {

        val created = mutableListOf<FeatureEntry>()

        override fun create(context: AppComponentContext, entry: FeatureEntry): ComposableContentComponent {
            created += entry
            return ComposableContentComponent.EMPTY
        }
    }
}