package com.tangem.tap.routing.utils

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider

/**
 * Finds the factory for an entry by its class or a supertype and caches the match per entry class. A sealed entry
 * is bound once, by its parent; a parent and a subtype bound together are ambiguous and fail. Factories are built on
 * first use, so features never opened are not loaded.
 */
internal class FeatureComponentFactoryRegistry @Inject constructor(
    private val factories: Map<Class<*>, @JvmSuppressWildcards Provider<FeatureComponentFactory<*>>>,
) {

    private val cache = ConcurrentHashMap<Class<*>, FeatureComponentFactory<FeatureEntry>>()

    fun create(context: AppComponentContext, entry: FeatureEntry): ComposableContentComponent {
        val factory = cache.getOrPut(entry.javaClass) { find(entry.javaClass) }
        return factory.create(context, entry)
    }

    @Suppress("UNCHECKED_CAST")
    private fun find(entryClass: Class<*>): FeatureComponentFactory<FeatureEntry> {
        val matches = factories.filterKeys { key -> key.isAssignableFrom(entryClass) }
        val factory = matches.values.singleOrNull()?.get()
            ?: error("Expected one factory for ${entryClass.name}, found: ${matches.keys.map(Class<*>::getName)}")

        return factory as FeatureComponentFactory<FeatureEntry>
    }
}