/*
 * Copied from Decompose 3.5.0 (extensions-compose-experimental), commit d36078df71276275adc3af0ac993b575b545f932
 * https://github.com/arkivanov/Decompose
 *

 * Licensed under the Apache License, Version 2.0: https://www.apache.org/licenses/LICENSE-2.0
 */

package com.tangem.core.decompose.ui.stack.animation

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.TransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.tangem.core.decompose.ui.stack.LocalIsStackTransitionRunning
import com.tangem.core.decompose.ui.stack.WithStackAnimationScope
import com.tangem.core.decompose.ui.stack.awaitAll
import com.tangem.core.decompose.ui.stack.dropLast
import com.tangem.core.decompose.ui.stack.size
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.extensions.compose.stack.animation.isExit
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.PredictiveBackAnimatable
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@ExperimentalDecomposeApi
internal class DefaultStackAnimation<C : Any, T : Any>(
    private val isInputDisabledDuringAnimation: Boolean,
    private val predictiveBackParams: (ChildStack<C, T>) -> PredictiveBackParams?,
    private val isOverlay: (configuration: C) -> Boolean,
    private val selector: (
        child: Child.Created<C, T>,
        otherChild: Child.Created<C, T>,
        direction: Direction,
        isPredictiveBack: Boolean,
    ) -> StackAnimator?,
) : StackAnimation<C, T> {

    @Suppress("CyclomaticComplexMethod")
    @Composable
    override operator fun invoke(
        stack: ChildStack<C, T>,
        modifier: Modifier,
        content: @Composable StackAnimationScope.(child: Child.Created<C, T>) -> Unit,
    ) {
        var currentStack by remember { mutableStateOf(stack) }
        var items by remember { mutableStateOf(getAnimationItems(newStack = currentStack)) }
        var nextItems: Map<Any, AnimationItem<C, T>>? by remember { mutableStateOf(null) }
        val stackKeys = remember(stack) { stack.items.map { it.key } }
        val currentStackKeys = remember(currentStack) { currentStack.items.map { it.key } }

        if (stack != currentStack) {
            val oldStack = currentStack
            currentStack = stack
            val liveItems = items.live()

            val shouldUpdateItems =
                when {
                    stack.active.key == oldStack.active.key ->
                        liveItems.keys.singleOrNull() != stack.active.key ||
                            liveItems.values.singleOrNull()?.child?.instance != stack.active.instance ||
                            items.heldKeys() != stack.heldChildren().map { it.child.key }

                    liveItems.size == 1 -> liveItems.keys.single() != stack.active.key
                    else -> liveItems.keys.toList() != stackKeys
                }

            if (shouldUpdateItems) {
                val newItems = getAnimationItems(newStack = currentStack, oldStack = oldStack)
                if (liveItems.size == 1 || liveItems.values.last().transitionState.isSeekable()) {
                    items = newItems
                } else {
                    nextItems = newItems
                }
            }
        }

        Box(modifier = modifier) {
            items.forEach { (key, item) ->
                key(key) {
                    Child(
                        item = item,
                        onFinish = {
                            val reentry = nextItems.reenteredBy(key = key, item = item)?.also { nextItems = null }
                            if (!item.isHeld) {
                                items = reentry ?: items.afterFinished(key = key, item = item, stack = currentStack)
                            }
                        },
                        content = content,
                    )

                    if (item.direction.isExit && !item.isHeld) {
                        DisposableEffect(Unit) {
                            onDispose {
                                nextItems?.also { items = it }
                                nextItems = null
                            }
                        }
                    }
                }
            }

            // A workaround until https://issuetracker.google.com/issues/214231672.
            // Normally only the exiting child should be disabled.
            if (isInputDisabledDuringAnimation && (items.live().size > 1 || nextItems != null)) {
                Overlay(modifier = Modifier.matchParentSize())
            }
        }

        if (currentStack.backStack.isNotEmpty()) {
            val predictiveBackParams = remember(currentStackKeys) { predictiveBackParams(currentStack) }
            if (predictiveBackParams != null) {
                key(currentStackKeys) {
                    PredictiveBackController(
                        stack = currentStack,
                        predictiveBackParams = predictiveBackParams,
                        isRegularTransitionRunning = { nextItems != null || items.isRegularTransition() },
                        onItemsChange = { items = it },
                    )
                }
            }
        }
    }

    @Composable
    private fun Child(
        item: AnimationItem<C, T>,
        onFinish: () -> Unit,
        content: @Composable StackAnimationScope.(child: Child.Created<C, T>) -> Unit,
    ) {
        val transition = rememberTransition(item.transitionState)
        item.transitionComposed?.let { transitionComposed ->
            SideEffect { transitionComposed.complete(Unit) }
        }
        // consecutive pops reuse the composition for a new transition
        var isStarted by remember(item.transitionState) { mutableStateOf(item.deferredTarget == null) }
        item.deferredTarget?.let { target ->
            LaunchedEffect(item.transitionState) {
                repeat(POP_START_DELAY_FRAMES) { withFrameNanos {} }
                (item.transitionState as MutableTransitionState).targetState = target
                isStarted = true
            }
        }
        val isTransitionIdle = isStarted && item.transitionState.isIdle()

        if (isTransitionIdle) {
            LaunchedEffect(Unit) {
                onFinish()
            }
        }

        WithStackAnimationScope(item.direction.takeUnless { isTransitionIdle }, transition) {
            val animatorModifier = item.animator?.run { animate(item.direction) } ?: Modifier
            val isTransitionRunning = LocalIsStackTransitionRunning.current || !isTransitionIdle
            CompositionLocalProvider(LocalIsStackTransitionRunning provides isTransitionRunning) {
                Box(modifier = if (item.isHeld) animatorModifier.inert() else animatorModifier) {
                    WithBackHandlersDetached(isDetached = item.direction == Direction.EXIT_BACK) {
                        content(item.child)
                    }
                }
            }
        }
    }

    /**
     * A child pushed to the back keeps its Compose back handlers, but disabled. A child held under an overlay stays
     * composed, and its handlers, registered after the stack's own callback, would otherwise take the back meant for
     * the overlay (collapse a sheet under it instead of closing it).
     */
    @Composable
    private fun WithBackHandlersDetached(isDetached: Boolean, content: @Composable () -> Unit) {
        val parent = LocalNavigationEventDispatcherOwner.current
        if (parent == null) {
            content()
            return
        }
        CompositionLocalProvider(
            LocalNavigationEventDispatcherOwner provides rememberNavigationEventDispatcherOwner(
                enabled = !isDetached,
                parent = parent,
            ),
            content = content,
        )
    }

    /**
     * The pending transition, if the child whose exit just finished re-enters in it (a back during a push). It
     * takes over in place: the child leaving the composition for a frame would bare what lies under an overlay

     */
    private fun Map<Any, AnimationItem<C, T>>?.reenteredBy(
        key: Any,
        item: AnimationItem<C, T>,
    ): Map<Any, AnimationItem<C, T>>? = this?.takeIf { !item.isHeld && item.direction.isExit && key in it }

    /**
     * A finished exit leaves the stack, unless an overlay now sits on it; once nothing animates, children no
     * longer under an overlay leave too.
     */
    private fun Map<Any, AnimationItem<C, T>>.afterFinished(
        key: Any,
        item: AnimationItem<C, T>,
        stack: ChildStack<C, T>,
    ): Map<Any, AnimationItem<C, T>> {
        val heldKeys = stack.heldChildren().map { it.child.key }
        val updated = when {
            !item.direction.isExit -> this + (key to item.copy(animator = null))
            key in heldKeys -> this + (key to item.copy(isHeld = true))
            else -> this - key
        }
        return if (updated.live().size == 1) {
            updated.filter { (itemKey, it) -> !it.isHeld || itemKey in heldKeys }
        } else {
            updated
        }
    }

    /** Children under overlays, bottom first: each is the child right below an overlay. */
    private fun ChildStack<C, T>.heldChildren(): List<HeldChild<C, T>> {
        val held = ArrayList<HeldChild<C, T>>()
        var index = items.lastIndex
        while (index > 0 && isOverlay(items[index].configuration)) {
            held += HeldChild(child = items[index - 1], overlay = items[index])
            index--
        }
        return held.asReversed()
    }

    /** Puts the children held under overlays in any of [stacks] below [transitionItems]. */
    private fun withHeldItems(
        transitionItems: Map<Any, AnimationItem<C, T>>,
        vararg stacks: ChildStack<C, T>,
    ): Map<Any, AnimationItem<C, T>> {
        val held = LinkedHashMap<Any, AnimationItem<C, T>>()
        stacks.forEach { stack ->
            stack.heldChildren().forEach { (child, overlay) ->
                if (child.key !in transitionItems && child.key !in held) {
                    held[child.key] = AnimationItem(
                        child = child,
                        direction = Direction.EXIT_BACK,
                        transitionState = MutableTransitionState(EnterExitState.PostExit),
                        otherChild = overlay,
                        isHeld = true,
                    )
                }
            }
        }
        return held + transitionItems
    }

    private fun getAnimationItems(
        newStack: ChildStack<C, T>,
        oldStack: ChildStack<C, T>? = null,
    ): Map<Any, AnimationItem<C, T>> = withHeldItems(
        getTransitionItems(newStack = newStack, oldStack = oldStack),
        *listOfNotNull(oldStack, newStack).toTypedArray(),
    )

    private fun getTransitionItems(
        newStack: ChildStack<C, T>,
        oldStack: ChildStack<C, T>?,
    ): Map<Any, AnimationItem<C, T>> = when {
        oldStack == null || newStack.active.key == oldStack.active.key ->
            keyedItemsOf(
                AnimationItem(
                    child = newStack.active,
                    direction = Direction.ENTER_FRONT,
                    transitionState = MutableTransitionState(EnterExitState.Visible),
                ),
            )

        newStack.size < oldStack.size && oldStack.backStack.any { it.key == newStack.active.key } ->
            keyedItemsOf(
                AnimationItem(
                    child = newStack.active,
                    direction = Direction.ENTER_BACK,
                    transitionState = MutableTransitionState(EnterExitState.PreEnter),
                    otherChild = oldStack.active,
                    deferredTarget = EnterExitState.Visible,
                ),
                AnimationItem(
                    child = oldStack.active,
                    direction = Direction.EXIT_FRONT,
                    transitionState = MutableTransitionState(EnterExitState.Visible),
                    otherChild = newStack.active,
                    deferredTarget = EnterExitState.PostExit,
                ),
            )

        else ->
            keyedItemsOf(
                AnimationItem(
                    child = oldStack.active,
                    direction = Direction.EXIT_BACK,
                    transitionState = EnterExitState.Visible transitionTo EnterExitState.PostExit,
                    otherChild = newStack.active,
                ),
                AnimationItem(
                    child = newStack.active,
                    direction = Direction.ENTER_FRONT,
                    transitionState = EnterExitState.PreEnter transitionTo EnterExitState.Visible,
                    otherChild = oldStack.active,
                ),
            )
    }

    @ExperimentalDecomposeApi
    @Composable
    private fun PredictiveBackController(
        stack: ChildStack<C, T>,
        predictiveBackParams: PredictiveBackParams,
        isRegularTransitionRunning: () -> Boolean,
        onItemsChange: (Map<Any, AnimationItem<C, T>>) -> Unit,
    ) {
        val scope = rememberCoroutineScope()

        val callback =
            remember {
                PredictiveBackCallback(
                    stack = stack,
                    scope = scope,
                    predictiveBackParams = predictiveBackParams,
                    isRegularTransitionRunning = isRegularTransitionRunning,
                    setItems = onItemsChange,
                )
            }

        DisposableEffect(predictiveBackParams.backHandler, callback) {
            predictiveBackParams.backHandler.register(callback)

            onDispose {
                scope.cancel() // Ensure the scope is cancelled before unregistering the callback
                predictiveBackParams.backHandler.unregister(callback)
            }
        }
    }

    private fun AnimationItem(
        child: Child.Created<C, T>,
        direction: Direction,
        transitionState: TransitionState<EnterExitState>,
        otherChild: Child.Created<C, T>,
        isPredictiveBack: Boolean = false,
        predictiveBackAnimator: StackAnimator? = null,
        transitionComposed: CompletableDeferred<Unit>? = null,
        deferredTarget: EnterExitState? = null,
        isHeld: Boolean = false,
    ): AnimationItem<C, T> = AnimationItem(
        child = child,
        direction = direction,
        transitionState = transitionState,
        animator = predictiveBackAnimator ?: selector(child, otherChild, direction, isPredictiveBack),
        transitionComposed = transitionComposed,
        deferredTarget = deferredTarget,
        isHeld = isHeld,
    )

    private inner class PredictiveBackCallback(
        private val stack: ChildStack<C, T>,
        private val scope: CoroutineScope,
        private val predictiveBackParams: PredictiveBackParams,
        private val isRegularTransitionRunning: () -> Boolean,
        private val setItems: (Map<Any, AnimationItem<C, T>>) -> Unit,
    ) : BackCallback() {
        private var animationHandler: AnimationHandler? = null
        private var initialBackEvent: BackEvent? = null

        /**
         * Set from a committed back until its pop has gone through. The callback stays registered meanwhile —
         * disabling it would hand the next back to whoever is below, possibly the activity — so the gestures that
         * arrive in between are dropped: they would replace the committing handler and pop a second time.
         */
        private var isCommitting = false

        override fun onBackStarted(backEvent: BackEvent) {
            if (isCommitting) return
            // seeking would replace a running push or pop with fresh states, and the screen would jump; the back
            // still pops once the gesture completes, through the regular transition
            initialBackEvent = backEvent.takeUnless { isRegularTransitionRunning() }
        }

        override fun onBackProgressed(backEvent: BackEvent) {
            if (isCommitting) return
            startIfNeeded()

            scope.launch {
                animationHandler?.progress(backEvent)
            }
        }

        private fun startIfNeeded() {
            val backEvent = initialBackEvent ?: return
            initialBackEvent = null

            val animationHandler = AnimationHandler(animatable = predictiveBackParams.animatable(backEvent))
            this.animationHandler = animationHandler
            val exitChild = stack.active
            val enterChild = stack.backStack.last()

            val transitionItems = keyedItemsOf(
                AnimationItem(
                    child = enterChild,
                    direction = Direction.ENTER_BACK,
                    transitionState = animationHandler.enterTransitionState,
                    otherChild = exitChild,
                    isPredictiveBack = true,
                    predictiveBackAnimator = animationHandler.animatable?.let { anim ->
                        SimpleStackAnimator { anim.enterModifier }
                    },
                    transitionComposed = animationHandler.enterTransitionComposed,
                ),
                AnimationItem(
                    child = exitChild,
                    direction = Direction.EXIT_FRONT,
                    transitionState = animationHandler.exitTransitionState,
                    otherChild = enterChild,
                    isPredictiveBack = true,
                    predictiveBackAnimator = animationHandler.animatable?.let { anim ->
                        SimpleStackAnimator { anim.exitModifier }
                    },
                    transitionComposed = animationHandler.exitTransitionComposed,
                ),
            )
            setItems(withHeldItems(transitionItems, stack.dropLast(), stack))

            scope.launch {
                animationHandler.progress(backEvent)
            }
        }

        override fun onBackCancelled() {
            if (isCommitting) return
            initialBackEvent = null
            val handler = animationHandler ?: return

            scope.launch {
                handler.cancel()
                // a new gesture can start while this one settles back, and a back can commit it; either way the
                // handler and items are no longer ours to reset
                if (animationHandler === handler && !isCommitting) {
                    animationHandler = null
                    setItems(getAnimationItems(newStack = stack))
                }
            }
        }

        override fun onBack() {
            if (isCommitting) return
            isCommitting = true
            initialBackEvent = null

            scope.launch {
                animationHandler?.also { handler ->
                    handler.finish()
                    animationHandler = null
                    setItems(getAnimationItems(newStack = stack.dropLast()))
                }

                predictiveBackParams.onBack()

                // a pop re-keys this controller, which disposes it and cancels this scope; only a pop the router
                // declined lives to the next frame, and leaves the stack — and this callback — in place
                withFrameNanos {}
                isCommitting = false
            }
        }
    }

    private class AnimationHandler(
        val animatable: PredictiveBackAnimatable?,
    ) {
        val exitTransitionState: SeekableTransitionState<EnterExitState> =
            SeekableTransitionState(EnterExitState.Visible)
        val enterTransitionState: SeekableTransitionState<EnterExitState> =
            SeekableTransitionState(EnterExitState.PreEnter)

        /*
         * SeekableTransitionState.seekTo/animateTo silently return until rememberTransition has composed the state.
         * With three-button navigation onBackStarted, onBackProgressed and onBack can arrive within one frame,
         * so the completion animation was skipped and the child popped instantly (upstream PR #1057).
         */
        val exitTransitionComposed = CompletableDeferred<Unit>()
        val enterTransitionComposed = CompletableDeferred<Unit>()

        private suspend fun awaitTransitionsComposed() {
            exitTransitionComposed.await()
            enterTransitionComposed.await()
        }

        suspend fun progress(backEvent: BackEvent) {
            animatable?.run {
                animate(backEvent)
                return@progress // Don't animate transition states on back progress if there is PredictiveBackAnimatable
            }

            awaitTransitionsComposed()
            awaitAll(
                { exitTransitionState.seekTo(fraction = backEvent.progress, targetState = EnterExitState.PostExit) },
                { enterTransitionState.seekTo(fraction = backEvent.progress, targetState = EnterExitState.Visible) },
            )
        }

        suspend fun cancel() {
            awaitAll(
                { exitTransitionState.snapTo(EnterExitState.Visible) },
                { enterTransitionState.snapTo(EnterExitState.PreEnter) },
                { animatable?.cancel() },
            )
        }

        suspend fun finish() {
            awaitTransitionsComposed()
            awaitAll(
                { exitTransitionState.animateTo(EnterExitState.PostExit) },
                { enterTransitionState.animateTo(EnterExitState.Visible) },
                { animatable?.finish() },
            )
        }
    }
}

