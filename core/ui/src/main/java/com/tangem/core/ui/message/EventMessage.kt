package com.tangem.core.ui.message

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetDsl
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.components.bottomsheets.message.OLD_DSL_DEPRECATION
import com.tangem.core.ui.components.bottomsheets.message.messageBottomSheetUM
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.modal.MessageModalBuilder
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.core.ui.message.modal.messageModalUM

/**
 * Event that is used to show a message in the UI.
 *
 * @see EventMessageHandler
 * */
@Immutable
sealed interface EventMessage : UiMessage

@Immutable
data class ToastMessage(
    val message: TextReference,
    val duration: Duration = ToastMessage.Duration.Short,
) : EventMessage {
    /**
     * The duration of the snackbar.
     * */
    enum class Duration {

        /**
         * Shows the toast for a short period of time.
         * */
        Short,

        /**
         * Shows the toast for a long period of time.
         * */
        Long,
    }
}

/**
 * Shows a design-system [TangemToast] in the app-wide [com.tangem.core.ui.ds2.toast.TangemToastStack]: on top of
 * the screen, its modals and bottom sheets, newest on top. It survives closing the screen that sent it, unless that
 * screen is a window of its own (a bottom sheet or a dialog-window modal): the toast leaves together with it.
 *
 * @param label The message, up to three lines.
 * @param appearance Leading icon and its tint. Optional, [TangemToast.Appearance.Neutral] by default.
 * @param icon Leading icon of the [TangemToast.Appearance.Neutral] appearance; `null` hides it. Ignored by the status
 * appearances, which use their fixed icon.
 * @param duration How long the toast stays on screen. A label that wraps onto several lines always stays for
 * [TangemToast.Duration.Long]. Optional, [TangemToast.Duration.Short] by default.
 * @param actionLabel The label of the action button. The button shows only when [action] is set too.
 * @param action Invoked when the action button is tapped; the toast is dismissed right after.
 * @param isClosable Whether the toast has a close button. `true` by default.
 * @param onDismissRequest Invoked when the toast is dismissed by its timeout, the close button or newer toasts
 * pushing it out — not by the action button.
 * */
@Immutable
data class TangemToastMessage(
    val label: TextReference,
    val appearance: TangemToast.Appearance = TangemToast.Appearance.Neutral,
    val icon: ImageVector? = null,
    val duration: TangemToast.Duration = TangemToast.Duration.Short,
    val actionLabel: TextReference? = null,
    val action: (() -> Unit)? = null,
    val isClosable: Boolean = true,
    val onDismissRequest: () -> Unit = {},
) : EventMessage

/**
 * Shows a snackbar.
 *
 * @param message The message to show.
 * @param duration The duration of the snackbar. Optional, [Duration.Short] by default.
 * @param onDismissRequest The action to perform when the snackbar is dismissed. Optional, empty lambda by default.
 * @param actionLabel The label of the action button. Optional, `null` by default.
 * @param action The action to perform when the action button is clicked. Optional, `null` by default.
 * @param isIconTinted Whether [startIconId] takes the snackbar's neutral tint. `false` keeps the asset's own
 * colours, e.g. a coloured status icon. `true` by default.
 * */
@Immutable
data class SnackbarMessage(
    val message: TextReference,
    @field:DrawableRes val startIconId: Int? = null,
    val duration: Duration = Duration.Short,
    val onDismissRequest: () -> Unit = {},
    val actionLabel: TextReference? = null,
    val action: (() -> Unit)? = null,
    val isIconTinted: Boolean = true,
) : EventMessage {

    /**
     * The duration of the snackbar.
     * */
    enum class Duration {

        /**
         * Shows the snackbar for a short period of time.
         * */
        Short,

        /**
         * Shows the snackbar for a long period of time.
         * */
        Long,

        /**
         * Shows the snackbar indefinitely, until dismissed or action performed.
         * */
        Indefinite,
    }
}

/**
 * Shows an alert dialog.
 *
 * @param message The message to show.
 * @param title The title of the dialog. Optional, `null` by default.
 * @param firstAction The first dialog action to perform.
 * @param secondAction The second dialog action to perform. Optional, `null` by default.
 * Performing the second action always dismisses the dialog.
 * @param isDismissable If `false` then dialog can not be dismissed by back button click or by outside click.
 * @param shouldDismissOnFirstAction If `true` then dialog is dismissed when first action is performed,
 * ignoring lambda passed to [EventMessageAction.onClick].
 * `true` by default.
 * @param onDismissRequest The action to perform when the dialog is dismissed.
 * */
