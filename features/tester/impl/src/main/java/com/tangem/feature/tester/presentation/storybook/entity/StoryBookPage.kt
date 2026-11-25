package com.tangem.feature.tester.presentation.storybook.entity

import androidx.compose.runtime.Immutable
import androidx.compose.ui.state.ToggleableState
import com.tangem.core.ui.ds.badge.TangemBadgeColor
import com.tangem.core.ui.ds.field.search.TangemFieldShape
import com.tangem.core.ui.ds.message.TangemMessageEffect
import com.tangem.core.ui.ds.topbar.TangemTopBarType
import com.tangem.core.ui.ds2.actionmessage.TangemActionMessage
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonGroup
import com.tangem.core.ui.ds2.button.TangemButtonStack
import com.tangem.core.ui.ds2.draggable.TangemDraggable
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.filter.TangemFilterItem
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.ds2.loader.TangemLoaderSize
import com.tangem.core.ui.ds2.walleticon.TangemWalletIcon
import com.tangem.core.ui.ds2.pagination.TangemPagination
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.messagebubble.TangemMessageBubble
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.statusscreen.TangemStatusScreen
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItem
import com.tangem.core.ui.ds2.tokenicon.TangemTokenIcon
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.ds2.util.TangemPriceChange
import kotlinx.collections.immutable.ImmutableSet

internal sealed interface StoryBookPage

/**
 * Marker for pages that live inside the DS components sub-list.
 * The view model uses it to route back navigation to the DS list
 * instead of the root [StoryList].
 */
internal sealed interface DsStoryBookPage : StoryBookPage

internal data object StoryList : StoryBookPage

internal data object ButtonsStory : StoryBookPage

/** Story player showcase. Full-bleed: the player draws its own system bar insets. */
internal data object StoriesV2Story : StoryBookPage

internal data class TangemBadgeStory(
    val selectedColor: TangemBadgeColor,
    val onColorChange: (TangemBadgeColor) -> Unit,
) : StoryBookPage

internal data object OpportunitiesBGStory : StoryBookPage

internal data class TangemCheckboxStory(
    val isRoundedChecked: Boolean,
    val onRoundedCheckedChange: (Boolean) -> Unit,
    val isCircleChecked: Boolean,
    val onCircleCheckedChange: (Boolean) -> Unit,
) : StoryBookPage

internal data class TangemMessageStory(
    val selectedEffect: TangemMessageEffect,
    val onEffectChange: (TangemMessageEffect) -> Unit,
) : StoryBookPage

internal data class NorthernLightsStory(
    val variant: Variant,
    val onVariantChange: (Variant) -> Unit,
) : StoryBookPage {
    enum class Variant {
        Shader,
        Simple,
    }
}

internal data class TangemTokenRowStory(
    val isBalanceHidden: Boolean,
    val onBalanceHiddenToggle: () -> Unit,
) : StoryBookPage

internal data class TangemContextMenuStory(
    val isExpanded: Boolean,
    val onExpandedChange: (Boolean) -> Unit,
) : StoryBookPage

internal data class TangemHeaderRowStory(
    val isBalanceHidden: Boolean,
    val onBalanceHiddenToggle: () -> Unit,
) : StoryBookPage

internal data class TangemSearchFieldStory(
    val selectedShape: TangemFieldShape,
    val onShapeChange: (TangemFieldShape) -> Unit,
) : StoryBookPage

internal data class TypographyStory(
    val isFontScaleDefault: Boolean,
    val onFontScaleToggle: () -> Unit,
) : StoryBookPage

internal data class TangemTopBarStory(
    val selectedType: TangemTopBarType,
    val onTypeChange: (TangemTopBarType) -> Unit,
) : StoryBookPage

internal data class TangemTabStory(
    val checkedIndex: Int,
    val onCheckedIndexChange: (Int) -> Unit,
) : StoryBookPage

internal data object TangemPagerIndicatorStory : StoryBookPage

internal data object PlaceholderStory : StoryBookPage

internal data object ProgressIndicatorStory : StoryBookPage

internal data object DeviceIconStory : StoryBookPage

internal data object DsComponentsListStory : StoryBookPage

internal data class TangemScoreScaleStory(
    val selectedScore: Int?,
    val width: Width,
    val textScale: Float,
    val isEnabled: Boolean,
    val onScoreClick: (Int) -> Unit,
    val onWidthChange: (Width) -> Unit,
    val onTextScaleChange: (Float) -> Unit,
    val onEnabledToggle: () -> Unit,
) : DsStoryBookPage {

    enum class Width { Full, Phone, Narrow, Compact }
}

internal data class TangemLoaderStory(
    val selectedSize: TangemLoaderSize,
    val onSizeChange: (TangemLoaderSize) -> Unit,
) : DsStoryBookPage

