package com.tangem.core.ui.decompose

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry

/**
 * Builds the screen for an [E] entry pushed to the root stack.
 *
 * Implemented in the feature's impl module and bound into the root's factory map keyed by the entry class:
 * ```
 * @Binds @IntoMap @ClassKey(StakingFeatureEntry::class)
 * fun bindStakingEntry(impl: DefaultStakingComponentFactory): FeatureComponentFactory<*>
 * ```
 * For a sealed entry the key is the sealed parent, so one factory serves all of its subtypes.
 */
interface FeatureComponentFactory<E : FeatureEntry> {

    fun create(context: AppComponentContext, entry: E): ComposableContentComponent
}