@Immutable
data class DialogMessage(
    val message: TextReference,
    val title: TextReference? = null,
    val firstAction: EventMessageAction,
    val secondAction: EventMessageAction? = null,
    val isDismissable: Boolean = true,
    val shouldDismissOnFirstAction: Boolean = true,
    val onDismissRequest: () -> Unit = {},
) : EventMessage {

    companion object {

        /**
         * Builder for [DialogMessage].
         *
         * @param message The message to show.
         * @param title The title of the dialog. Optional, `null` by default.
         * @param isDismissable If `false` then dialog can not be dismissed by back button click or by outside click.
         * `true` by default.
         * @param dismissOnFirstAction If `true` then dialog is dismissed when first action is performed,
         * ignoring lambda passed to [EventMessageAction.onClick].
         * `true` by default.
         * @param onDismissRequest The action to perform when the dialog is dismissed.
         * @param firstActionBuilder The builder for the first action.
         * By default, it builds an action with title "OK".
         * @param secondActionBuilder The builder for the second action. Optional, `null` by default.
         * Performing the second action always dismisses the dialog.
         *
         * @return [DialogMessage] with the specified parameters.
         * */
        operator fun invoke(
            message: TextReference,
            title: TextReference? = null,
            isDismissable: Boolean = true,
            dismissOnFirstAction: Boolean = true,
            onDismissRequest: () -> Unit = {},
            firstActionBuilder: EventMessageAction.BuilderScope.() -> EventMessageAction = { okAction() },
            secondActionBuilder: (EventMessageAction.BuilderScope.() -> EventMessageAction)? = null,
        ): DialogMessage {
            val buttonsScope = EventMessageAction.BuilderScope(onDismissRequest)

            return DialogMessage(
                message = message,
                title = title,
                isDismissable = isDismissable,
                shouldDismissOnFirstAction = dismissOnFirstAction,
                onDismissRequest = onDismissRequest,
                firstAction = firstActionBuilder(buttonsScope),
                secondAction = secondActionBuilder?.invoke(buttonsScope),
            )
        }
    }
}

@Immutable
data class GlobalLoadingMessage(val isShow: Boolean) : EventMessage

/**
 * Shows a bottom sheet.
 *
 * @param messageBottomSheetUM The content of the bottom sheet.
 * */
@Immutable
data class BottomSheetMessage(
    val messageBottomSheetUM: MessageBottomSheetUM,
) : EventMessage

/**
 * Builder for [BottomSheetMessage].
 *
 * @param init The builder lambda with receiver of type [MessageBottomSheetUM].
 *
 * @return [BottomSheetMessage] with the specified content.
 */
@Deprecated(
    message = OLD_DSL_DEPRECATION,
    replaceWith = ReplaceWith("modalMessage(init)", "com.tangem.core.ui.message.modalMessage"),
)
fun bottomSheetMessage(init: @MessageBottomSheetDsl MessageBottomSheetUM.() -> Unit) =
    BottomSheetMessage(messageBottomSheetUM(init))

/**
 * Shows a [com.tangem.core.ui.message.modal.MessageModal].
 *
 * @param messageModalUM The content of the modal.
 * */
@Immutable
data class ModalMessage(
    val messageModalUM: MessageModalUM,
) : EventMessage

/**
 * Builder for [ModalMessage]. See [messageModalUM] for the DSL.
 *
 * @return [ModalMessage] with the specified content.
 */
fun modalMessage(init: MessageModalBuilder.() -> Unit) = ModalMessage(messageModalUM(init))

/**
 * Represents an action button in the dialog.
 *
 * @param title The title of the action.
 * @param isWarning If `true` then the action is highlighted as a warning.
 * @param isEnabled If `false` then the action is disabled.
 * @param onClick The action to perform when the button is clicked.
 * */
data class EventMessageAction(
    val title: TextReference,
    val isWarning: Boolean = false,
    val isEnabled: Boolean = true,
    val onClick: () -> Unit,
) {

    /**
     * Scope for building buttons for the message.
     *
     * @param onDismissRequest The action to perform when the dialog is dismissed.
     * */
    class BuilderScope internal constructor(val onDismissRequest: () -> Unit) {

        /**
         * Builds an action with title "OK".
         *
         * @param onClick The action to perform when the button is clicked. By default, it dismisses the message.
         * */
        fun okAction(onClick: () -> Unit = onDismissRequest) = EventMessageAction(
            title = resourceReference(id = R.string.common_ok),
            onClick = onClick,
        )

        /**
         * Builds an action with title "Cancel".
         *
         * @param onClick The action to perform when the button is clicked. By default, it dismisses the message.
         * */
        fun cancelAction(isWarning: Boolean = false, onClick: () -> Unit = onDismissRequest) = EventMessageAction(
            isWarning = isWarning,
            title = resourceReference(id = R.string.common_cancel),
            onClick = onClick,
        )
    }
}