internal data class TangemWalletIconStory(
    val type: Type,
    val size: TangemWalletIcon.Size,
    val cardsCount: Int,
    val isFallback: Boolean,
    val isColored: Boolean,
    val onTypeChange: (Type) -> Unit,
    val onSizeChange: (TangemWalletIcon.Size) -> Unit,
    val onCardsCountChange: (Int) -> Unit,
    val onFallbackToggle: () -> Unit,
    val onColoredToggle: () -> Unit,
) : DsStoryBookPage {

    enum class Type { Card, Ring, MobileWallet }
}

internal data class TangemPaginationStory(
    val background: TangemPagination.Background,
    val pageCount: Int,
    val onBackgroundChange: (TangemPagination.Background) -> Unit,
    val onPageCountChange: (Int) -> Unit,
) : DsStoryBookPage

internal data class TangemDraggableStory(
    val visualState: TangemDraggable.State,
    val onVisualStateChange: (TangemDraggable.State) -> Unit,
) : DsStoryBookPage

@Immutable
internal data class TangemShimmerStory(
    val textStyle: TextStyleOption,
    val textPosition: TextPositionOption,
    val radius: RadiusOption,
    val rectangleWidth: RectangleWidthOption,
    val rectangleHeight: RectangleHeightOption,
    val onTextStyleChange: (TextStyleOption) -> Unit,
    val onTextPositionChange: (TextPositionOption) -> Unit,
    val onRadiusChange: (RadiusOption) -> Unit,
    val onRectangleWidthChange: (RectangleWidthOption) -> Unit,
    val onRectangleHeightChange: (RectangleHeightOption) -> Unit,
) : DsStoryBookPage {

    /** Selectable typography preset for the `TangemShimmer` text variant. */
    enum class TextStyleOption {
        DISPLAY,
        HEADING_MEDIUM,
        HEADING_SMALL,
        BODY,
        SUBHEADING,
        CAPTION,
    }

    /** Horizontal position of the `TangemShimmer` text block within the parent width. */
    enum class TextPositionOption(val label: String) {
        START("Start"),
        CENTER("Center"),
        END("End"),
    }

    /** Selectable corner radius (matches `borderRadius` tokens). */
    enum class RadiusOption(val label: String) {
        R4("4dp"),
        R8("8dp"),
        R16("16dp"),
        R24("24dp"),
        R32("32dp"),
        FULL("full"),
    }

    enum class RectangleWidthOption(val label: String) {
        W80("80dp"),
        W160("160dp"),
        W240("240dp"),
        FILL("fill"),
    }

    enum class RectangleHeightOption(val label: String) {
        H16("16dp"),
        H24("24dp"),
        H40("40dp"),
        H64("64dp"),
    }
}

internal data class TangemButtonStory(
    val variant: TangemButton.Variant,
    val size: TangemButton.Size,
    val background: Background,
    val isLoading: Boolean,
    val hasLoadingText: Boolean,
    val isEnabled: Boolean,
    val isHoldToConfirm: Boolean,
    val hasIconStart: Boolean,
    val hasIconEnd: Boolean,
    val hasText: Boolean,
    val isBlurEnabled: Boolean,
    val textScale: Float,
    val onVariantChange: (TangemButton.Variant) -> Unit,
    val onSizeChange: (TangemButton.Size) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onLoadingToggle: () -> Unit,
    val onLoadingTextToggle: () -> Unit,
    val onEnabledToggle: () -> Unit,
    val onHoldToConfirmToggle: () -> Unit,
    val onHoldConfirm: () -> Unit,
    val onIconStartToggle: () -> Unit,
    val onIconEndToggle: () -> Unit,
    val onTextToggle: () -> Unit,
    val onBlurToggle: () -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage {

    /** Backdrop the button preview is rendered on top of. */
    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }
}

internal data class TangemFooterStory(
    val actions: Actions,
    val fadeVariant: TangemFade.Variant,
    val hasExtraTop: Boolean,
    val isFadeEnabled: Boolean,
    val isBlurEnabled: Boolean,
    val isInModal: Boolean,
    val onActionsChange: (Actions) -> Unit,
    val onFadeVariantChange: (TangemFade.Variant) -> Unit,
    val onExtraTopToggle: () -> Unit,
    val onFadeToggle: () -> Unit,
    val onBlurToggle: () -> Unit,
    val onInModalToggle: () -> Unit,
) : DsStoryBookPage {

    /** Which actions block the footer hosts — the configurations from the design. */
    enum class Actions(val label: String) {
        ButtonGroupVertical("2 buttons"),
        ButtonGroupHorizontal("2 in a row"),
        SingleButton("1 button"),
        StartEnd("start + end"),
        Search("search"),
    }
}

