package com.tangem.features.managetokens.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.managetokens.component.ManageTokensSource

internal sealed class CustomTokenAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(
    category = "Manage Tokens / Custom Token",
    event = event,
    params = params,
) {

    enum class Validation(val value: String) {

        OK(value = "Ok"),
        ERROR(value = "Error"),
        ;

        companion object {

            fun from(isValid: Boolean): String {
                val status = if (isValid) OK else ERROR

                return status.value
            }
        }
    }

    class ScreenOpened(source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Screen Opened",
        params = mapOf(AnalyticsParam.Key.SOURCE to source.analyticsName),
    )

    class CustomTokenWasAdded(
        currencySymbol: String,
        derivationPath: String,
        source: ManageTokensSource,
    ) : CustomTokenAnalyticsEvent(
        event = "Custom Token Was Added",
        params = mapOf(
            AnalyticsParam.Key.TOKEN_PARAM to currencySymbol,
            DERIVATION to derivationPath,
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    )

    class AddTokenToAnotherAccount(
        currencySymbol: String,
        derivationPath: String,
    ) : AnalyticsEvent(
        category = "Settings / Account",
        event = "Button - Add Token To Another Account",
        params = mapOf(
            AnalyticsParam.Key.TOKEN_PARAM to currencySymbol,
            DERIVATION to derivationPath,
        ),
    )

    class NetworkSelected(networkName: String, source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Network Selected",
        params = mapOf(
            AnalyticsParam.Key.BLOCKCHAIN to networkName,
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    )

    class DerivationSelected(derivationName: String, source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Derivation Selected",
        params = mapOf(
            DERIVATION to derivationName,
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    )

    class Address(isValid: Boolean, source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Address",
        params = mapOf(
            VALIDATION to Validation.from(isValid),
            AnalyticsParam.Key.SOURCE to source.analyticsName,
        ),
    )

    class Name(source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Name",
        params = mapOf(AnalyticsParam.Key.SOURCE to source.analyticsName),
    )

    class Symbol(source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Symbol",
        params = mapOf(AnalyticsParam.Key.SOURCE to source.analyticsName),
    )

    class Decimals(source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Custom Token Decimals",
        params = mapOf(AnalyticsParam.Key.SOURCE to source.analyticsName),
    )

    class ButtonCustomToken(source: ManageTokensSource) : CustomTokenAnalyticsEvent(
        event = "Button - Custom Token",
        params = mapOf(AnalyticsParam.Key.SOURCE to source.analyticsName),
    )
}

private const val DERIVATION = "Derivation"
private const val VALIDATION = "Validation"