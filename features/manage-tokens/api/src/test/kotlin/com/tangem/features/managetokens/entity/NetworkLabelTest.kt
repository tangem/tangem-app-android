package com.tangem.features.managetokens.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.features.managetokens.api.R
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class NetworkLabelTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN network rank and id WHEN toNetworkLabelUM THEN returns rank badge or token standard`(model: LabelModel) {
        // Act
        val actual = model.rank.toNetworkLabelUM(networkId = model.networkId)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        LabelModel(
            rank = NetworkRank.FEATURED,
            networkId = "ethereum",
            expected = badge(R.string.manage_tokens_network_featured_tag, TangemBadge.Status.Warning),
        ),
        LabelModel(
            rank = NetworkRank.POPULAR,
            networkId = "ethereum",
            expected = badge(R.string.manage_tokens_network_popular_tag, TangemBadge.Status.Violet),
        ),
        LabelModel(
            rank = NetworkRank.MAIN,
            networkId = "ethereum",
            expected = badge(R.string.manage_tokens_network_main_tag, TangemBadge.Status.Info),
        ),
        LabelModel(
            rank = NetworkRank.MAIN_L2,
            networkId = "arbitrum-one",
            expected = badge(R.string.manage_tokens_network_main_l2_tag, TangemBadge.Status.Info),
        ),
        LabelModel(rank = NetworkRank.OTHER, networkId = "ethereum", expected = NetworkLabelUM.Text("ERC20")),
        LabelModel(rank = NetworkRank.OTHER, networkId = "binance-smart-chain", expected = NetworkLabelUM.Text("BEP20")),
        LabelModel(rank = NetworkRank.OTHER, networkId = "chiliz", expected = NetworkLabelUM.Text("CAP20")),
        LabelModel(rank = NetworkRank.OTHER, networkId = "the-open-network", expected = NetworkLabelUM.Text("TON")),
        LabelModel(rank = NetworkRank.OTHER, networkId = "arbitrum-one", expected = null),
        LabelModel(rank = NetworkRank.OTHER, networkId = "unknown-network", expected = null),
    )

    data class LabelModel(val rank: NetworkRank, val networkId: String, val expected: NetworkLabelUM?)

    private fun badge(textRes: Int, status: TangemBadge.Status) = NetworkLabelUM.Badge(
        TangemBadgeUM(text = resourceReference(textRes), status = status, size = TangemBadge.Size.X4),
    )
}