internal data class TangemButtonStackStory(
    val variant: TangemButtonStack.Variant,
    val entryCount: Int,
    val entryKind: EntryKind,
    val background: Background,
    val isBlurEnabled: Boolean,
    val onVariantChange: (TangemButtonStack.Variant) -> Unit,
    val onEntryCountChange: (Int) -> Unit,
    val onEntryKindChange: (EntryKind) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onBlurToggle: () -> Unit,
) : DsStoryBookPage {

    /** What each entry of the stack renders — the presets from the design. */
    enum class EntryKind(val label: String) {
        Icon("icon"),
        Label("label"),
        IconLabel("icon + label"),
    }

    /** Backdrop the stack is rendered on top of, to verify the material fill. */
    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }
}

internal data class TangemButtonGroupStory(
    val orientation: TangemButtonGroup.Orientation,
    val buttonCount: Int,
    val size: TangemButton.Size,
    val isFillWidth: Boolean,
    val isLongLabel: Boolean,
    val hasIcon: Boolean,
    val onOrientationChange: (TangemButtonGroup.Orientation) -> Unit,
    val onButtonCountChange: (Int) -> Unit,
    val onSizeChange: (TangemButton.Size) -> Unit,
    val onFillWidthToggle: () -> Unit,
    val onLongLabelToggle: () -> Unit,
    val onIconToggle: () -> Unit,
) : DsStoryBookPage

