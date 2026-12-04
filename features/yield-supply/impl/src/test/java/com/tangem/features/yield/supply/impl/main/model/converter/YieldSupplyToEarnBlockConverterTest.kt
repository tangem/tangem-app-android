package com.tangem.features.yield.supply.impl.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.earn.EarnBlockUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.yield.supply.impl.main.entity.YieldSupplyUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.util.Locale
import com.tangem.core.res.R as CoreResR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyToEarnBlockConverterTest {

    private val buttonText: TextReference = stringReference("Enable")
    private val converter = YieldSupplyToEarnBlockConverter(availableButtonText = { buttonText })
    private var originalLocale: Locale = Locale.getDefault()

    @BeforeEach
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `GIVEN Available with a long backend apy scale WHEN convert THEN title shows two decimals`() {
        // Arrange
        val available = YieldSupplyUM.Available(
            apy = "5.851295672613467",
            apyText = stringReference(""),
            title = stringReference("Yield Mode"),
            onClick = {},
            onLearnMoreClick = {},
        )

        // Act
        val result = converter.convert(available) as EarnBlockUM.Content

        // Assert
        assertThat(result.titleUM.text).isEqualTo(
            resourceReference(
                id = CoreResR.string.yield_module_token_details_earn_notification_subtitle,
                formatArgs = wrappedList(stringReference("5.85")),
            ),
        )
    }

    @Test
    fun `GIVEN Content with a long backend apy scale WHEN convert THEN subtitle shows two decimals`() {
        // Arrange
        val content = YieldSupplyUM.Content(
            apy = "5.851295672613467",
            title = stringReference("Yield Mode"),
            subtitle = stringReference(""),
            rewardsApy = stringReference(""),
            onClick = {},
            shouldShowWarningIcon = false,
            shouldShowInfoIcon = false,
        )

        // Act
        val result = converter.convert(content) as EarnBlockUM.Content

        // Assert
        assertThat((result.subtitleUM as EarnBlockUM.SubtitleUM.Text).text).isEqualTo(
            combinedReference(
                resourceReference(CoreResR.string.yield_module_earn_sheet_current_apy_title),
                stringReference(StringsSigns.WHITE_SPACE),
                stringReference("5.85%"),
            ),
        )
    }

    @Test
    fun `GIVEN Initial WHEN convert THEN null`() {
        val result = converter.convert(YieldSupplyUM.Initial)

        assertThat(result).isNull()
    }

    @Test
    fun `GIVEN Unavailable WHEN convert THEN null`() {
        val result = converter.convert(YieldSupplyUM.Unavailable)

        assertThat(result).isNull()
    }

    @Test
    fun `GIVEN Loading WHEN convert THEN EarnBlockUM Loading`() {
        val result = converter.convert(YieldSupplyUM.Loading)

        assertThat(result).isEqualTo(EarnBlockUM.Loading)
    }

    @Test
    fun `GIVEN Content WHEN convert THEN Content`() {
        var clicked = false
        val content = YieldSupplyUM.Content(
            apy = "5.1",
            title = stringReference("Yield Mode"),
            subtitle = stringReference("Interest accrues automatically"),
            rewardsApy = stringReference("APY 5.1%"),
            onClick = { clicked = true },
            shouldShowWarningIcon = false,
            shouldShowInfoIcon = false,
        )

        val result = converter.convert(content)

        assertThat(result).isInstanceOf(EarnBlockUM.Content::class.java)
        val earnBlock = result as EarnBlockUM.Content
        assertThat(earnBlock.type).isEqualTo(EarnBlockUM.Type.YieldSupply)
        assertThat(earnBlock.backgroundUM).isEqualTo(EarnBlockUM.BackgroundUM.Surface)
        assertThat(earnBlock.iconUM).isInstanceOf(EarnBlockUM.IconUM.Glowing::class.java)
        assertThat(earnBlock.titleUM.tone).isEqualTo(EarnBlockUM.TitleUM.Tone.Primary)
        assertThat((earnBlock.subtitleUM as EarnBlockUM.SubtitleUM.Text).tone)
            .isEqualTo(EarnBlockUM.SubtitleUM.Tone.Accent)
        assertThat(earnBlock.trailingUM).isEqualTo(EarnBlockUM.TrailingUM.Chevron)
        assertThat(earnBlock.onClick).isNotNull()
        earnBlock.onClick?.invoke()
        assertThat(clicked).isTrue()
    }

    @Test
    fun `GIVEN Processing Enter WHEN convert THEN Surface Content`() {
        val result = converter.convert(YieldSupplyUM.Processing.Enter)

        assertThat(result).isInstanceOf(EarnBlockUM.Content::class.java)
        val earnBlock = result as EarnBlockUM.Content
        assertThat(earnBlock.type).isEqualTo(EarnBlockUM.Type.YieldSupply)
        assertThat(earnBlock.backgroundUM).isEqualTo(EarnBlockUM.BackgroundUM.Surface)
        assertThat(earnBlock.iconUM).isInstanceOf(EarnBlockUM.IconUM.Glowing::class.java)
        assertThat(earnBlock.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.Loader(tone = EarnBlockUM.TrailingUM.Loader.LoaderTone.Positive),
        )
    }

    @Test
    fun `GIVEN Processing Exit WHEN convert THEN Surface Content`() {
        val result = converter.convert(YieldSupplyUM.Processing.Exit)

        assertThat(result).isInstanceOf(EarnBlockUM.Content::class.java)
        val earnBlock = result as EarnBlockUM.Content
        assertThat(earnBlock.type).isEqualTo(EarnBlockUM.Type.YieldSupply)
        assertThat(earnBlock.backgroundUM).isEqualTo(EarnBlockUM.BackgroundUM.Surface)
        assertThat(earnBlock.iconUM).isEqualTo(
            EarnBlockUM.IconUM.Glowing(
                iconRes = com.tangem.core.ui.R.drawable.ic_yield_40,
                tone = EarnBlockUM.IconUM.Tone.Warning,
            ),
        )
        assertThat(earnBlock.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.Loader(tone = EarnBlockUM.TrailingUM.Loader.LoaderTone.Muted),
        )
    }

    @Test
    fun `GIVEN Content with showWarningIcon WHEN convert THEN trailing Warning StatusIcon`() {
        val content = YieldSupplyUM.Content(
            apy = "5.1",
            title = stringReference("Yield Mode"),
            subtitle = stringReference("Interest accrues automatically"),
            rewardsApy = stringReference("APY 5.1%"),
            onClick = {},
            shouldShowWarningIcon = true,
            shouldShowInfoIcon = false,
        )

        val result = converter.convert(content)

        assertThat(result).isInstanceOf(EarnBlockUM.Content::class.java)
        val earnBlock = result as EarnBlockUM.Content
        assertThat(earnBlock.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.StatusIcon(tone = EarnBlockUM.TrailingUM.StatusIcon.Tone.Warning),
        )
    }

    @Test
    fun `GIVEN Content with showInfoIcon WHEN convert THEN trailing Info StatusIcon`() {
        val content = YieldSupplyUM.Content(
            apy = "5.1",
            title = stringReference("Yield Mode"),
            subtitle = stringReference("Interest accrues automatically"),
            rewardsApy = stringReference("APY 5.1%"),
            onClick = {},
            shouldShowWarningIcon = false,
            shouldShowInfoIcon = true,
        )

        val result = converter.convert(content)

        assertThat(result).isInstanceOf(EarnBlockUM.Content::class.java)
        val earnBlock = result as EarnBlockUM.Content
        assertThat(earnBlock.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.StatusIcon(tone = EarnBlockUM.TrailingUM.StatusIcon.Tone.Info),
        )
    }

    @Test
    fun `GIVEN Content with both icons WHEN convert THEN Warning takes precedence`() {
        val content = YieldSupplyUM.Content(
            apy = "5.1",
            title = stringReference("Yield Mode"),
            subtitle = stringReference("Interest accrues automatically"),
            rewardsApy = stringReference("APY 5.1%"),
            onClick = {},
            shouldShowWarningIcon = true,
            shouldShowInfoIcon = true,
        )

        val result = converter.convert(content)

        val earnBlock = result as EarnBlockUM.Content
        assertThat(earnBlock.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.StatusIcon(tone = EarnBlockUM.TrailingUM.StatusIcon.Tone.Warning),
        )
    }

    @Test
    fun `GIVEN Available WHEN convert THEN Content with expected structure`() {
        var clicked = false
        val available = YieldSupplyUM.Available(
            apy = "5.1",
            apyText = stringReference("5.1 % APY"),
            title = stringReference("Yield Mode"),
            onClick = { clicked = true },
            onLearnMoreClick = {},
        )

        val result = converter.convert(available)

        assertThat(result).isInstanceOf(EarnBlockUM.Content::class.java)
        val content = result as EarnBlockUM.Content

        assertThat(content.type).isEqualTo(EarnBlockUM.Type.YieldSupply)
        assertThat(content.backgroundUM).isEqualTo(EarnBlockUM.BackgroundUM.AccentSoft)
        assertThat(content.iconUM).isInstanceOf(EarnBlockUM.IconUM.Glowing::class.java)

        assertThat(content.titleUM.style).isEqualTo(EarnBlockUM.TitleUM.Style.Large)
        assertThat(content.titleUM.tone).isEqualTo(EarnBlockUM.TitleUM.Tone.Primary)

        assertThat(content.subtitleUM).isInstanceOf(EarnBlockUM.SubtitleUM.Text::class.java)
        val subtitle = content.subtitleUM as EarnBlockUM.SubtitleUM.Text
        assertThat(subtitle.style).isEqualTo(EarnBlockUM.SubtitleUM.Style.Small)
        assertThat(subtitle.tone).isEqualTo(EarnBlockUM.SubtitleUM.Tone.Accent)

        assertThat(content.trailingUM).isInstanceOf(EarnBlockUM.TrailingUM.Button::class.java)
        val button = content.trailingUM as EarnBlockUM.TrailingUM.Button
        assertThat(button.isEnabled).isTrue()

        assertThat(content.onClick).isNotNull()
        content.onClick?.invoke()
        assertThat(clicked).isTrue()
    }

    @Test
    fun `GIVEN Available isBoostAvailable WHEN convert THEN Promo with both button callbacks`() {
        var activateClicked = false
        var learnMoreClicked = false
        val available = YieldSupplyUM.Available(
            apy = "5.1",
            apyText = stringReference("APY 5.1% x3 → 15.3%"),
            title = stringReference("Special offer for Yield mode"),
            onClick = { activateClicked = true },
            onLearnMoreClick = { learnMoreClicked = true },
            isBoostAvailable = true,
        )

        val result = converter.convert(available)

        assertThat(result).isInstanceOf(EarnBlockUM.Promo::class.java)
        val promo = result as EarnBlockUM.Promo
        assertThat(promo.type).isEqualTo(EarnBlockUM.Type.YieldSupply)
        assertThat(promo.backgroundUM).isEqualTo(EarnBlockUM.BackgroundUM.AccentSoft)
        assertThat(promo.iconUM).isInstanceOf(EarnBlockUM.IconUM.Glowing::class.java)

        promo.onSecondaryClick()
        assertThat(learnMoreClicked).isTrue()

        promo.onPrimaryClick()
        assertThat(activateClicked).isTrue()
    }

    @Test
    fun `GIVEN Available without boost WHEN convert THEN button shows the provided text`() {
        // Arrange
        val available = available(isBoostAvailable = false)

        // Act
        val result = converter.convert(available) as EarnBlockUM.Content

        // Assert
        val button = result.trailingUM as EarnBlockUM.TrailingUM.Button
        assertThat(button.text).isEqualTo(buttonText)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a state without the Yield Mode button WHEN convert THEN button text is not requested`(
        model: NoButtonModel,
    ) {
        // Arrange
        var requests = 0
        val converter = YieldSupplyToEarnBlockConverter(
            availableButtonText = {
                requests++
                buttonText
            },
        )

        // Act
        converter.convert(model.state)

        // Assert
        assertThat(requests).isEqualTo(0)
    }

    private fun provideTestModels() = listOf(
        NoButtonModel(name = "Initial", state = YieldSupplyUM.Initial),
        NoButtonModel(name = "Unavailable", state = YieldSupplyUM.Unavailable),
        NoButtonModel(name = "Loading", state = YieldSupplyUM.Loading),
        NoButtonModel(name = "Processing Enter", state = YieldSupplyUM.Processing.Enter),
        NoButtonModel(name = "Processing Exit", state = YieldSupplyUM.Processing.Exit),
        NoButtonModel(
            name = "Content",
            state = YieldSupplyUM.Content(
                apy = "5.1",
                title = stringReference("Yield Mode"),
                subtitle = stringReference("Interest accrues automatically"),
                rewardsApy = stringReference("APY 5.1%"),
                onClick = {},
                shouldShowWarningIcon = false,
                shouldShowInfoIcon = false,
            ),
        ),
        NoButtonModel(name = "Available with boost", state = available(isBoostAvailable = true)),
    )

    private fun available(isBoostAvailable: Boolean) = YieldSupplyUM.Available(
        apy = "5.1",
        apyText = stringReference("5.1 % APY"),
        title = stringReference("Yield Mode"),
        onClick = {},
        onLearnMoreClick = {},
        isBoostAvailable = isBoostAvailable,
    )

    data class NoButtonModel(val name: String, val state: YieldSupplyUM) {
        override fun toString(): String = name
    }
}