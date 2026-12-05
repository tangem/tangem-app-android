package com.tangem.features.tangempay.support.model

import android.os.Build
import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.ToastMessage
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.support.ui.state.PaySupportAddressUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.info.AppInfoProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class PaySupportAddressModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val clipboardManager: ClipboardManager,
    private val analytics: AnalyticsEventHandler,
    private val uiMessageSender: UiMessageSender,
    private val appInfoProvider: AppInfoProvider,
    private val shareManager: ShareManager,
) : Model() {

    private val params = paramsContainer.require<PaySupportAddressComponent.Params>()
    private var copiedIconResetJob: Job? = null

    val uiState: StateFlow<PaySupportAddressUM>
        field = MutableStateFlow(
            PaySupportAddressUM(
                address = params.address,
                isCopied = false,
                onCopyClick = ::onCopyClick,
                onShareLogsClick = ::onShareLogsClick,
            ),
        )

    private fun onCopyClick() {
        clipboardManager.setText(text = params.address, isSensitive = false)
        analytics.send(TangemPayAnalyticsEvents.SupportEmailCopied(sourceId = params.sourceId))
        if (appInfoProvider.sdkVersion < Build.VERSION_CODES.TIRAMISU) {
            uiMessageSender.send(ToastMessage(message = resourceReference(R.string.common_copied)))
        }
        showCopiedIcon()
    }

    private fun showCopiedIcon() {
        uiState.update { it.copy(isCopied = true) }
        copiedIconResetJob?.cancel()
        copiedIconResetJob = modelScope.launch {
            delay(COPIED_ICON_DURATION_MS)
            uiState.update { it.copy(isCopied = false) }
        }
    }

    private fun onShareLogsClick() {
        val archive = params.logsPath?.let(::File)?.takeIf(File::exists)
        if (archive == null) {
            TangemLogger.e("Pay support archive is missing, nothing to share")
            return
        }
        shareManager.shareFile(file = archive, mimeType = ZIP_MIME_TYPE)
    }

    private companion object {
        const val COPIED_ICON_DURATION_MS = 1_500L
        const val ZIP_MIME_TYPE = "application/zip"
    }
}