@Suppress("BooleanPropertyNaming")
internal data class TangemRowStory(
    val contentLead: TangemRowContentLead,
    val verticalAlignment: TangemRowVerticalAlignment,
    val background: Background,
    val divider: Boolean,
    val includeInnerPaddings: Boolean,
    val isClickable: Boolean,
    val hasStartSlot: Boolean,
    val hasEndSlot: Boolean,
    val hasSubtitle: Boolean,
    val hasValue: Boolean,
    val hasSubvalue: Boolean,
    val hasExtraBottom: Boolean,
    val longTitle: Boolean,
    val textScale: Float,
    val onContentLeadChange: (TangemRowContentLead) -> Unit,
    val onVerticalAlignmentChange: (TangemRowVerticalAlignment) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onDividerToggle: () -> Unit,
    val onInnerPaddingsToggle: () -> Unit,
    val onClickableToggle: () -> Unit,
    val onStartSlotToggle: () -> Unit,
    val onEndSlotToggle: () -> Unit,
    val onSubtitleToggle: () -> Unit,
    val onValueToggle: () -> Unit,
    val onSubvalueToggle: () -> Unit,
    val onExtraBottomToggle: () -> Unit,
    val onLongTitleToggle: () -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage {

    /** Backdrop the row preview is rendered on top of. */
    enum class Background(val label: String) {
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }
}
internal data class TangemFadeStory(
    val variant: TangemFade.Variant,
    val position: TangemFade.Position,
    val height: Height,
    val isBlur: Boolean,
    val onVariantChange: (TangemFade.Variant) -> Unit,
    val onPositionChange: (TangemFade.Position) -> Unit,
    val onHeightChange: (Height) -> Unit,
    val onBlurToggle: () -> Unit,
) : DsStoryBookPage {

    /** Fade height inside the preview box — the full backdrop or half of it, anchored to [position]. */
    enum class Height(val label: String) {
        MatchParent("match parent"),
        Half("1/2"),
    }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemTopNavigationStory(
    val contentAlign: TangemTopNavigation.ContentAlign,
    val background: Background,
    val contentMode: ContentMode,
    val hasBack: Boolean,
    val hasSubtitle: Boolean,
    val longTitle: Boolean,
    val endButton: EndButton,
    val endGroup: EndGroup,
    val useStatusBarInsets: Boolean,
    val isBlurEnabled: Boolean,
    val onContentAlignChange: (TangemTopNavigation.ContentAlign) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onContentModeChange: (ContentMode) -> Unit,
    val onBackToggle: () -> Unit,
    val onSubtitleToggle: () -> Unit,
    val onLongTitleToggle: () -> Unit,
    val onEndButtonChange: (EndButton) -> Unit,
    val onEndGroupChange: (EndGroup) -> Unit,
    val onStatusBarInsetsToggle: () -> Unit,
    val onBlurToggle: () -> Unit,
) : DsStoryBookPage {

    /**
     * What goes inside the center `contentColumn` slot.
     *
     * - [Plain] — basic Title / Subtitle text, drives the `hasSubtitle` + `longTitle` toggles.
     * - [Rich]  — `AnnotatedString` with multi-color spans, an inline swap emoji, and emoji-only
     *   second line. Demonstrates that the slot accepts arbitrary composables, not just plain text.
     */
    enum class ContentMode(val label: String) {
        Plain("plain"),
        Rich("rich"),
    }

    /** Backdrop the navigation preview sits on, to verify haze/blur behavior. */
    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }

    /** Trailing slot variant — None / Close / Loader / Custom pill ("How it works?"). */
    enum class EndButton(val label: String) {
        None("none"),
        Close("close"),
        Loader("loader"),
        HowItWorks("How it works?"),
    }

    /** Secondary-actions pill: 0..3 icon buttons. */
    enum class EndGroup(val label: String) {
        None("0"),
        One("1"),
        Two("2"),
        Three("3"),
    }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemSearchStory(
    val background: Background,
    val placeholder: Placeholder,
    val hasCloseButton: Boolean,
    val onBackgroundChange: (Background) -> Unit,
    val onPlaceholderChange: (Placeholder) -> Unit,
    val onCloseButtonToggle: () -> Unit,
) : DsStoryBookPage {

    /** Backdrop the search preview is rendered on top of. */
    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }

    /** Placeholder length variants — short typical label vs. long string to test layout. */
    enum class Placeholder(val label: String, val text: String) {
        Short("short", "Search"),
        Medium("medium", "Filter tokens"),
        Long("long", "Search by name, symbol or contract address"),
    }
}

internal data class TangemCheckboxV2Story(
    val state: ToggleableState,
    val isEnabled: Boolean,
    val onStateChange: (ToggleableState) -> Unit,
    val onEnabledToggle: () -> Unit,
) : DsStoryBookPage

internal data class TangemSwitchStory(
    val isChecked: Boolean,
    val isEnabled: Boolean,
    val onCheckedChange: (Boolean) -> Unit,
    val onEnabledToggle: () -> Unit,
) : DsStoryBookPage

internal data class TangemCheckmarkStory(
    val isChecked: Boolean,
    val isEnabled: Boolean,
    val onCheckedChange: (Boolean) -> Unit,
    val onEnabledToggle: () -> Unit,
) : DsStoryBookPage

internal data class TangemTokenIconStory(
    val uiState: UiStateVariant,
    val size: TangemTokenIcon.Size,
    val hasUrl: Boolean,
    val isGrayscale: Boolean,
    val hasIndicator: Boolean,
    val isIndicatorPurple: Boolean,
    val hasTopIcon: Boolean,
    val onUiStateChange: (UiStateVariant) -> Unit,
    val onSizeChange: (TangemTokenIcon.Size) -> Unit,
    val onUrlToggle: () -> Unit,
    val onGrayscaleToggle: () -> Unit,
    val onIndicatorToggle: () -> Unit,
    val onIndicatorPurpleToggle: () -> Unit,
    val onTopIconToggle: () -> Unit,
) : DsStoryBookPage {

    /** Selects which [TangemTokenIcon.UiState] the high-level overload is rendered with. */
    enum class UiStateVariant { Token, Shimmer, Error }
}

internal data class TangemGlowRingStory(
    val variant: TangemGlowRing.Variant,
    val quality: TangemGlowRing.Quality,
    val background: Background,
    val isAnimated: Boolean,
    val onVariantChange: (TangemGlowRing.Variant) -> Unit,
    val onQualityChange: (TangemGlowRing.Quality) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onAnimatedToggle: () -> Unit,
) : DsStoryBookPage {

    /** Backdrop the glow-ring preview is rendered on top of. */
    enum class Background(val label: String) {
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgInverse("bg.inverse"),
    }
}

internal data class TangemActionMessageStory(
    val variant: TangemActionMessage.Variant,
    val isLongText: Boolean,
    val onVariantChange: (TangemActionMessage.Variant) -> Unit,
    val onLongTextToggle: () -> Unit,
) : DsStoryBookPage

internal data class TangemToastStory(
    val appearance: TangemToast.Appearance,
    val duration: TangemToast.Duration,
    val isMultiLine: Boolean,
    val hasIcon: Boolean,
    val hasAction: Boolean,
    val isClosable: Boolean,
    val onAppearanceChange: (TangemToast.Appearance) -> Unit,
    val onDurationChange: (TangemToast.Duration) -> Unit,
    val onMultiLineToggle: () -> Unit,
    val onIconToggle: () -> Unit,
    val onActionToggle: () -> Unit,
    val onClosableToggle: () -> Unit,
) : DsStoryBookPage

@Suppress("BooleanPropertyNaming")
internal data class TangemMessageBannerStory(
    val variant: TangemMessageBanner.Variant,
    val contentAlign: TangemMessageBanner.ContentAlign,
    val hasGlowRing: Boolean,
    val hasDescription: Boolean,
    val hasSecondaryButton: Boolean,
    val hasPrimaryButton: Boolean,
    val hasCloseButton: Boolean,
    val hasSlotStart: Boolean,
    val hasSlotEnd: Boolean,
    val hasExtraContent: Boolean,
    val isClickable: Boolean,
    val background: Background,
    val onVariantChange: (TangemMessageBanner.Variant) -> Unit,
    val onContentAlignChange: (TangemMessageBanner.ContentAlign) -> Unit,
    val onGlowRingToggle: () -> Unit,
    val onDescriptionToggle: () -> Unit,
    val onSecondaryButtonToggle: () -> Unit,
    val onPrimaryButtonToggle: () -> Unit,
    val onCloseButtonToggle: () -> Unit,
    val onSlotStartToggle: () -> Unit,
    val onSlotEndToggle: () -> Unit,
    val onExtraContentToggle: () -> Unit,
    val onClickableToggle: () -> Unit,
    val onBackgroundChange: (Background) -> Unit,
) : DsStoryBookPage {

    /** Backdrop the banner preview is rendered on top of. */
    enum class Background(val label: String) {
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgInverse("bg.inverse"),
    }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemMessageBubbleStory(
    val variant: TangemMessageBubble.Variant,
    val message: Message,
    val trailingButton: TrailingButton,
    val background: Background,
    val showTip: Boolean,
    val hasIcon: Boolean,
    val isClickable: Boolean,
    val onVariantChange: (TangemMessageBubble.Variant) -> Unit,
    val onMessageChange: (Message) -> Unit,
    val onTrailingButtonChange: (TrailingButton) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onTipToggle: () -> Unit,
    val onIconToggle: () -> Unit,
    val onClickableToggle: () -> Unit,
) : DsStoryBookPage {

    enum class Message(val label: String) {
        Short("Short"),
        Long("Long"),
        OneLine("Long, 1 line"),
    }

    enum class TrailingButton(val label: String) {
        None("None"),
        Close("Close"),
        Chevron("Chevron"),
    }

    /** Backdrop the bubble preview is rendered on top of. */
    enum class Background(val label: String) {
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
    }
}

internal data class TextStyleStory(
    val style: Style,
    val textScale: Float,
    val onStyleChange: (Style) -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage {

    /** DS3 typography3 text styles available in the preview. Labels match the Figma naming. */
    enum class Style(val label: String) {
        Display("Display"),
        HeadM("Head.M"),
        HeadS("Head.S"),
        Body("Body"),
        SubH("Sub.H"),
        Caption("Caption"),
    }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemTokenRowV2Story(
    val variant: Variant,
    val direction: TangemPriceChange.Direction,
    val hasBadge: Boolean,
    val isBadgeActive: Boolean,
    val hasPending: Boolean,
    val hasQuote: Boolean,
    val hasPriceChange: Boolean,
    val hasCryptoBalance: Boolean,
    val hasContractWarning: Boolean,
    val hasUpdateWarning: Boolean,
    val hasMessageBubble: Boolean,
    val isBalanceHidden: Boolean,
    val isQuoteFlickering: Boolean,
    val isBalanceFlickering: Boolean,
    val onVariantChange: (Variant) -> Unit,
    val onDirectionChange: (TangemPriceChange.Direction) -> Unit,
    val onBadgeToggle: () -> Unit,
    val onBadgeActiveToggle: () -> Unit,
    val onPendingToggle: () -> Unit,
    val onQuoteToggle: () -> Unit,
    val onPriceChangeToggle: () -> Unit,
    val onCryptoBalanceToggle: () -> Unit,
    val onContractWarningToggle: () -> Unit,
    val onUpdateWarningToggle: () -> Unit,
    val onMessageBubbleToggle: () -> Unit,
    val onBalanceHiddenToggle: () -> Unit,
    val onQuoteFlickeringToggle: () -> Unit,
    val onBalanceFlickeringToggle: () -> Unit,
) : DsStoryBookPage {

    /** Which [com.tangem.core.ui.ds2.tokenrow.TangemTokenRow] variant/preset is rendered. */
    enum class Variant { Default, Network, Organize, Unreachable, NoAddress, Shimmer }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemTokenRowMarketStory(
    val direction: TangemPriceChange.Direction,
    val isShimmer: Boolean,
    val hasTicker: Boolean,
    val hasPosition: Boolean,
    val hasCapitalization: Boolean,
    val hasPrice: Boolean,
    val hasPriceChange: Boolean,
    val hasChart: Boolean,
    val longTitle: Boolean,
    val onDirectionChange: (TangemPriceChange.Direction) -> Unit,
    val onShimmerToggle: () -> Unit,
    val onTickerToggle: () -> Unit,
    val onPositionToggle: () -> Unit,
    val onCapitalizationToggle: () -> Unit,
    val onPriceToggle: () -> Unit,
    val onPriceChangeToggle: () -> Unit,
    val onChartToggle: () -> Unit,
    val onLongTitleToggle: () -> Unit,
) : DsStoryBookPage

@Suppress("BooleanPropertyNaming")
internal data class TangemTransactionRowStory(
    val variant: Variant,
    val status: TangemTransactionRow.Status,
    val subtitle: Subtitle,
    val hasDescription: Boolean,
    val hasAmount: Boolean,
    val hasCaption: Boolean,
    val hasBadge: Boolean,
    val hasStatusMessage: Boolean,
    val isBalanceHidden: Boolean,
    val onVariantChange: (Variant) -> Unit,
    val onStatusChange: (TangemTransactionRow.Status) -> Unit,
    val onSubtitleChange: (Subtitle) -> Unit,
    val onDescriptionToggle: () -> Unit,
    val onAmountToggle: () -> Unit,
    val onCaptionToggle: () -> Unit,
    val onBadgeToggle: () -> Unit,
    val onStatusMessageToggle: () -> Unit,
    val onBalanceHiddenToggle: () -> Unit,
) : DsStoryBookPage {

    /** Which [TangemTransactionRow] variant is rendered. */
    enum class Variant { Content, Shimmer }

    /** Which [TangemTransactionRow.Subtitle] variant is shown under the title. */
    enum class Subtitle { None, Entity, Address, Stack, Text }
}

internal data class TangemFilterGroupStory(
    val variant: TangemFilterItem.Variant,
    val background: Background,
    val activeFilterIds: ImmutableSet<String>,
    val hasCounter: Boolean,
    val isLoading: Boolean,
    val isBlurEnabled: Boolean,
    val textScale: Float,
    val onVariantChange: (TangemFilterItem.Variant) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onFilterClick: (String) -> Unit,
    val onFilterClear: (String) -> Unit,
    val onCounterToggle: () -> Unit,
    val onLoadingToggle: () -> Unit,
    val onBlurToggle: () -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage {

    /** Backdrop the filter group preview is rendered on top of. */
    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemModalStory(
    val isShown: Boolean,
    val isStackedShown: Boolean,
    val isContentScrollable: Boolean,
    val isTallContent: Boolean,
    val isInputVisible: Boolean,
    val presentation: TangemModal.Presentation,
    val chromePlacement: TangemModal.ChromePlacement,
    val onShownChange: (Boolean) -> Unit,
    val onStackedShownChange: (Boolean) -> Unit,
    val onContentScrollableToggle: () -> Unit,
    val onTallContentToggle: () -> Unit,
    val onInputToggle: () -> Unit,
    val onPresentationChange: (TangemModal.Presentation) -> Unit,
    val onChromePlacementChange: (TangemModal.ChromePlacement) -> Unit,
    val templates: TangemModalTemplatesState,
    val onTemplatesChange: (TangemModalTemplatesState) -> Unit,
) : DsStoryBookPage

/** Content-template section of [TangemModalStory]: the previewed template, its controls and the opened modals. */
@Suppress("BooleanPropertyNaming")
internal data class TangemModalTemplatesState(
    val template: TangemModalTemplate = TangemModalTemplate.Status,
    val statusVariant: TangemModalStatus.Variant = TangemModalStatus.Variant.Info,
    val statusTitleStyle: TangemModalStatus.TitleStyle = TangemModalStatus.TitleStyle.Status,
    val hasStatusDescription: Boolean = true,
    val hasStatusCustomAsset: Boolean = false,
    val hasStatusExtraBottom: Boolean = false,
    val hasStatusDetails: Boolean = false,
    val informerVariant: TangemModalInformerVariant = TangemModalInformerVariant.Plain,
    val hasInformerExtraBottom: Boolean = false,
    val hasMenuAvatars: Boolean = true,
    val hasMenuSubtitles: Boolean = true,
    val isTemplateMessageShown: Boolean = false,
    val openedExample: TangemModalStatusExample? = null,
    val openedMessage: MessageModalSample? = null,
)

/** Content templates of a `TangemModal`. */
internal enum class TangemModalTemplate { Status, Informer, Menu }

/** Figma variants of `TangemModalInformer`. */
internal enum class TangemModalInformerVariant { Plain, Rich }

@Suppress("BooleanPropertyNaming")
internal data class TangemShtorkaStory(
    val isMaterial: Boolean,
    val materialStyle: TangemSurface.MaterialStyle,
    val isBlurEnabled: Boolean,
    val showDragHandle: Boolean,
    val isContentScrollable: Boolean,
    val onMaterialToggle: () -> Unit,
    val onMaterialStyleChange: (TangemSurface.MaterialStyle) -> Unit,
    val onBlurToggle: () -> Unit,
    val onDragHandleToggle: () -> Unit,
    val onContentScrollableToggle: () -> Unit,
) : DsStoryBookPage

internal data class TangemBadgeV2Story(
    val variant: TangemBadge.Variant,
    val status: TangemBadge.Status,
    val size: TangemBadge.Size,
    val background: Background,
    val hasIconStart: Boolean,
    val hasIconEnd: Boolean,
    val textScale: Float,
    val onVariantChange: (TangemBadge.Variant) -> Unit,
    val onStatusChange: (TangemBadge.Status) -> Unit,
    val onSizeChange: (TangemBadge.Size) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onIconStartToggle: () -> Unit,
    val onIconEndToggle: () -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage {

    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("bg.primary"),
        BgSecondary("bg.secondary"),
        BgBrand("bg.brand"),
        BgInverse("bg.inverse"),
    }
}

internal data class TangemToggleBadgeStory(
    val isSelected: Boolean,
    val isEnabled: Boolean,
    val size: TangemBadge.Size,
    val hasIconStart: Boolean,
    val hasIconEnd: Boolean,
    val textScale: Float,
    val onSelectedChange: (Boolean) -> Unit,
    val onEnabledToggle: () -> Unit,
    val onSizeChange: (TangemBadge.Size) -> Unit,
    val onIconStartToggle: () -> Unit,
    val onIconEndToggle: () -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage

internal data class TangemSegmentedControlStory(
    val segmentCount: Int,
    val selectedId: String,
    val isLoading: Boolean,
    val isFillWidth: Boolean,
    val onSegmentCountChange: (Int) -> Unit,
    val onSegmentClick: (String) -> Unit,
    val onLoadingToggle: () -> Unit,
    val onFillWidthToggle: () -> Unit,
) : DsStoryBookPage

internal data class TangemTabNavigationStory(
    val variant: TangemTabItem.Variant,
    val background: Background,
    val theme: Theme,
    val selectedTabId: String,
    val hasCounter: Boolean,
    val hasIcon: Boolean,
    val isLoading: Boolean,
    val isBlurEnabled: Boolean,
    val textScale: Float,
    val onVariantChange: (TangemTabItem.Variant) -> Unit,
    val onBackgroundChange: (Background) -> Unit,
    val onThemeChange: (Theme) -> Unit,
    val onTabClick: (String) -> Unit,
    val onCounterToggle: () -> Unit,
    val onIconToggle: () -> Unit,
    val onLoadingToggle: () -> Unit,
    val onBlurToggle: () -> Unit,
    val onTextScaleChange: (Float) -> Unit,
) : DsStoryBookPage {

    enum class Background(val label: String) {
        Rainbow("rainbow"),
        BgPrimary("primary"),
        BgSecondary("secondary"),
        BgBrand("brand"),
        BgInverse("inverse"),
    }

    enum class Theme(val label: String) {
        System("system"),
        Light("light"),
        Dark("dark"),
    }
}

/** The modal status screens from the DS Figma examples, each recreated in a real modal. */
internal enum class TangemModalStatusExample(val label: String) {
    KycInProgress(label = "KYC in progress"),
    ErrorWithTwoActions(label = "An error occured"),
    NotAvailable(label = "Virtual account not available"),
    PredictionAmount(label = "Prediction amount + rows"),
    PaymentCompleted(label = "Payment completed"),
    PredictionLoss(label = "Prediction loss + recipient"),
}

/** `MessageModal`s built with the `messageModalUM` DSL, one per content template plus the legacy grammar. */
internal enum class MessageModalSample(val label: String) {
    Status(label = "MessageModal: status"),
    Informer(label = "MessageModal: informer"),
    Menu(label = "MessageModal: menu"),
    Legacy(label = "MessageModal: legacy infoBlock grammar"),
}

internal data class TangemStatusScreenStory(
    val variant: TangemStatusScreen.Variant,
    val hasDescription: Boolean,
    val hasAsset: Boolean,
    val hasExtraBottom: Boolean,
    val hasDetails: Boolean,
    val hasFooter: Boolean,
    val isFullscreen: Boolean,
    val replayKey: Int,
    val onVariantChange: (TangemStatusScreen.Variant) -> Unit,
    val onDescriptionToggle: () -> Unit,
    val onAssetToggle: () -> Unit,
    val onExtraBottomToggle: () -> Unit,
    val onDetailsToggle: () -> Unit,
    val onFooterToggle: () -> Unit,
    val onFullscreenToggle: () -> Unit,
    val onReplayClick: () -> Unit,
) : DsStoryBookPage

@Suppress("BooleanPropertyNaming")
internal data class TangemAccountRowStory(
    val variant: Variant,
    val tokenCount: Int,
    val isExpanded: Boolean,
    val hasDescription: Boolean,
    val hasActionMessage: Boolean,
    val hasUpdateWarning: Boolean,
    val hasSection: Boolean,
    val hasTitleIcon: Boolean,
    val longTitle: Boolean,
    val isBalanceHidden: Boolean,
    val isBalanceFlickering: Boolean,
    val onVariantChange: (Variant) -> Unit,
    val onTokenCountChange: (Int) -> Unit,
    val onExpandedToggle: () -> Unit,
    val onDescriptionToggle: () -> Unit,
    val onActionMessageToggle: () -> Unit,
    val onUpdateWarningToggle: () -> Unit,
    val onSectionToggle: () -> Unit,
    val onTitleIconToggle: () -> Unit,
    val onLongTitleToggle: () -> Unit,
    val onBalanceHiddenToggle: () -> Unit,
    val onBalanceFlickeringToggle: () -> Unit,
) : DsStoryBookPage {

    /** Which [com.tangem.core.ui.ds2.accountrow.TangemAccountRow] variant is rendered. */
    enum class Variant { Default, Unreachable, BalanceError, NotActive, Empty, Shimmer }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemExpandableRowStory(
    val variant: Variant,
    val tokenCount: Int,
    val isExpanded: Boolean,
    val hasBadge: Boolean,
    val hasSubtitle: Boolean,
    val hasValue: Boolean,
    val hasCaption: Boolean,
    val longTitle: Boolean,
    val onVariantChange: (Variant) -> Unit,
    val onTokenCountChange: (Int) -> Unit,
    val onExpandedToggle: () -> Unit,
    val onBadgeToggle: () -> Unit,
    val onSubtitleToggle: () -> Unit,
    val onValueToggle: () -> Unit,
    val onCaptionToggle: () -> Unit,
    val onLongTitleToggle: () -> Unit,
) : DsStoryBookPage {

    /** Which [com.tangem.core.ui.ds2.expandablerow.TangemExpandableRow] variant is rendered. */
    enum class Variant { Default, Slot, Empty, Shimmer }
}

@Suppress("BooleanPropertyNaming")
internal data class TangemAvatarStory(
    val variant: Variant,
    val accountVariant: AccountVariant,
    val fillColor: TangemAvatar.FillColor,
    val appearance: TangemAvatar.Appearance,
    val status: TangemAvatar.Status,
    val transactionType: TransactionType,
    val address: AddressSample,
    val hasAccountIndicator: Boolean,
    val hasLetter: Boolean,
    val isRemoteAsset: Boolean,
    val isIllustration: Boolean,
    val isRoundedSquare: Boolean,
    val onVariantChange: (Variant) -> Unit,
    val onAccountVariantChange: (AccountVariant) -> Unit,
    val onFillColorChange: (TangemAvatar.FillColor) -> Unit,
    val onAppearanceChange: (TangemAvatar.Appearance) -> Unit,
    val onStatusChange: (TangemAvatar.Status) -> Unit,
    val onTransactionTypeChange: (TransactionType) -> Unit,
    val onAddressChange: (AddressSample) -> Unit,
    val onAccountIndicatorToggle: () -> Unit,
    val onLetterToggle: () -> Unit,
    val onRemoteAssetToggle: () -> Unit,
    val onIllustrationToggle: () -> Unit,
    val onRoundedSquareToggle: () -> Unit,
) : DsStoryBookPage {

    /** Which [com.tangem.core.ui.ds2.avatar.TangemAvatar.UiState] subtype is rendered. */
    enum class Variant { Account, User, Address, Icon, Transaction, Asset, Shimmer }

    /** Figma `Avatar Module [Account]` variants. */
    enum class AccountVariant { Crypto, Letter, Prediction, Gacha, Visa, Money }

    /** Figma `Avatar Module [Transaction]` variants. */
    enum class TransactionType { Send, Receive, Swap, TopUp, Staking, Delivery, Pack, Fee }

    /** Seeds for the Address identicon. */
    enum class AddressSample { First, Second, Third }
}

internal data class TangemMenuStory(
    val variant: TangemMenu.Variant,
    val isExpanded: Boolean,
    val isSelectable: Boolean,
    val selectedIndex: Int,
    val hasIconStart: Boolean,
    val hasIconEnd: Boolean,
    val hasDescription: Boolean,
    val hasDivider: Boolean,
    val hasDividerTitle: Boolean,
    val lastItemVariant: TangemMenu.ItemVariant,
    val isLastItemEnabled: Boolean,
    val onVariantChange: (TangemMenu.Variant) -> Unit,
    val onExpandedChange: (Boolean) -> Unit,
    val onItemSelect: (Int) -> Unit,
    val onSelectableToggle: () -> Unit,
    val onIconStartToggle: () -> Unit,
    val onIconEndToggle: () -> Unit,
    val onDescriptionToggle: () -> Unit,
    val onDividerToggle: () -> Unit,
    val onDividerTitleToggle: () -> Unit,
    val onLastItemVariantChange: (TangemMenu.ItemVariant) -> Unit,
    val onLastItemEnabledToggle: () -> Unit,
) : DsStoryBookPage