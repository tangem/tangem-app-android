package com.tangem.core.decompose.ui.stack

import androidx.compose.runtime.compositionLocalOf

/**
 * Whether a stack transition, a predictive back gesture included, moves this screen or a screen it is nested in.
 *
 * A SurfaceView ignores the transforms and the clip of the transition, so a screen swaps it out meanwhile.
 */
val LocalIsStackTransitionRunning = compositionLocalOf { false }