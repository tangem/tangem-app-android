package com.tangem.features.tokenreceive.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.pushNew
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.domain.models.Asset
import com.tangem.domain.models.TokenReceiveType
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.models.network.Network
import com.tangem.domain.tokens.SaveViewedTokenReceiveWarningUseCase
import com.tangem.domain.tokens.model.analytics.TokenReceiveCopyActionSource
import com.tangem.domain.tokens.model.analytics.TokenReceiveNewAnalyticsEvent
import com.tangem.domain.transaction.usecase.GetReverseResolvedEnsAddressUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.tokenreceive.TokenReceiveFeatureToggles
import com.tangem.features.tokenreceive.component.TokenReceiveModelCallback
import com.tangem.features.tokenreceive.entity.ReceiveAddress
import com.tangem.features.tokenreceive.entity.ReceiveAddress.Type.Ens
import com.tangem.features.tokenreceive.entity.ReceiveAddress.Type.Primary
import com.tangem.features.tokenreceive.entity.TokenReceiveStateFactory
import com.tangem.features.tokenreceive.experiment.AddFundsUpdateVariant
import com.tangem.features.tokenreceive.experiment.GetAddFundsUpdateVariantUseCase
import com.tangem.features.tokenreceive.route.TokenReceiveRoutes
import com.tangem.features.tokenreceive.ui.state.TokenReceiveUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class TokenReceiveModel @Inject constructor(
    private val clipboardManager: ClipboardManager,
    private val shareManager: ShareManager,
    private val getReverseResolvedEnsAddressUseCase: GetReverseResolvedEnsAddressUseCase,
    private val saveViewedTokenReceiveWarningUseCase: SaveViewedTokenReceiveWarningUseCase,
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsEventHandler: AnalyticsEventHandler,
    featureToggles: TokenReceiveFeatureToggles,
    getAddFundsUpdateVariant: GetAddFundsUpdateVariantUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val router: Router,
) : Model(), TokenReceiveModelCallback {

    val params = paramsContainer.require<TokenReceiveComponent.Params>()

    val isNewScreenShown = featureToggles.isAddFundsReceiveEnabled &&
        params.isNewScreenAllowed &&
        getAddFundsUpdateVariant() == AddFundsUpdateVariant.TREATMENT

    private val tokenReceiveStateFactory = TokenReceiveStateFactory(
        cryptoCurrency = params.config.cryptoCurrency,
        addresses = params.config.receiveAddress,
        tokenReceiveNotification = params.config.tokenReceiveNotification,
        tokenReceiveType = params.config.type,
        shouldShowCustomBadge = params.config.shouldShowCustomBadge,
    )

    val stackNavigation = StackNavigation<TokenReceiveRoutes>()

    val receiveHelperNavigation = SlotNavigation<String>()

    private var isSupportChatOpened = false

    val warnings = tokenReceiveStateFactory.getWarnings().toImmutableList()

    internal val state: StateFlow<TokenReceiveUM>
        field = MutableStateFlow<TokenReceiveUM>(tokenReceiveStateFactory.getInitialState(getTokenName()))

    init {
        modelScope.launch {
            load()
        }
    }

    override fun onQrCodeClick(address: String) {
        stackNavigation.pushNew(configuration = TokenReceiveRoutes.QrCode(address = address)) { isSuccess ->
            if (isSuccess) {
                analyticsEventHandler.send(
                    TokenReceiveNewAnalyticsEvent.QrScreenOpened(
                        token = getTokenName(),
                        blockchainName = params.config.cryptoCurrency.network.name,
                    ),
                )
            }
        }
    }

    override fun onCopyClick(address: ReceiveAddress, source: TokenReceiveCopyActionSource) {
        sendCopyActionAnalytic(address, source)
        clipboardManager.setText(text = address.value, isSensitive = true)
    }

    override fun onShareClick(address: String) {
        shareManager.shareText(text = address)
    }

    override fun onHowToReceiveClick(address: String) {
        analyticsEventHandler.send(
            TokenReceiveNewAnalyticsEvent.ButtonHowToReceive(
                token = getTokenName(),
                blockchainName = params.config.cryptoCurrency.network.name,
            ),
        )
        receiveHelperNavigation.activate(address)
    }

    override fun onReceiveHelperDismiss() {
        receiveHelperNavigation.dismiss()
    }

    override fun onNeedHelpClick() {
        modelScope.launch {
            val metaInfo = getWalletMetaInfoUseCase(params.config.userWalletId).getOrNull() ?: return@launch
            router.push(
                UsedeskFeatureEntry(walletMetaInfo = metaInfo, source = AnalyticsParam.ScreensSources.Receive),
            ) {
                isSupportChatOpened = it
            }
        }
    }

    fun onBottomSheetLeftComposition() {
        if (!isSupportChatOpened) return
        isSupportChatOpened = false
        receiveHelperNavigation.dismiss()
    }

    override fun onWarningAcknowledged() {
        stackNavigation.pushNew(configuration = TokenReceiveRoutes.ReceiveAssets) { isSuccess ->
            if (isSuccess) {
                modelScope.launch {
                    saveViewedTokenReceiveWarningUseCase.invoke(
                        when (val asset = params.config.asset) {
                            Asset.Currency -> params.config.cryptoCurrency.name
                            Asset.NFT -> asset.name
                        },
                    )
                }
            }
        }
    }

    internal fun getTokenName(): String {
        return when (val type = params.config.type) {
            is TokenReceiveType.Default -> when (val asset = params.config.asset) {
                Asset.Currency -> params.config.cryptoCurrency.symbol
                Asset.NFT -> asset.name
            }
            is TokenReceiveType.Custom -> type.tokenName
        }
    }

    private suspend fun load() = withContext(dispatchers.default) {
        state.update(tokenReceiveStateFactory::getLoadingState)
        val reverseResolveResult =
            if (params.config.cryptoCurrency.network.nameResolvingType == Network.NameResolvingType.ENS) {
                getReverseResolvedEnsAddressUseCase(
                    userWalletId = params.config.userWalletId,
                    network = params.config.cryptoCurrency.network,
                    addresses = params.config.receiveAddress.map { it.value },
                )
            } else {
                emptyList()
            }
        state.update { tokenReceiveStateFactory.getLoadedState(currentState = it, ensAddress = reverseResolveResult) }
    }

    private fun sendCopyActionAnalytic(receiveAddress: ReceiveAddress, source: TokenReceiveCopyActionSource) {
        val event = when (receiveAddress.type) {
            is Primary -> {
                TokenReceiveNewAnalyticsEvent.ButtonCopyAddress(
                    token = getTokenName(),
                    blockchainName = params.config.cryptoCurrency.network.name,
                    tokenReceiveSource = source,
                )
            }
            Ens -> {
                TokenReceiveNewAnalyticsEvent.ButtonCopyEns(
                    token = getTokenName(),
                    blockchainName = params.config.cryptoCurrency.network.name,
                )
            }
        }
        analyticsEventHandler.send(event)
    }
}