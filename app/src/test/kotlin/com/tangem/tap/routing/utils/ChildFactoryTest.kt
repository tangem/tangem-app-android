package com.tangem.tap.routing.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.tap.routing.InitialRoute
import io.mockk.mockk
import org.junit.jupiter.api.Test
import javax.inject.Provider

internal class ChildFactoryTest {

    private val context: AppComponentContext = mockk()

    @Test
    fun `GIVEN initial route WHEN createChild THEN returns empty component without building a factory`() {
        // Arrange
        var builds = 0
        val childFactory = createChildFactory(factoryProvider = { RecordingFactory().also { builds++ } })

        // Act
        val actual = childFactory.createChild(InitialRoute, context)

        // Assert
        assertThat(actual).isSameInstanceAs(ComposableContentComponent.EMPTY)
        assertThat(builds).isEqualTo(0)
    }

    @Test
    fun `GIVEN feature entry WHEN createChild THEN returns component built by its factory`() {
        // Arrange
        val factory = RecordingFactory()
        val childFactory = createChildFactory(factoryProvider = { factory })

        // Act
        val actual = childFactory.createChild(PlainEntry, context)

        // Assert
        assertThat(actual).isSameInstanceAs(factory.component)
        assertThat(factory.created).containsExactly(context to PlainEntry)
    }

    private fun createChildFactory(factoryProvider: Provider<FeatureComponentFactory<*>>) = ChildFactory(
        featureComponentFactoryRegistry = FeatureComponentFactoryRegistry(
            factories = mapOf(FeatureEntry::class.java to factoryProvider),
        ),
    )

    private data object PlainEntry : FeatureEntry

    private class RecordingFactory : FeatureComponentFactory<FeatureEntry> {

        val component = ComposableContentComponent {}
        val created = mutableListOf<Pair<AppComponentContext, FeatureEntry>>()

        override fun create(context: AppComponentContext, entry: FeatureEntry): ComposableContentComponent {
            created += context to entry
            return component
        }
    }
}