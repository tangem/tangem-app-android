package com.tangem.tap.domain.walletregistration

import com.google.common.truth.Truth.assertThat
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.Source
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BackendAuthAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source WHEN wallet linked created THEN source sent`(model: SourceModel) {
        // Act
        val event = BackendAuthAnalyticsEvent.WalletLinked(model.source)

        // Assert
        assertThat(event.id).isEqualTo("[Backend Auth] Wallet Linked")
        assertThat(event.params).isEqualTo(mapOf("Source" to model.expected))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source WHEN registration failed created THEN all params sent`(model: SourceModel) {
        // Act
        val event = WalletRegistrationFailed(
            walletType = WalletRegistrationFailed.WalletType.Cold,
            stage = WalletRegistrationFailed.Stage.Nonce,
            reason = "timeout",
            source = model.source,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Backend Auth] Wallet Registration Failed")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Wallet Type" to "Cold",
                "Stage" to "Nonce",
                "Reason" to "timeout",
                "Source" to model.expected,
            ),
        )
    }

    private fun provideTestModels() = listOf(
        SourceModel(Source.Scan, "Scan"),
        SourceModel(Source.CreateWallet, "Create Wallet"),
        SourceModel(Source.ImportWallet, "Import Wallet"),
        SourceModel(Source.Upgrade, "Upgrade"),
        SourceModel(Source.Backup, "Backup"),
        SourceModel(Source.Derivation, "Derivation"),
        SourceModel(Source.Sign, "Sign"),
        SourceModel(Source.AppLaunch, "App Launch"),
        SourceModel(Source.Unlock, "Unlock"),
    )

    internal data class SourceModel(val source: Source, val expected: String)
}