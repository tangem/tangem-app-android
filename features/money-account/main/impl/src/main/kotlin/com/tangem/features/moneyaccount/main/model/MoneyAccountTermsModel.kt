package com.tangem.features.moneyaccount.main.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.features.moneyaccount.main.component.MoneyAccountTermsComponent
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountTermsUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@Stable
@ModelScoped
internal class MoneyAccountTermsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val urlOpener: UrlOpener,
) : Model() {

    private val params = paramsContainer.require<MoneyAccountTermsComponent.Params>()

    val uiState: StateFlow<MoneyAccountTermsUM>
        field = MutableStateFlow(
            MoneyAccountTermsUM(
                termsDocuments = params.termsDocuments.map { document ->
                    MoneyAccountTermsUM.TermsDocumentUM(
                        id = document.id,
                        name = document.displayName,
                        onClick = { urlOpener.openUrl(document.url) },
                    )
                }.toImmutableList(),
                onAgreeClick = ::onAgreeClick,
                onDismiss = ::onDismiss,
            ),
        )

    fun onDismiss() {
        params.callback.onTermsDismiss()
    }

    private fun onAgreeClick() {
        // TODO v_rodionov: #[REDACTED_TASK_KEY]
    }
}