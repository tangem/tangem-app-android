package com.tangem.features.kyc

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.error.UniversalError
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.domain.tangempay.KycStartInfo
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.repository.KycRepository
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkOpenFailReason
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@Stable
@ModelScoped
internal class DefaultKycModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val analytics: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
    private val kycRepository: KycRepository,
    private val tangemPayEligibilityManager: TangemPayEligibilityManager,
    private val networkConnectionManager: NetworkConnectionManager,
) : Model() {

    private val params: KycComponent.Params = paramsContainer.require()

    private val _uiState: MutableStateFlow<KycStartInfo?> = MutableStateFlow(null)
    val uiState = _uiState.asStateFlow()

    init {
        analytics.send(
            TangemPayAnalyticsEvents.KycFlowOpened(source = params.origin.source, kycCase = params.origin.kycCase),
        )
        modelScope.launch { loadStartInfo() }
    }

    private suspend fun loadStartInfo() {
        kycRepository.getKycStartInfo(params.userWalletId).fold(
            ifLeft = ::onStartInfoFailed,
            ifRight = { startInfo ->
                _uiState.emit(startInfo)
                tangemPayEligibilityManager.reset()
            },
        )
    }

    private fun onStartInfoFailed(error: UniversalError) {
        TangemLogger.e("Failed to load KYC start info, error code: ${error.errorCode}")
        val reason = if (networkConnectionManager.isOnlineSync) {
            KycSdkOpenFailReason.TOKEN_FAILED
        } else {
            KycSdkOpenFailReason.NETWORK
        }
        analytics.send(
            TangemPayAnalyticsEvents.KycSdkOpenFailed(
                reason = reason,
                source = params.origin.source,
                kycCase = params.origin.kycCase,
            ),
        )
    }
}