/** A held child only shows through the overlay above it: it takes no touches and is hidden from accessibility. */
private fun Modifier.inert(): Modifier = clearAndSetSemantics {}
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }

@Composable
private fun Overlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                }
            }
        },
    )
}

@ExperimentalDecomposeApi
private data class AnimationItem<out C : Any, out T : Any>(
    val child: Child.Created<C, T>,
    val direction: Direction,
    val transitionState: TransitionState<EnterExitState>,
    val animator: StackAnimator? = null,
    val transitionComposed: CompletableDeferred<Unit>? = null,
    /** Set on [transitionState] a few frames after composition; see [POP_START_DELAY_FRAMES]. */
    val deferredTarget: EnterExitState? = null,
    /** Kept composed, without animating, because an overlay above it lets it show through. */
    val isHeld: Boolean = false,
)

@ExperimentalDecomposeApi
private data class HeldChild<out C : Any, out T : Any>(
    val child: Child.Created<C, T>,
    val overlay: Child.Created<C, T>,
)

/** The items taking part in the current transition, or the active one when idle. */
@ExperimentalDecomposeApi
private fun <C : Any, T : Any> Map<Any, AnimationItem<C, T>>.live(): Map<Any, AnimationItem<C, T>> =
    filterValues { !it.isHeld }

