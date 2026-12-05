package com.tangem.features.earn.impl.picker.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_lightning_20
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.impl.fake.FakeEarnPosition
import com.tangem.features.earn.impl.fake.FakeEarnProductPreset
import com.tangem.features.earn.impl.fake.createFakeEarnProduct
import com.tangem.features.earn.impl.fake.fakeReadyState
import com.tangem.features.earn.impl.fake.fakeSummary
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.impl.picker.ui.state.EarnBenefitUM
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerTab
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM.ContentUM
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnProductCard
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnRisk
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class EarnPickerConverterTest {

    private val lending = createFakeEarnProduct(FakeEarnProductPreset.Lending)
    private val vault = createFakeEarnProduct(FakeEarnProductPreset.Vault)
    private val toggles = object : EarnFeatureToggles {
        override var isGauntletVaultEnabled: Boolean = false
        override val isProductHeroVideosEnabled: Boolean = false
    }
    private val converter = EarnPickerConverter(
        registry = EarnProductsRegistry(products = setOf(lending, vault), rateSources = emptySet()),
        cta = EarnPickerCta(),
        toggles = toggles,
    )

    private val ready = fakeReadyState(FakeEarnProductPreset.Lending, FakeEarnPosition.None)
    private val lendingSummary = fakeSummary(FakeEarnProductPreset.Lending, FakeEarnPosition.None)
        .copy(rateText = stringReference("lending rate"))
    private val vaultSummary = fakeSummary(FakeEarnProductPreset.Vault, FakeEarnPosition.None)
        .copy(rateText = stringReference("vault rate"))

    private val calls = mutableListOf<Call>()
    private val intents = object : EarnPickerClickIntents {
        override fun onProductClick(id: EarnProductId) {
            calls += Call.Product(id)
        }

        override fun onActionClick(offerId: EarnProductId, action: EarnAction) {
            calls += Call.Action(offerId, action)
        }

        override fun onBlockedClick(block: EarnBlock) {
            calls += Call.Blocked(block)
        }

        override fun onAddFundsClick() {
            calls += Call.AddFunds
        }

        override fun onRetryClick(offerId: EarnProductId) {
            calls += Call.Retry(offerId)
        }

        override fun onOverviewRetryClick() {
            calls += Call.OverviewRetry
        }

        override fun onIncentiveClick() {
            calls += Call.Incentive
        }

        override fun onTabClick(tab: EarnPickerTab) {
            calls += Call.Tab(tab)
        }

        override fun onInfoClick(info: EarnRowInfo, row: EarnRowKind?) {
            calls += Call.Info(info, row)
        }

        override fun onLinkClick(url: String, row: EarnRowKind?) {
            calls += Call.Link(url, row)
        }

        override fun onCloseClick() {
            calls += Call.Close
        }
    }

    @BeforeEach
    fun resetCalls() {
        calls.clear()
        toggles.isGauntletVaultEnabled = false
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CardsLayout {

        private val lendingCard = EarnProductCard(
            label = stringReference("Deposit into Aave Lending"),
            withdrawals = stringReference("Instant withdrawals"),
        )

        @Test
        fun `GIVEN toggle on WHEN convert THEN card has the label and risk and withdrawals badges`() {
            // Arrange
            toggles.isGauntletVaultEnabled = true
            val summaries = listOf(lendingSummary.copy(card = lendingCard, risk = EarnRisk.Medium), vaultSummary)

            // Act
            val actual = convert(summaries = summaries)

            // Assert
            assertThat(actual.isCardsLayout).isTrue()
            val card = actual.products.first()
            assertThat(card.title).isEqualTo(lendingCard.label)
            assertThat(card.badges).containsExactly(
                riskBadge(R.string.earn_risk_medium, TangemBadge.Status.Warning),
                TangemBadgeUM(text = lendingCard.withdrawals, size = TangemBadge.Size.X4),
            ).inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun risk(model: RiskModel) {
            // Arrange
            toggles.isGauntletVaultEnabled = true
            val summaries = listOf(lendingSummary.copy(card = null, risk = model.risk))

            // Act
            val actual = convert(summaries = summaries).products.single().badges

            // Assert
            assertThat(actual).containsExactly(model.expected)
        }

        @Test
        fun `GIVEN toggle on and summary without card WHEN convert THEN title falls back and only the risk badge`() {
            // Arrange
            toggles.isGauntletVaultEnabled = true
            val summaries = listOf(lendingSummary.copy(card = null, risk = EarnRisk.Low))

            // Act
            val actual = convert(summaries = summaries).products.single()

            // Assert
            assertThat(actual.title).isEqualTo(lending.title)
            assertThat(actual.badges).containsExactly(riskBadge(R.string.earn_risk_low, TangemBadge.Status.Info))
        }

        @Test
        fun `GIVEN toggle on and details present WHEN convert THEN description moves into details`() {
            // Arrange
            toggles.isGauntletVaultEnabled = true

            // Act
            val actual = convert().content as ContentUM.Ready

            // Assert
            assertThat(actual.description).isNull()
            assertThat(actual.detailsDescription).isEqualTo(ready.description)
        }

        @Test
        fun `GIVEN toggle on and no details WHEN convert THEN description stays on top`() {
            // Arrange
            toggles.isGauntletVaultEnabled = true

            // Act
            val actual = convert(state = ready.copy(details = emptyList())).content as ContentUM.Ready

            // Assert
            assertThat(actual.description).isEqualTo(ready.description)
            assertThat(actual.detailsDescription).isNull()
        }

        @Test
        fun `GIVEN toggle on and selected product with incentive WHEN convert THEN only the selected card glows`() {
            // Arrange
            toggles.isGauntletVaultEnabled = true
            val state = ready.copy(incentiveRate = EarnProductRate(BigDecimal("0.014"), EarnRateType.APY))

            // Act
            val actual = convert(state = state).products.associate { it.id to it.isIncentivised }

            // Assert
            assertThat(actual).containsExactly("lending", true, "vault", false)
        }

        private fun provideTestModels() = listOf(
            RiskModel(EarnRisk.Low, riskBadge(R.string.earn_risk_low, TangemBadge.Status.Info)),
            RiskModel(EarnRisk.Medium, riskBadge(R.string.earn_risk_medium, TangemBadge.Status.Warning)),
            RiskModel(EarnRisk.High, riskBadge(R.string.earn_risk_high, TangemBadge.Status.Error)),
        )

        private fun riskBadge(title: Int, status: TangemBadge.Status) = TangemBadgeUM(
            text = resourceReference(title),
            status = status,
            size = TangemBadge.Size.X4,
        )
    }

    internal data class RiskModel(val risk: EarnRisk, val expected: TangemBadgeUM)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Products {

        @Test
        fun `GIVEN two summaries WHEN convert THEN cards are in summary order with registry titles and rates`() {
            // Arrange
            val summaries = listOf(vaultSummary, lendingSummary)

            // Act
            val actual = convert(summaries = summaries, selectedId = lending.id).cardInfos()

            // Assert
            val expected = listOf(
                CardInfo(id = "vault", title = vault.title, rate = vaultSummary.rateText, isSelected = false),
                CardInfo(id = "lending", title = lending.title, rate = lendingSummary.rateText, isSelected = true),
            )
            assertThat(actual).containsExactlyElementsIn(expected).inOrder()
        }

        @Test
        fun `GIVEN summary with own title WHEN chips built THEN chip shows summary title`() {
            // Arrange
            val offerTitle = stringReference("offer title")
            val summaries = listOf(lendingSummary.copy(title = offerTitle), vaultSummary)

            // Act
            val actual = convert(summaries = summaries).cardInfos()

            // Assert
            val expected = listOf(
                CardInfo(id = "lending", title = offerTitle, rate = lendingSummary.rateText, isSelected = true),
                CardInfo(id = "vault", title = vault.title, rate = vaultSummary.rateText, isSelected = false),
            )
            assertThat(actual).containsExactlyElementsIn(expected).inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN selected summary WHEN convert THEN bar title is its own title or the product title`(
            model: BarTitleModel,
        ) {
            // Arrange
            val summaries = listOf(lendingSummary.copy(title = model.summaryTitle), vaultSummary)

            // Act
            val actual = convert(summaries = summaries).barTitle

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            BarTitleModel(summaryTitle = stringReference("offer title"), expected = stringReference("offer title")),
            BarTitleModel(summaryTitle = null, expected = lending.title),
        )

        @Test
        fun `GIVEN a card WHEN its onClick THEN intents get its product id`() {
            // Arrange
            val cards = convert().products

            // Act
            cards.last().onClick()

            // Assert
            assertThat(calls).containsExactly(Call.Product(vault.id))
        }

        @Test
        fun `GIVEN one summary WHEN convert THEN its card is shown and selected`() {
            // Act
            val actual = convert(summaries = listOf(lendingSummary), selectedId = lending.id).cardInfos()

            // Assert
            val expected = CardInfo(
                id = "lending",
                title = lending.title,
                rate = lendingSummary.rateText,
                isSelected = true,
            )
            assertThat(actual).containsExactly(expected)
        }

        @Test
        fun `GIVEN no summaries WHEN convert THEN there are no cards and the page is still built`() {
            // Act
            val actual = convert(summaries = emptyList())

            // Assert
            assertThat(actual.products).isEmpty()
            assertThat(actual.content).isInstanceOf(ContentUM.Ready::class.java)
        }

        @Test
        fun `GIVEN a summary of a product missing in the registry WHEN convert THEN it has no card`() {
            // Arrange
            val unknown = lendingSummary.copy(productId = EarnProductId("unknown"))

            // Act
            val actual = convert(summaries = listOf(lendingSummary, unknown, vaultSummary)).cardInfos()

            // Assert
            assertThat(actual.map { it.id }).containsExactly("lending", "vault").inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Sections {

        @ParameterizedTest
        @ProvideTestModels
        fun sections(model: SectionsModel) {
            // Act
            val actual = convert(state = model.state).readyContent().sections

            // Assert
            assertThat(actual).containsExactlyElementsIn(model.expected).inOrder()
        }

        private fun provideTestModels() = listOf(
            SectionsModel(
                state = ready,
                expected = listOf(EarnPickerTab.Calculator, EarnPickerTab.Benefits, EarnPickerTab.Details),
            ),
            SectionsModel(
                state = ready.copy(projection = null),
                expected = listOf(EarnPickerTab.Benefits, EarnPickerTab.Details),
            ),
            SectionsModel(
                state = ready.copy(benefits = emptyList()),
                expected = listOf(EarnPickerTab.Calculator, EarnPickerTab.Details),
            ),
            SectionsModel(
                state = ready.copy(details = emptyList()),
                expected = listOf(EarnPickerTab.Calculator, EarnPickerTab.Benefits),
            ),
        )

        @Test
        fun `GIVEN Ready without projection, benefits and details WHEN convert THEN there are no sections`() {
            // Arrange
            val state = ready.copy(projection = null, benefits = emptyList(), details = emptyList(), incentiveRate = null)

            // Act
            val actual = convert(state = state).readyContent()

            // Assert
            val expected = ContentUM.Ready(
                description = ready.description,
                incentive = null,
                sections = persistentListOf(),
                benefits = persistentListOf(),
                details = persistentListOf(),
                onTabClick = actual.onTabClick,
            )
            assertThat(actual).isEqualTo(expected)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Incentive {

        @ParameterizedTest
        @ProvideTestModels
        fun incentive(model: IncentiveModel) {
            // Arrange
            val state = ready.copy(incentiveRate = model.rate)

            // Act
            val actual = convert(state = state).readyContent().incentive

            // Assert
            assertThat(actual != null).isEqualTo(model.hasBadge)
            actual?.let { assertThat(it.badge.iconEnd).isNotNull() }
        }

        @Test
        fun `GIVEN Ready with incentive rate WHEN the badge is clicked THEN intents get onIncentiveClick`() {
            // Arrange
            val incentive = convert(state = ready).readyContent().incentive

            // Act
            incentive?.onClick?.invoke()

            // Assert
            assertThat(incentive).isNotNull()
            assertThat(calls).containsExactly(Call.Incentive)
        }

        private fun provideTestModels() = listOf(
            IncentiveModel(rate = null, hasBadge = false),
            IncentiveModel(rate = EarnProductRate(BigDecimal.ZERO, EarnRateType.APY), hasBadge = false),
            IncentiveModel(rate = EarnProductRate(BigDecimal("0.014"), EarnRateType.APY), hasBadge = true),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Content {

        @Test
        fun `GIVEN Loading WHEN convert THEN content is Loading`() {
            // Act
            val actual = convert(state = EarnProductState.Loading).content

            // Assert
            assertThat(actual).isEqualTo(ContentUM.Loading)
        }

        @Test
        fun `GIVEN Unavailable WHEN convert THEN its onRetryClick calls intents with the product`() {
            // Arrange
            val content = convert(state = EarnProductState.Unavailable).content as ContentUM.Unavailable

            // Act
            content.onRetryClick()

            // Assert
            assertThat(calls).containsExactly(Call.Retry(lending.id))
        }

        @Test
        fun `GIVEN details rows WHEN convert THEN info and link rows report their clicks and a text row has none`() {
            // Arrange
            val info = EarnRowInfo.Text(title = stringReference("title"), text = stringReference("description"))
            val withInfo = EarnRow(stringReference("with"), EarnValue.Text(stringReference("1")), info)
            val link = EarnRow(stringReference("link"), EarnValue.Link(stringReference("Aave"), "https://aave.com"))
            val plain = EarnRow(stringReference("plain"), EarnValue.Text(stringReference("2")))
            val state = ready.copy(details = listOf(withInfo, link, plain))

            // Act
            val details = convert(state = state).readyContent().details
            details[0].onInfoClick?.invoke()
            details[1].onValueClick?.invoke()

            // Assert
            assertThat(details[2].onInfoClick).isNull()
            assertThat(details[2].onValueClick).isNull()
            assertThat(calls).containsExactly(Call.Info(info), Call.Link("https://aave.com")).inOrder()
        }

        @Test
        fun `GIVEN details with kinds WHEN tapping a row info THEN intents get the info and its kind`() {
            // Arrange
            val info = EarnRowInfo.Text(title = stringReference("title"), text = stringReference("description"))
            val risk = EarnRow(stringReference("risk"), EarnValue.Text(stringReference("Low")), info, EarnRowKind.Risk)
            val state = ready.copy(details = listOf(risk))

            // Act
            convert(state = state).readyContent().details.single().onInfoClick?.invoke()

            // Assert
            assertThat(calls).containsExactly(Call.Info(info, EarnRowKind.Risk))
        }

        @Test
        fun `GIVEN a link row with a kind WHEN tapping its value THEN intents get the url and the kind`() {
            // Arrange
            val value = EarnValue.Link(stringReference("Aave"), "https://aave.com")
            val protocol = EarnRow(stringReference("Protocol"), value, kind = EarnRowKind.Protocol)
            val state = ready.copy(details = listOf(protocol))

            // Act
            convert(state = state).readyContent().details.single().onValueClick?.invoke()

            // Assert
            assertThat(calls).containsExactly(Call.Link("https://aave.com", EarnRowKind.Protocol))
        }

        @Test
        fun `GIVEN Ready WHEN onTabClick Benefits THEN intents get the tab`() {
            // Arrange
            val content = convert().readyContent()

            // Act
            content.onTabClick(EarnPickerTab.Benefits)

            // Assert
            assertThat(calls).containsExactly(Call.Tab(EarnPickerTab.Benefits))
        }

        @Test
        fun `GIVEN benefits with an icon WHEN convert THEN benefits carry the icon, title and description`() {
            // Arrange
            val icon = TangemIconUM.Icon(Icons.ic_lightning_20)
            val benefit = EarnTextBlock(stringReference("No lock-ups"), stringReference("Anytime"), icon)
            val state = ready.copy(benefits = listOf(benefit, benefit.copy(icon = null)))

            // Act
            val actual = convert(state = state).readyContent().benefits

            // Assert
            val expected = listOf(
                EarnBenefitUM(icon = icon, title = benefit.title, description = benefit.description),
                EarnBenefitUM(icon = null, title = benefit.title, description = benefit.description),
            )
            assertThat(actual).containsExactlyElementsIn(expected).inOrder()
        }

        @Test
        fun `GIVEN Ready and enough ETH WHEN convert THEN texts and the button come from the product state`() {
            // Act
            val actual = convert(ethBalance = BigDecimal.ONE)
            actual.cta.onClick()
            actual.onClose()

            // Assert
            assertThat(actual.title).isEqualTo(resourceReference(R.string.earn_yield_picker_title))
            assertThat(actual.subtitle).isEqualTo(resourceReference(R.string.earn_yield_picker_subtitle))
            assertThat(actual.barTitle).isEqualTo(lending.title)
            assertThat(actual.readyContent().description).isEqualTo(ready.description)
            assertThat(actual.cta.text).isEqualTo(ready.primary.label)
            assertThat(calls).containsExactly(Call.Action(lending.id, ready.primary.action), Call.Close).inOrder()
        }

        @Test
        fun `GIVEN balance below the minimum WHEN cta clicked THEN intents get onAddFundsClick`() {
            // Act
            val actual = convert(ethBalance = BigDecimal.ZERO)
            actual.cta.onClick()

            // Assert
            assertThat(calls).containsExactly(Call.AddFunds)
        }

        @Test
        fun `GIVEN blocked primary action WHEN cta clicked THEN intents get onBlockedClick with the block`() {
            // Arrange
            val block = EarnBlock(reason = stringReference("blocked"))
            val state = ready.copy(primary = ready.primary.copy(block = block))

            // Act
            convert(state = state).cta.onClick()

            // Assert
            assertThat(calls).containsExactly(Call.Blocked(block))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Placeholders {

        @Test
        fun `GIVEN initial WHEN called THEN Loading content, the fixed texts, no cards and a disabled button`() {
            // Act
            val actual = converter.initial(intents)
            actual.onClose()

            // Assert
            assertThat(actual.title).isEqualTo(resourceReference(R.string.earn_yield_picker_title))
            assertThat(actual.subtitle).isEqualTo(resourceReference(R.string.earn_yield_picker_subtitle))
            assertThat(actual.barTitle).isEqualTo(resourceReference(R.string.earn_yield_picker_title))
            assertThat(actual.products).isEmpty()
            assertThat(actual.content).isEqualTo(ContentUM.Loading)
            assertThat(actual.cta.text).isEqualTo(resourceReference(R.string.eth_yield_start_earning))
            assertThat(actual.cta.isEnabled).isFalse()
            assertThat(calls).containsExactly(Call.Close)
        }

        @Test
        fun `GIVEN unavailable WHEN Retry clicked THEN the overview retry intent is called and the button is disabled`() {
            // Arrange
            val actual = converter.unavailable(intents)

            // Act
            (actual.content as ContentUM.Unavailable).onRetryClick()

            // Assert
            assertThat(actual.products).isEmpty()
            assertThat(actual.cta.text).isEqualTo(resourceReference(R.string.eth_yield_start_earning))
            assertThat(actual.cta.isEnabled).isFalse()
            assertThat(calls).containsExactly(Call.OverviewRetry)
        }
    }

    private fun convert(
        state: EarnProductState = ready,
        summaries: List<EarnProductSummary> = listOf(lendingSummary, vaultSummary),
        selectedId: EarnProductId = lending.id,
        ethBalance: BigDecimal? = BigDecimal.ONE,
    ): EarnPickerUM = converter.convert(
        product = lending,
        state = state,
        summaries = summaries,
        selectedId = selectedId,
        ethBalance = ethBalance,
        capacity = EarnPickerDepositCapacity.Unknown,
        intents = intents,
    )

    private fun EarnPickerUM.readyContent(): ContentUM.Ready = content as ContentUM.Ready

    private fun EarnPickerUM.cardInfos(): List<CardInfo> = products.map {
        CardInfo(id = it.id, title = it.title, rate = it.rate, isSelected = it.isSelected)
    }

    internal data class BarTitleModel(val summaryTitle: TextReference?, val expected: TextReference)

    internal data class SectionsModel(val state: EarnProductState.Ready, val expected: List<EarnPickerTab>)

    internal data class IncentiveModel(val rate: EarnProductRate?, val hasBadge: Boolean)

    private data class CardInfo(val id: String, val title: TextReference, val rate: TextReference, val isSelected: Boolean)

    private sealed interface Call {
        data class Product(val id: EarnProductId) : Call
        data class Action(val offerId: EarnProductId, val action: EarnAction) : Call
        data class Blocked(val block: EarnBlock) : Call
        data object AddFunds : Call
        data class Retry(val offerId: EarnProductId) : Call
        data object OverviewRetry : Call
        data object Incentive : Call
        data class Tab(val tab: EarnPickerTab) : Call
        data class Info(val info: EarnRowInfo, val row: EarnRowKind? = null) : Call
        data class Link(val url: String, val row: EarnRowKind? = null) : Call
        data object Close : Call
    }
}