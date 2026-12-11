package com.tangem.features.tangempay.withdraw.bank

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.navigate
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.decompose.navigation.inner.InnerRouter
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.features.tangempay.eligibility.TangemPayCountrySelectorComponent
import com.tangem.features.tangempay.withdraw.bank.amount.TangemPayBankWithdrawAmountComponent
import com.tangem.features.tangempay.withdraw.bank.choice.TangemPayBankWithdrawChoiceComponent
import com.tangem.features.tangempay.withdraw.bank.choice.model.BankWithdrawChoiceConfig
import com.tangem.features.tangempay.withdraw.bank.choice.model.BankWithdrawChoices
import com.tangem.features.tangempay.withdraw.bank.form.TangemPayBankWithdrawFormComponent
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormFields
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawFlow
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.model.ResumeState
import com.tangem.features.tangempay.withdraw.bank.model.TangemPayBankWithdrawModel
import com.tangem.features.tangempay.withdraw.bank.model.cutToAmountThenPreview
import com.tangem.features.tangempay.withdraw.bank.navigation.BankWithdrawEditTarget
import com.tangem.features.tangempay.withdraw.bank.navigation.TangemPayBankWithdrawInnerRoute
import com.tangem.features.tangempay.withdraw.bank.preview.TangemPayBankWithdrawPreviewComponent
import com.tangem.features.tangempay.withdraw.bank.recipients.TangemPayBankWithdrawRecipientsComponent
import com.tangem.features.tangempay.withdraw.bank.success.TangemPayBankWithdrawSuccessComponent
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class TangemPayBankWithdrawComponent(
    appComponentContext: AppComponentContext,
    private val params: Params,
    private val countrySelectorFactory: TangemPayCountrySelectorComponent.Factory,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: TangemPayBankWithdrawModel = getOrCreateModel(params = params)

    private val stackNavigation = StackNavigation<TangemPayBankWithdrawInnerRoute>()

    private val innerRouter = InnerRouter<TangemPayBankWithdrawInnerRoute>(
        stackNavigation = stackNavigation,
        popCallback = { onChildBack() },
    )

    private val childStack = childStack(
        key = "tangemPayBankWithdrawInnerStack",
        source = stackNavigation,
        serializer = TangemPayBankWithdrawInnerRoute.serializer(),
        initialStack = { BankWithdrawFlow.initialStack(params.entry) },
        childFactory = ::screenChild,
    )

    init {
        componentScope.launch {
            val resumeState = model.resumeState.first { state -> state != ResumeState.LOADING }
            if (resumeState == ResumeState.FAILED) leaveResumedConfirm()
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val stack by childStack.subscribeAsState()
        BackHandler(onBack = ::onChildBack)
        Children(modifier = modifier, stack = stack) { child ->
            child.instance.Content(modifier = Modifier.fillMaxSize())
        }
    }

    private fun screenChild(
        config: TangemPayBankWithdrawInnerRoute,
        componentContext: ComponentContext,
    ): ComposableContentComponent = when (config) {
        TangemPayBankWithdrawInnerRoute.Recipients -> TangemPayBankWithdrawRecipientsComponent(
            appComponentContext = childByContext(componentContext = componentContext, router = innerRouter),
            params = TangemPayBankWithdrawRecipientsComponent.Params(
                sourceAccount = params.sourceAccount,
                options = params.options,
                onRecipientSelected = { account ->
                    model.onRecipientSelected(account)
                    pushNext(from = config)
                },
                onCloseFlow = params.onCloseFlow,
            ),
        )
        TangemPayBankWithdrawInnerRoute.Amount -> amountChild(
            step = config,
            componentContext = componentContext,
            returnToPreview = false,
        )
        TangemPayBankWithdrawInnerRoute.TransferType -> choiceChild(
            step = config,
            componentContext = componentContext,
            choice = BankWithdrawChoices.transferType(isThirdParty = model.draft.value.newRecipient.isThirdParty),
            onSelected = { selectedId ->
                model.onTransferTypeSelected(isThirdParty = BankWithdrawChoices.isThirdParty(selectedId))
            },
        )
        TangemPayBankWithdrawInnerRoute.AccountType -> choiceChild(
            step = config,
            componentContext = componentContext,
            choice = BankWithdrawChoices.accountType(selected = model.draft.value.newRecipient.accountType),
            onSelected = { selectedId -> model.onAccountTypeSelected(BankWithdrawChoices.accountTypeOf(selectedId)) },
        )
        TangemPayBankWithdrawInnerRoute.RecipientDetails -> formChild(
            step = config,
            componentContext = componentContext,
            fields = recipientFields(),
            returnToPreview = false,
        )
        TangemPayBankWithdrawInnerRoute.BankDetails -> formChild(
            step = config,
            componentContext = componentContext,
            fields = BankWithdrawFormFields.bankDetails,
            returnToPreview = false,
        )
        TangemPayBankWithdrawInnerRoute.Preview -> previewChild(componentContext = componentContext)
        TangemPayBankWithdrawInnerRoute.Success -> TangemPayBankWithdrawSuccessComponent(
            appComponentContext = childByContext(componentContext = componentContext, router = innerRouter),
            params = TangemPayBankWithdrawSuccessComponent.Params(
                draft = model.draft,
                sourceAccount = params.sourceAccount,
                onDoneClick = params.onCloseFlow,
            ),
            onShown = model::onSuccessShown,
        )
        is TangemPayBankWithdrawInnerRoute.Edit -> editChild(step = config, componentContext = componentContext)
    }

    private fun previewChild(componentContext: ComponentContext): ComposableContentComponent =
        TangemPayBankWithdrawPreviewComponent(
            appComponentContext = childByContext(componentContext = componentContext, router = innerRouter),
            params = TangemPayBankWithdrawPreviewComponent.Params(
                sourceAccount = params.sourceAccount,
                draft = model.draft,
                resumeState = model.resumeState,
                isSuccessShown = model.isSuccessShown,
                onOrderCreated = model::onOrderCreated,
                onTransferSent = model::onTransferSent,
                onDestinationChanged = model::onDestinationChanged,
                onNetworkFeeChanged = model::onNetworkFeeChanged,
                newRecipientListener = model.newRecipientListener,
                onQuoteShown = model::onQuoteShown,
                onCompleted = ::onOrderSigned,
                onTransferOutcomeUnknown = params.onWithdrawSent,
                onCloseFlow = params.onCloseFlow,
                callback = model,
            ),
        )

    private fun editChild(
        step: TangemPayBankWithdrawInnerRoute.Edit,
        componentContext: ComponentContext,
    ): ComposableContentComponent = when (step.target) {
        BankWithdrawEditTarget.Amount -> amountChild(
            step = step,
            componentContext = componentContext,
            returnToPreview = true,
        )
        BankWithdrawEditTarget.RecipientDetails -> formChild(
            step = step,
            componentContext = componentContext,
            fields = recipientFields(),
            returnToPreview = true,
        )
        BankWithdrawEditTarget.BankDetails -> formChild(
            step = step,
            componentContext = componentContext,
            fields = BankWithdrawFormFields.bankDetails,
            returnToPreview = true,
        )
    }

    private fun amountChild(
        step: TangemPayBankWithdrawInnerRoute,
        componentContext: ComponentContext,
        returnToPreview: Boolean,
    ): ComposableContentComponent = TangemPayBankWithdrawAmountComponent(
        appComponentContext = childByContext(componentContext = componentContext, router = innerRouter),
        params = TangemPayBankWithdrawAmountComponent.Params(
            sourceAccount = params.sourceAccount,
            draft = model.draft,
            options = params.options,
            isSavedAccountsLoaded = model.isSavedAccountsLoaded,
            step = step,
            onContinue = { result ->
                model.onAmountConfirmed(result)
                onStepConfirmed(step = step, returnToPreview = returnToPreview)
            },
            onCloseFlow = params.onCloseFlow,
        ),
    )

    private fun choiceChild(
        step: TangemPayBankWithdrawInnerRoute,
        componentContext: ComponentContext,
        choice: BankWithdrawChoiceConfig,
        onSelected: (selectedId: String) -> Unit,
    ): ComposableContentComponent = TangemPayBankWithdrawChoiceComponent(
        appComponentContext = childByContext(componentContext = componentContext, router = innerRouter),
        params = TangemPayBankWithdrawChoiceComponent.Params(
            sourceAccount = params.sourceAccount,
            draft = model.draft,
            step = step,
            config = choice,
            onContinue = { selectedId ->
                onSelected(selectedId)
                pushNext(from = step)
            },
            onCloseFlow = params.onCloseFlow,
        ),
    )

    private fun formChild(
        step: TangemPayBankWithdrawInnerRoute,
        componentContext: ComponentContext,
        fields: ImmutableList<BankWithdrawFormField>,
        returnToPreview: Boolean,
    ): ComposableContentComponent = TangemPayBankWithdrawFormComponent(
        appComponentContext = childByContext(componentContext = componentContext, router = innerRouter),
        params = TangemPayBankWithdrawFormComponent.Params(
            sourceAccount = params.sourceAccount,
            draft = model.draft,
            step = step,
            fields = fields,
            savedAccounts = model.savedAccounts,
            onBack = model::onDetailsFilled,
            onContinue = { result ->
                model.onDetailsFilled(result)
                onStepConfirmed(step = step, returnToPreview = returnToPreview)
            },
            onSavedRecipientSelected = ::onSavedRecipientSelected,
            onRecipientFormOpened = model::onRecipientFormOpened,
            onCloseFlow = params.onCloseFlow,
        ),
        countrySelectorFactory = countrySelectorFactory,
    )

    private fun onSavedRecipientSelected(account: BankAccount) {
        model.onSavedRecipientSelected(account)
        stackNavigation.navigate { stack -> stack.cutToAmountThenPreview() }
    }

    private fun recipientFields(): ImmutableList<BankWithdrawFormField> = BankWithdrawFormFields.recipientDetails(
        isBusiness = params.entry == BankWithdrawEntry.NewBusiness,
        rail = model.draft.value.destination?.rail,
    )

    private fun onOrderSigned() {
        model.onOrderSigned()
        stackNavigation.pushNew(TangemPayBankWithdrawInnerRoute.Success)
    }

    private fun leaveResumedConfirm() {
        if (childStack.value.active.configuration != TangemPayBankWithdrawInnerRoute.Preview) return
        stackNavigation.navigate { listOf(TangemPayBankWithdrawInnerRoute.Amount) }
    }

    private fun onStepConfirmed(step: TangemPayBankWithdrawInnerRoute, returnToPreview: Boolean) {
        if (returnToPreview) {
            stackNavigation.pop()
        } else {
            pushNext(from = step)
        }
    }

    private fun pushNext(from: TangemPayBankWithdrawInnerRoute) {
        val next = BankWithdrawFlow.nextStep(draft = model.draft.value, current = from) ?: return
        stackNavigation.pushNew(next)
    }

    private fun onChildBack() {
        if (childStack.value.backStack.isEmpty()) {
            router.pop()
        } else {
            stackNavigation.pop()
        }
    }

    data class Params(
        val sourceAccount: BankWithdrawSourceAccount,
        val entry: BankWithdrawEntry,
        val options: StateFlow<BankWithdrawOptions>,
        val onCloseFlow: () -> Unit,
        val onWithdrawSent: () -> Unit,
    ) {
        val userWalletId: UserWalletId get() = sourceAccount.userWalletId
    }
}