package com.tangem.tap.routing.utils

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Finds the factory for an entry by its class or a supertype — a sealed entry registers its parent — and caches the
 * match per entry class.
 */
internal class FeatureComponentFactoryRegistry @Inject constructor(
    private val factories: Map<Class<*>, @JvmSuppressWildcards FeatureComponentFactory<*>>,
) {

    private val cache = ConcurrentHashMap<Class<*>, FeatureComponentFactory<FeatureEntry>>()

    fun create(context: AppComponentContext, entry: FeatureEntry): ComposableContentComponent {
        val factory = cache.getOrPut(entry.javaClass) { find(entry.javaClass) }
        return factory.create(context, entry)
    }

    @Suppress("UNCHECKED_CAST")
    private fun find(entryClass: Class<*>): FeatureComponentFactory<FeatureEntry> {
        val matches = factories.filterKeys { key -> key.isAssignableFrom(entryClass) }
        val factory = matches.values.singleOrNull()
            ?: error("Expected one factory for ${entryClass.name}, found: ${matches.keys.map(Class<*>::getName)}")

        return factory as FeatureComponentFactory<FeatureEntry>
    }
}