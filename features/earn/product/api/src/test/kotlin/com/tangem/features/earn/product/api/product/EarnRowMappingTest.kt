package com.tangem.features.earn.product.api.product

import com.google.common.truth.Truth.assertThat
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_16
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.earn.api.ui.EarnHowItWorksUM
import com.tangem.features.earn.api.ui.EarnRowInfoUM
import com.tangem.features.earn.api.ui.EarnRowUM
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EarnRowMappingTest {

    @Test
    fun `GIVEN row with info WHEN toUM and info clicked THEN callback receives that info`() {
        // Arrange
        val info = EarnRowInfo.Text(title = stringReference("APY"), text = stringReference("Annual percentage yield"))
        val row = createRow(info = info)
        val received = mutableListOf<EarnRowInfo>()

        // Act
        row.toUM(onInfoClick = received::add, onLinkClick = {}).onInfoClick?.invoke()

        // Assert
        assertThat(received).containsExactly(info)
    }

    @Test
    fun `GIVEN row with info WHEN toUM without click THEN callback is not invoked`() {
        // Arrange
        val row = createRow(info = createInfo())
        val received = mutableListOf<EarnRowInfo>()

        // Act
        row.toUM(onInfoClick = received::add, onLinkClick = {})

        // Assert
        assertThat(received).isEmpty()
    }

    @Test
    fun `GIVEN row with info WHEN toUM and info clicked twice THEN callback is invoked each time`() {
        // Arrange
        val info = createInfo()
        val row = createRow(info = info)
        val received = mutableListOf<EarnRowInfo>()

        // Act
        val onInfoClick = row.toUM(onInfoClick = received::add, onLinkClick = {}).onInfoClick
        onInfoClick?.invoke()
        onInfoClick?.invoke()

        // Assert
        assertThat(received).containsExactly(info, info)
    }

    @Test
    fun `GIVEN row without info WHEN toUM THEN onInfoClick is null and texts are carried over`() {
        // Arrange
        val label = stringReference("Rewards")
        val value = stringReference("0.5 ETH")
        val row = createRow(label = label, value = EarnValue.Text(value), info = null)

        // Act
        val actual = row.toUM(onInfoClick = {}, onLinkClick = {})

        // Assert
        assertThat(actual).isEqualTo(EarnRowUM(label = label, value = value, onInfoClick = null))
    }

    @Test
    fun `GIVEN row with info WHEN toUM THEN label and value are carried over and onInfoClick is set`() {
        // Arrange
        val label = stringReference("Rewards")
        val value = stringReference("0.5 ETH")
        val row = createRow(label = label, value = EarnValue.Text(value), info = createInfo())

        // Act
        val actual = row.toUM(onInfoClick = {}, onLinkClick = {})

        // Assert
        val expected = EarnRowUM(label = label, value = value, onInfoClick = null)
        assertThat(actual.onInfoClick).isNotNull()
        assertThat(actual.copy(onInfoClick = null)).isEqualTo(expected)
    }

    @Test
    fun `GIVEN row with link value WHEN toUM and value clicked THEN callback receives the url`() {
        // Arrange
        val row = createRow(value = EarnValue.Link(text = stringReference("Aave"), url = "https://aave.com"))
        val opened = mutableListOf<String>()

        // Act
        val actual = row.toUM(onInfoClick = {}, onLinkClick = opened::add)
        actual.onValueClick?.invoke()

        // Assert
        assertThat(actual.value).isEqualTo(stringReference("Aave"))
        assertThat(opened).containsExactly("https://aave.com")
    }

    @Test
    fun `GIVEN row with link value WHEN toUM without click THEN the url is not opened`() {
        // Arrange
        val row = createRow(value = EarnValue.Link(text = stringReference("Aave"), url = "https://aave.com"))
        val opened = mutableListOf<String>()

        // Act
        row.toUM(onInfoClick = {}, onLinkClick = opened::add)

        // Assert
        assertThat(opened).isEmpty()
    }

    @Test
    fun `GIVEN row with link value WHEN toUM without link handler THEN value is not clickable`() {
        // Arrange
        val row = createRow(value = EarnValue.Link(text = stringReference("Aave"), url = "https://aave.com"))

        // Act
        val actual = row.toUM(onInfoClick = {})

        // Assert
        assertThat(actual.onValueClick).isNull()
        assertThat(actual.value).isEqualTo(stringReference("Aave"))
    }

    @Test
    fun `GIVEN row with text value WHEN toUM THEN value is not clickable`() {
        // Arrange
        val row = createRow(value = EarnValue.Text(stringReference("Low")))

        // Act
        val actual = row.toUM(onInfoClick = {}, onLinkClick = {})

        // Assert
        assertThat(actual.onValueClick).isNull()
    }

    @Test
    fun `GIVEN row with amount value WHEN toUM THEN the screen's amount text is the value`() {
        // Arrange
        val row = createRow(value = EarnValue.Amount(BigDecimal("1.482")))

        // Act
        val actual = row.toUM(onInfoClick = {}, amountText = { amount -> stringReference("ETH ${amount.toPlainString()}") })

        // Assert
        assertThat(actual.value).isEqualTo(stringReference("ETH 1.482"))
        assertThat(actual.onValueClick).isNull()
    }

    @Test
    fun `GIVEN row with amount value WHEN toUM without an amount text THEN the plain number is the value`() {
        // Arrange
        val row = createRow(value = EarnValue.Amount(BigDecimal("1.482")))

        // Act
        val actual = row.toUM(onInfoClick = {})

        // Assert
        assertThat(actual.value).isEqualTo(stringReference("1.482"))
    }

    @Test
    fun `GIVEN row with yearly fiat earnings WHEN toUM THEN the screen's earnings text is the value`() {
        // Arrange
        val row = createRow(value = EarnValue.YearlyFiatEarnings(BigDecimal("12.5")))

        // Act
        val actual = row.toUM(
            onInfoClick = {},
            amountText = { stringReference("amount") },
            yearlyFiatEarningsText = { amount -> stringReference("~${amount.toPlainString()} USD per year") },
        )

        // Assert
        assertThat(actual.value).isEqualTo(stringReference("~12.5 USD per year"))
        assertThat(actual.onValueClick).isNull()
    }

    @Test
    fun `GIVEN how it works with a post WHEN toUM and learn more clicked THEN callback receives the post`() {
        // Arrange
        val howItWorks = EarnHowItWorks(
            title = stringReference("How it works"),
            entries = listOf(createTextBlock(title = "Supply", description = "Your ETH goes to the protocol")),
            footnote = stringReference("Audited"),
            learnMore = TangemBlogUrlBuilder.Post.HowYieldModeWorks,
        )
        val clicked = mutableListOf<TangemBlogUrlBuilder.Post>()

        // Act
        val actual = howItWorks.toUM(onLearnMoreClick = { clicked.add(it) })
        actual.onLearnMoreClick?.invoke()

        // Assert
        val expected = EarnHowItWorksUM(
            title = stringReference("How it works"),
            steps = persistentListOf(
                EarnHowItWorksUM.Step(
                    title = stringReference("Supply"),
                    description = stringReference("Your ETH goes to the protocol"),
                ),
            ),
            footnote = stringReference("Audited"),
            onLearnMoreClick = actual.onLearnMoreClick,
        )
        assertThat(actual).isEqualTo(expected)
        assertThat(clicked).containsExactly(TangemBlogUrlBuilder.Post.HowYieldModeWorks)
    }

    @Test
    fun `GIVEN how it works without a post WHEN toUM THEN there is no learn more`() {
        // Arrange
        val howItWorks = EarnHowItWorks(title = stringReference("How it works"), entries = emptyList())

        // Act
        val actual = howItWorks.toUM(onLearnMoreClick = {})

        // Assert
        assertThat(actual.onLearnMoreClick).isNull()
    }

    @Test
    fun `GIVEN rows with text and link values WHEN toUM THEN the amount text is not asked`() {
        // Arrange
        val rows = listOf(
            createRow(value = EarnValue.Text(stringReference("Low"))),
            createRow(value = EarnValue.Link(text = stringReference("Aave"), url = "https://aave.com")),
        )
        val asked = mutableListOf<BigDecimal>()

        // Act
        rows.forEach { row ->
            row.toUM(onInfoClick = {}, onLinkClick = {}, amountText = { amount -> asked.add(amount).let { stringReference("") } })
        }

        // Assert
        assertThat(asked).isEmpty()
    }

    @Test
    fun `GIVEN text info WHEN toUM THEN the sheet has the same title and paragraph`() {
        // Arrange
        val info = EarnRowInfo.Text(title = stringReference("Withdrawals"), text = stringReference("Usually instant"))

        // Act
        val actual = info.toUM()

        // Assert
        val expected = EarnRowInfoUM.Text(
            title = stringReference("Withdrawals"),
            text = stringReference("Usually instant"),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN items info WHEN toUM THEN the sheet lists the items in order under the title`() {
        // Arrange
        val info = EarnRowInfo.Items(
            title = stringReference("Risk information"),
            items = listOf(
                createTextBlock(title = "Low risk", description = "Shorter withdrawals"),
                EarnTextBlock(
                    title = stringReference("High risk"),
                    description = stringReference("May use leverage"),
                    icon = TangemIconUM.Icon(Icons.ic_info_16),
                ),
            ),
        )

        // Act
        val actual = info.toUM()

        // Assert
        val expected = EarnRowInfoUM.Items(
            title = stringReference("Risk information"),
            items = persistentListOf(
                EarnRowInfoUM.Item(
                    title = stringReference("Low risk"),
                    description = stringReference("Shorter withdrawals"),
                ),
                EarnRowInfoUM.Item(
                    title = stringReference("High risk"),
                    description = stringReference("May use leverage"),
                ),
            ),
        )
        assertThat(actual).isEqualTo(expected)
    }

    private fun createRow(
        label: TextReference = stringReference("Label"),
        value: EarnValue = EarnValue.Text(stringReference("Value")),
        info: EarnRowInfo? = null,
    ) = EarnRow(label = label, value = value, info = info)

    private fun createInfo(title: String = "Title", text: String = "Description") = EarnRowInfo.Text(
        title = stringReference(title),
        text = stringReference(text),
    )

    private fun createTextBlock(title: String = "Title", description: String = "Description") = EarnTextBlock(
        title = stringReference(title),
        description = stringReference(description),
    )
}