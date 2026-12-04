package com.tangem.core.navigation

/**
 * A route of the app's root stack: the way into a feature, declared in the feature's api module.
 *
 * Its screen is built by a `FeatureComponentFactory` bound in the feature's impl module.
 */
interface FeatureEntry : Route