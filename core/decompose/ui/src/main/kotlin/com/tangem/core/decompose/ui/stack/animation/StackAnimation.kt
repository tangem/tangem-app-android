/*
 * Copied from Decompose 3.5.0 (extensions-compose-experimental), commit d36078df71276275adc3af0ac993b575b545f932
 * https://github.com/arkivanov/Decompose
 *

 * Licensed under the Apache License, Version 2.0: https://www.apache.org/licenses/LICENSE-2.0
 */

package com.tangem.core.decompose.ui.stack.animation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.router.stack.ChildStack

/**
 * Tracks the [ChildStack] changes and animates between child widget.
 */
@ExperimentalDecomposeApi
fun interface StackAnimation<C : Any, T : Any> {

    @Suppress("ComposableFunctionName")
    @Composable
    operator fun invoke(
        stack: ChildStack<C, T>,
        modifier: Modifier,
        content: @Composable StackAnimationScope.(child: Child.Created<C, T>) -> Unit,
    )
}

/**
 * Creates an implementation of [StackAnimation] that allows different [StackAnimator]s.
 *
 * @param disableInputDuringAnimation disables input and touch events while animating, default value is `true`.
 * @param predictiveBackParams a function that returns [PredictiveBackParams] for the specified [ChildStack],
 * or `null`. The predictive back gesture is enabled if the value returned for the specified [ChildStack]
 * is *not* `null`, and disabled if the returned value is `null`.
 * @param isOverlay whether the child with this configuration lets the one below it show through. That child
 * stays composed under it, with the [StackAnimator] [selector] gives it for [Direction.EXIT_BACK] held at its end.
 * @param selector provides an optional [StackAnimator] for the current [Child], other [Child], [Direction] and
 * `isPredictiveBack` flag.
 */
@ExperimentalDecomposeApi
fun <C : Any, T : Any> stackAnimation(
    disableInputDuringAnimation: Boolean = true,
    predictiveBackParams: (ChildStack<C, T>) -> PredictiveBackParams? = { null },
    isOverlay: (configuration: C) -> Boolean = { false },
    selector: (
        child: Child.Created<C, T>,
        otherChild: Child.Created<C, T>,
        direction: Direction,
        isPredictiveBack: Boolean,
    ) -> StackAnimator?,
): StackAnimation<C, T> = DefaultStackAnimation(
    isInputDisabledDuringAnimation = disableInputDuringAnimation,
    predictiveBackParams = predictiveBackParams,
    isOverlay = isOverlay,
    selector = selector,
)

/**
 * Creates an implementation of [StackAnimation] with the provided [StackAnimator].
 *
 * @param animator an optional [StackAnimator] to be used for animation, default is [fade].
 * @param disableInputDuringAnimation disables input and touch events while animating, default value is `true`.
 * @param predictiveBackParams a function that returns [PredictiveBackParams] for the specified [ChildStack],
 * or `null`. The predictive back gesture is enabled if the value returned for the specified [ChildStack]
 * is not `null`, and disabled if the returned value is `null`.
 */
@ExperimentalDecomposeApi
fun <C : Any, T : Any> stackAnimation(
    animator: StackAnimator? = fade(),
    disableInputDuringAnimation: Boolean = true,
    predictiveBackParams: (ChildStack<C, T>) -> PredictiveBackParams? = { null },
): StackAnimation<C, T> = DefaultStackAnimation(
    isInputDisabledDuringAnimation = disableInputDuringAnimation,
    predictiveBackParams = predictiveBackParams,
    isOverlay = { false },
    selector = { _, _, _, _ -> animator },
)