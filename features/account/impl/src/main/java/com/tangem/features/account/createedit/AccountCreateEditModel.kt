package com.tangem.features.account.createedit

import androidx.annotation.StringRes
import com.tangem.common.ui.account.AccountNameUM
import com.tangem.common.ui.account.CryptoPortfolioIconConverter
import com.tangem.common.ui.account.accountLimitReachedDialog
import com.tangem.common.ui.account.toDomain
import com.tangem.common.ui.account.toUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.ToastMessage
import com.tangem.core.ui.utils.showErrorDialog
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.usecase.AddCryptoPortfolioUseCase
import com.tangem.domain.account.usecase.GetUnoccupiedAccountIndexUseCase
import com.tangem.domain.account.usecase.UpdateCryptoPortfolioUseCase
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.domain.models.account.DerivationIndex
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.account.AccountCreateEditComponent
import com.tangem.features.account.analytics.AccountSettingsAnalyticEvents
import com.tangem.features.account.analytics.AccountSettingsAnalyticEvents.Companion.toAnalyticSource
import com.tangem.features.account.analytics.WalletSettingsAccountAnalyticEvents
import com.tangem.features.account.createedit.entity.AccountCreateEditUM
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.resetDerivationIndex
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.toggleProgress
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.updateButton
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.updateColorSelect
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.updateDerivationIndex
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.updateIconSelect
import com.tangem.features.account.createedit.entity.AccountCreateEditUMBuilder.Companion.updateName
import com.tangem.features.account.createedit.error.AccountFeatureError
import com.tangem.features.account.createedit.wallet.AccountCreateWalletSelector
import com.tangem.features.commonfeatures.api.portfolioselector.AccountWalletPicker
import com.tangem.features.managetokens.component.ManageTokensFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class AccountCreateEditModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val messageSender: UiMessageSender,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val updateCryptoPortfolioUseCase: UpdateCryptoPortfolioUseCase,
    private val addCryptoPortfolioUseCase: AddCryptoPortfolioUseCase,
    private val getUnoccupiedAccountIndexUseCase: GetUnoccupiedAccountIndexUseCase,
    private val analyticsExceptionHandler: AnalyticsExceptionHandler,
    private val analyticsEventHandler: AnalyticsEventHandler,
    accountWalletPickerFactory: AccountWalletPicker.Factory,
) : Model() {

    private val params = paramsContainer.require<AccountCreateEditComponent.Params>()
    private val umBuilder = AccountCreateEditUMBuilder(params)

    val uiState: StateFlow<AccountCreateEditUM>
        field = MutableStateFlow(value = getInitialState())

    val walletSelector: AccountCreateWalletSelector? = (params as? AccountCreateEditComponent.Params.Create)
        ?.let { create ->
            AccountCreateWalletSelector(
                initialWalletId = create.userWalletId,
                scope = modelScope,
                picker = accountWalletPickerFactory.create(scope = modelScope),
                onFullWalletPicked = {
                    messageSender.send(
                        accountLimitReachedDialog(limit = AccountList.MAX_CRYPTO_PORTFOLIO_ACCOUNTS_COUNT),
                    )
                },
            )
        }

    /** The last wallet whose free index loaded: where a failed switch falls back to. */
    private var lastLoadedWalletId: UserWalletId? = null

    init {
        when (params) {
            is AccountCreateEditComponent.Params.Create -> observeWalletSelection()
            is AccountCreateEditComponent.Params.Edit -> {
                val derivationIndex = params.account.derivationIndex.value
                val event = AccountSettingsAnalyticEvents.AccountEditScreenOpened(derivationIndex)
                analyticsEventHandler.send(event)
            }
        }
    }

    private fun unsaveChangeDialog() {
        val secondAction = EventMessageAction(
            title = resourceReference(R.string.account_unsaved_dialog_action_first),
            onClick = {},
        )
        val firstAction = EventMessageAction(
            title = resourceReference(R.string.account_unsaved_dialog_action_second),
            isWarning = true,
            onClick = { router.pop() },
        )
        val messageRes = when (params) {
            is AccountCreateEditComponent.Params.Create -> R.string.account_unsaved_dialog_message_create
            is AccountCreateEditComponent.Params.Edit -> R.string.account_unsaved_dialog_message_edit
        }
        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.account_unsaved_dialog_title),
                message = resourceReference(messageRes),
                firstActionBuilder = { firstAction },
                secondActionBuilder = { secondAction },
            ),
        )
    }

    private fun onConfirmClick() = modelScope.launch {
        when (params) {
            is AccountCreateEditComponent.Params.Create -> createNewCryptoPortfolio(params)
            is AccountCreateEditComponent.Params.Edit -> editCryptoPortfolio(params)
        }
    }

    private suspend fun createNewCryptoPortfolio(params: AccountCreateEditComponent.Params.Create) {
        val state = uiState.value
        val name = state.account.name.toDomain().getOrNull() ?: return
        val icon = CryptoPortfolioIconConverter.convertBack(state.account.portfolioIcon)
        val index = state.account.derivationInfo.index ?: return
        val derivationIndex = DerivationIndex(value = index).getOrNull() ?: return
        val event = AccountSettingsAnalyticEvents.ButtonAddNewAccount(
            name = name,
            icon = icon,
            accountDerivation = derivationIndex.value,
        )
        analyticsEventHandler.send(event)

        uiState.value = uiState.value.toggleProgress(showProgress = true)
        val result = addCryptoPortfolioUseCase(
            userWalletId = walletSelector?.selectedWalletId?.value ?: params.userWalletId,
            accountName = name,
            icon = icon,
            derivationIndex = derivationIndex,
        )
        uiState.value = uiState.value.toggleProgress(showProgress = false)

        result
            .onLeft { error -> handleAddAccountError(error, derivationIndex.value) }
            .onRight { account ->
                analyticsEventHandler.send(WalletSettingsAccountAnalyticEvents.AccountCreated())
                showMessage(R.string.account_create_success_message)
                val route = ManageTokensFeatureEntry.ManageTokens(
                    source = ManageTokensFeatureEntry.ManageTokens.Source.ACCOUNT,
                    accountId = account.accountId,
                )
                router.replaceCurrent(route)
            }
    }

    private fun handleAddAccountError(error: AddCryptoPortfolioUseCase.Error, derivationIndex: Int) {
        val event = AccountSettingsAnalyticEvents.AccountError(
            source = params.toAnalyticSource(),
            accountDerivation = derivationIndex,
            error = when (error) {
                is AddCryptoPortfolioUseCase.Error.AccountListRequirementsNotMet -> error.cause.tag
                is AddCryptoPortfolioUseCase.Error.DataOperationFailed -> error.cause.message.orEmpty()
            },
        )
        analyticsEventHandler.send(event)

        val isDuplicateAccountNamesError = (error as? AddCryptoPortfolioUseCase.Error.AccountListRequirementsNotMet)
            ?.cause is AccountList.Error.DuplicateAccountNames
        when {
            isDuplicateAccountNamesError -> showAccountNameExist()
            else -> {
                showSomethingWrong()
                logError(error = AccountFeatureError.CreateAccount.FailedToCreateAccount(cause = error))
            }
        }
    }

    private suspend fun editCryptoPortfolio(params: AccountCreateEditComponent.Params.Edit) {
        val state = uiState.value
        val name = state.account.name.toDomain().getOrNull() ?: return
        val icon = CryptoPortfolioIconConverter.convertBack(state.account.portfolioIcon)
        val isNewName = name != params.account.accountName
        val isNewIcon = icon != params.account.icon
        val derivationIndex = params.account.derivationIndex.value
        analyticsEventHandler.send(AccountSettingsAnalyticEvents.ButtonSave(name, icon, derivationIndex))

        uiState.value = uiState.value.toggleProgress(showProgress = true)
        val result = updateCryptoPortfolioUseCase(
            icon = if (isNewIcon) icon else null,
            accountName = if (isNewName) name else null,
            accountId = params.account.accountId,
        )
        uiState.value = uiState.value.toggleProgress(showProgress = false)

        result
            .onLeft { error -> handleEditAccountError(error, params.account.derivationIndex.value) }
            .onRight {
                showMessage(R.string.account_edit_success_message)
                router.pop()
            }
    }

    private fun handleEditAccountError(error: UpdateCryptoPortfolioUseCase.Error, derivationIndex: Int?) {
        val event = AccountSettingsAnalyticEvents.AccountError(
            source = params.toAnalyticSource(),
            accountDerivation = derivationIndex,
            error = when (error) {
                is UpdateCryptoPortfolioUseCase.Error.AccountListRequirementsNotMet -> error.cause.tag
                is UpdateCryptoPortfolioUseCase.Error.DataOperationFailed -> error.cause.message.orEmpty()
                UpdateCryptoPortfolioUseCase.Error.NothingToUpdate -> error::class.simpleName.orEmpty()
            },
        )
        analyticsEventHandler.send(event)
        val isDuplicateAccountNamesError = (error as? UpdateCryptoPortfolioUseCase.Error.AccountListRequirementsNotMet)
            ?.cause is AccountList.Error.DuplicateAccountNames
        when {
            isDuplicateAccountNamesError -> showAccountNameExist()
            else -> {
                showSomethingWrong()
                logError(error = AccountFeatureError.EditAccount.FailedToEditAccount(cause = error))
            }
        }
    }

    private fun showMessage(@StringRes id: Int) {
        val message = resourceReference(id)
        messageSender.send(ToastMessage(message = message))
    }

    private fun onCloseClick() {
        if (uiState.value.hasUnsavedChanges) unsaveChangeDialog() else router.pop()
    }

    private fun onIconSelect(icon: CryptoPortfolioIcon.Icon) {
        uiState.update { currentState ->
            currentState.updateIconSelect(icon)
                .validateNewState()
        }
    }

    private fun onColorSelect(color: CryptoPortfolioIcon.Color) {
        uiState.update { currentState ->
            currentState.updateColorSelect(color)
                .validateNewState()
        }
    }

    private fun onNameChange(name: AccountNameUM) {
        val isNotEmptyCustomName = (name as? AccountNameUM.Custom)?.raw?.isNotEmpty() == true
        if (!name.isValidName() && isNotEmptyCustomName) {
            TangemLogger.d("Invalid account name: $name")
            return
        }

        uiState.update { currentState ->
            currentState.updateName(name)
                .validateNewState()
        }
    }

    private fun AccountCreateEditUM.validateNewState(): AccountCreateEditUM {
        val isValidName = this.account.name.isValidName()
        val hasUnsavedChanges = when (params) {
            is AccountCreateEditComponent.Params.Create -> isValidName
            is AccountCreateEditComponent.Params.Edit -> {
                val oldName = params.account.accountName.toUM()
                val oldIcon = CryptoPortfolioIconConverter.convert(params.account.icon)

                val isNewName = this.account.name.trim() != oldName
                val isNewIcon = this.account.portfolioIcon != oldIcon
                isValidName && (isNewName || isNewIcon)
            }
        }
        // In Create the index belongs to the selected wallet and is reloaded whenever the wallet changes
        val isIndexReady = params is AccountCreateEditComponent.Params.Edit || account.derivationInfo.index != null
        return this.updateButton(isButtonEnabled = hasUnsavedChanges && isIndexReady)
            .copy(hasUnsavedChanges = hasUnsavedChanges)
    }

    private fun AccountNameUM.isValidName(): Boolean = this.toDomain().isRight()

    private fun getInitialState(): AccountCreateEditUM {
        return AccountCreateEditUM(
            title = umBuilder.toolbarTitle,
            account = umBuilder.initAccountUM(::onNameChange),
            colorsState = umBuilder.initColorsUM(::onColorSelect),
            iconsState = umBuilder.initIconsUM(::onIconSelect),
            buttonState = umBuilder.initButtonUM(::onConfirmClick),
            wallet = null,
            onCloseClick = ::onCloseClick,
        )
    }

    private fun observeWalletSelection() {
        val selector = walletSelector ?: return
        selector.walletRow
            .onEach { wallet -> uiState.update { it.copy(wallet = wallet) } }
            .launchIn(modelScope)
        modelScope.launch { selector.selectedWalletId.collectLatest(::updateDerivationInfo) }
    }

    private suspend fun updateDerivationInfo(userWalletId: UserWalletId) {
        // The previous wallet's index must not be submitted while the new one is loading
        uiState.update { it.resetDerivationIndex().validateNewState() }
        // withContext resumes on main only if this collection is still current, so a superseded wallet's
        // index can't land after the reset above
        withContext(dispatchers.default) { getUnoccupiedAccountIndexUseCase(userWalletId = userWalletId) }
            .onRight { derivationIndex ->
                lastLoadedWalletId = userWalletId
                uiState.update {
                    it.updateDerivationIndex(derivationIndex = derivationIndex.value).validateNewState()
                }
            }
            .onLeft { cause ->
                val error = AccountFeatureError.CreateAccount.UnableToGetDerivationIndex(cause)
                logError(error = error, params = mapOf("cause" to cause.toString()))

                // Re-selecting the failing wallet wouldn't reload it, so there's nothing left to fall back to
                val fallbackWalletId = lastLoadedWalletId?.takeIf { it != userWalletId }
                messageSender.showErrorDialog(
                    universalError = error,
                    onDismiss = {
                        if (fallbackWalletId == null) router.pop() else walletSelector?.select(fallbackWalletId)
                    },
                )
            }
    }

    private fun logError(error: AccountFeatureError, params: Map<String, String> = emptyMap()) {
        val exception = IllegalStateException(error.toString())

        TangemLogger.e("Error", exception)

        analyticsExceptionHandler.sendException(
            event = ExceptionAnalyticsEvent(exception = exception, params = params),
        )
    }

    private fun showSomethingWrong() {
        val dialogMessage = DialogMessage(
            title = resourceReference(R.string.common_something_went_wrong),
            message = resourceReference(R.string.account_generic_error_dialog_message),
        )
        messageSender.send(dialogMessage)
    }

    private fun showAccountNameExist() {
        val dialogMessage = DialogMessage(
            title = resourceReference(R.string.account_form_name_already_exist_error_title),
            message = resourceReference(R.string.account_form_name_already_exist_error_description),
        )
        messageSender.send(dialogMessage)
    }
}

private fun AccountNameUM.trim(): AccountNameUM = when (this) {
    is AccountNameUM.Custom -> this.toDomain().getOrNull()?.toUM() ?: this
    AccountNameUM.DefaultMain -> this
}