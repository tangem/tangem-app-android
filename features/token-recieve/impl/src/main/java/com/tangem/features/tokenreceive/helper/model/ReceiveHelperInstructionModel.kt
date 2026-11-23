package com.tangem.features.tokenreceive.helper.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.tokens.model.analytics.TokenReceiveCopyActionSource
import com.tangem.domain.tokens.model.analytics.TokenReceiveNewAnalyticsEvent
import com.tangem.features.tokenreceive.helper.GetReceiveHelperReserveUseCase
import com.tangem.features.tokenreceive.helper.ReceiveHelperInstructionFactory
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperInstructionComponent
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperInstructionUM
import com.tangem.features.tokenreceive.impl.R
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class ReceiveHelperInstructionModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getReceiveHelperReserveUseCase: GetReceiveHelperReserveUseCase,
    private val clipboardManager: ClipboardManager,
    private val messageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val params = paramsContainer.require<ReceiveHelperInstructionComponent.Params>()
    private val currency = params.config.cryptoCurrency

    val state: StateFlow<ReceiveHelperInstructionUM?>
        field = MutableStateFlow<ReceiveHelperInstructionUM?>(null)

    init {
        modelScope.launch { loadInstruction() }
    }

    private suspend fun loadInstruction() {
        val reserve = getReceiveHelperReserveUseCase(userWalletId = params.config.userWalletId, currency = currency)
        val instruction = ReceiveHelperInstructionFactory(currency = currency, reserveAmount = reserve)
            .create(params.exchange)
        state.value = ReceiveHelperInstructionUM(
            intro = instruction.intro,
            steps = instruction.steps,
            tip = instruction.tip,
            address = params.address,
            onCopyAddressClick = ::onCopyAddressClick,
            onNeedHelpClick = ::onNeedHelpClick,
        )
        analyticsEventHandler.send(
            TokenReceiveNewAnalyticsEvent.InstructionOpened(
                token = params.tokenName,
                blockchainName = currency.network.name,
                exchange = params.exchange.exchangeName,
            ),
        )
    }

    private fun onNeedHelpClick() {
        analyticsEventHandler.send(
            TokenReceiveNewAnalyticsEvent.ButtonNeedHelp(
                token = params.tokenName,
                blockchainName = currency.network.name,
                exchange = params.exchange.exchangeName,
            ),
        )
        params.callback.onNeedHelpClick()
    }

    private fun onCopyAddressClick() {
        clipboardManager.setText(text = params.address, isSensitive = true)
        messageSender.send(
            TangemToastMessage(
                label = resourceReference(R.string.wallet_notification_address_copied),
                appearance = TangemToast.Appearance.Success,
                isClosable = false,
            ),
        )
        analyticsEventHandler.send(
            TokenReceiveNewAnalyticsEvent.ButtonCopyAddress(
                token = params.tokenName,
                blockchainName = currency.network.name,
                tokenReceiveSource = TokenReceiveCopyActionSource.Instruction,
                exchange = params.exchange.exchangeName,
            ),
        )
    }
}