@ExperimentalDecomposeApi
private fun Map<Any, AnimationItem<*, *>>.heldKeys(): List<Any> = filterValues { it.isHeld }.keys.toList()

/*
 * A pop re-composes the revealed screen from scratch. Shared elements in it (a zoom source) register in their first
 * composition and get their bounds only after its layout, so a transition started on that frame finds no match and
 * the popped screen fades instead of shrinking back. A predictive back never hits this: it seeks only after the
 * gesture has run for a while.
 */
private const val POP_START_DELAY_FRAMES = 2

@ExperimentalDecomposeApi
private fun <C : Any, T : Any> keyedItemsOf(vararg items: AnimationItem<C, T>): Map<Any, AnimationItem<C, T>> =
    items.associateBy { it.child.key }

/*
 * Can't be anonymous. See:
 * https://github.com/JetBrains/compose-jb/issues/2688
 * https://github.com/JetBrains/compose-jb/issues/2612
 */
@ExperimentalDecomposeApi
private class SimpleStackAnimator(
    private val modifier: () -> Modifier,
) : StackAnimator {
    @Composable
    override fun StackAnimationScope.animate(direction: Direction): Modifier = modifier()
}

private infix fun <S> S.transitionTo(targetState: S): MutableTransitionState<S> = MutableTransitionState(this).apply {
    this.targetState = targetState
}

private fun TransitionState<*>.isIdle(): Boolean = when (this) {
    is MutableTransitionState -> isIdle
    is SeekableTransitionState -> false
    else -> false
}

/** A push or pop animating on its own, as opposed to a predictive back seeking under the finger. */
@ExperimentalDecomposeApi
private fun Map<Any, AnimationItem<*, *>>.isRegularTransition(): Boolean {
    val live = filterValues { !it.isHeld }
    return live.size > 1 && !live.values.last().transitionState.isSeekable()
}

private fun TransitionState<*>.isSeekable(): Boolean = this is SeekableTransitionState