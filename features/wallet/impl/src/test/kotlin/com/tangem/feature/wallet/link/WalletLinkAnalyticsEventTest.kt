package com.tangem.feature.wallet.link

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.registration.WalletLinkError.Failed.Stage
import com.tangem.feature.wallet.link.WalletLinkAnalyticsEvent.Source
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletLinkAnalyticsEventTest {

    @ParameterizedTest
    @EnumSource(Source::class)
    fun `GIVEN source WHEN wallet linked created THEN source sent`(source: Source) {
        // Act
        val event = WalletLinkAnalyticsEvent.WalletLinked(source)

        // Assert
        assertThat(event.id).isEqualTo("[Backend Auth] Wallet Linked")
        assertThat(event.params).isEqualTo(mapOf("Source" to expectedSource(source)))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN failed link WHEN registration failed created THEN all params sent`(model: FailedModel) {
        // Act
        val event = WalletLinkAnalyticsEvent.WalletRegistrationFailed(
            userWallet = model.userWallet,
            error = WalletLinkError.Failed(stage = model.stage, reason = "timeout"),
            source = model.source,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Backend Auth] Wallet Registration Failed")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Wallet Type" to model.expectedWalletType,
                "Stage" to model.expectedStage,
                "Reason" to "timeout",
                "Source" to expectedSource(model.source),
            ),
        )
    }

    private fun provideTestModels(): List<FailedModel> {
        val wallets = listOf<Pair<UserWallet, String>>(
            mockk<UserWallet.Cold>() to "Cold",
            mockk<UserWallet.Hot>() to "Mobile",
        )
        val stages = listOf(
            Stage.Register to "Register",
            Stage.Nonce to "Nonce",
            Stage.Prepare to "Prepare",
            Stage.Submit to "Submit",
        )
        return Source.entries.flatMap { source ->
            wallets.flatMap { (wallet, walletType) ->
                stages.map { (stage, stageName) ->
                    FailedModel(
                        userWallet = wallet,
                        stage = stage,
                        source = source,
                        expectedWalletType = walletType,
                        expectedStage = stageName,
                    )
                }
            }
        }
    }

    private fun expectedSource(source: Source): String = when (source) {
        Source.Banner -> "Banner"
        Source.BottomSheet -> "Bottom Sheet"
    }

    internal data class FailedModel(
        val userWallet: UserWallet,
        val stage: Stage,
        val source: Source,
        val expectedWalletType: String,
        val expectedStage: String,
    ) {
        override fun toString(): String = "$expectedWalletType / $expectedStage / $source"
    }
}