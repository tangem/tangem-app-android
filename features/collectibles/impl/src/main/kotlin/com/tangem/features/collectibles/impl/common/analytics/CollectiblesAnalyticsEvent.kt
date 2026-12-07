package com.tangem.features.collectibles.impl.common.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AnalyticsParam.Key.CATEGORY
import com.tangem.core.analytics.models.AnalyticsParam.Key.SOURCE
import com.tangem.core.analytics.models.AnalyticsParam.Key.TYPE
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import java.math.BigDecimal

internal sealed class CollectiblesAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = category, event = event, params = params) {

    class OnboardingScreenOpened(source: CollectiblesEntrySource) : CollectiblesAnalyticsEvent(
        category = ONBOARDING_CATEGORY,
        event = "Screen Opened - Onboarding",
        params = mapOf(SOURCE to source.analyticsValue),
    )

    /** The onboarding opened before a wallet is chosen, from an entry that asks for the wallet there. */
    class PacksOnboardingScreenOpened(source: CollectiblesEntrySource) : CollectiblesAnalyticsEvent(
        category = PACKS_CATEGORY,
        event = "Onboarding Screen Opened",
        params = mapOf(SOURCE to source.analyticsValue),
    )

    class CreatePacksAccountClicked : CollectiblesAnalyticsEvent(
        category = ONBOARDING_CATEGORY,
        event = "Button - Create Packs Account",
    )

    class OnboardingPassed : CollectiblesAnalyticsEvent(
        category = ONBOARDING_CATEGORY,
        event = "Onboarding Passed",
    )

    class RegionRestrictionsShown(countryCode: String?, source: RegionRestrictionSource) : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Region Restrictions",
        params = buildMap {
            countryCode?.let { put(COUNTRY, it) }
            put(SOURCE, source.value)
        },
    )

    class AccountScreenOpened(source: CollectiblesEntrySource) : CollectiblesAnalyticsEvent(
        category = ACCOUNT_CATEGORY,
        event = "Screen Opened - Gacha Account",
        params = mapOf(SOURCE to source.analyticsValue),
    )

    class RelinkAccountClicked : CollectiblesAnalyticsEvent(
        category = ACCOUNT_CATEGORY,
        event = "Button - Relink Account",
    )

    /** @param categoryId `null` for all packs */
    class PacksCategoryChosen(categoryId: String?) : CollectiblesAnalyticsEvent(
        category = ACCOUNT_CATEGORY,
        event = "Choose Packs Category",
        params = mapOf(CATEGORY to (categoryId ?: ALL_PACKS)),
    )

    class AddFundsClicked(receiveMethod: ReceiveMethod) : CollectiblesAnalyticsEvent(
        category = ACCOUNT_CATEGORY,
        event = "Button - Add Funds",
        params = mapOf(RECEIVE_METHOD to receiveMethod.value),
    )

    class WithdrawalClicked : CollectiblesAnalyticsEvent(
        category = ACCOUNT_CATEGORY,
        event = "Button - Withdrawal",
    )

    class MachineScreenOpened(machine: CollectibleGachaMachine) : CollectiblesAnalyticsEvent(
        category = MACHINE_CATEGORY,
        event = "Gacha Machine Screen Opened",
        params = machine.toParams() + mapOf(
            PRICE to machine.price.toAnalyticsValue(),
            BUYBACK_PERCENT to machine.instantBuybackPercent.toString(),
        ),
    )

    class OpenForClicked(machine: CollectibleGachaMachine) : CollectiblesAnalyticsEvent(
        category = MACHINE_CATEGORY,
        event = "Button - Open For",
        params = machine.toParams() + mapOf(AMOUNT to machine.price.toAnalyticsValue()),
    )

    class ApproveClicked(machine: CollectibleGachaMachine, isTurboEnabled: Boolean) : CollectiblesAnalyticsEvent(
        category = MACHINE_CATEGORY,
        event = "Button - Approve",
        params = machine.toParams() + mapOf(
            TOTAL_AMOUNT to machine.total.toAnalyticsValue(),
            TURBO_MODE to isTurboEnabled.toTurboModeValue(),
        ),
    )

    class TurboModeToggled(machine: CollectibleGachaMachine, isEnabled: Boolean) : CollectiblesAnalyticsEvent(
        category = MACHINE_CATEGORY,
        event = "Toggle - Turbo Mode",
        params = machine.toParams() + mapOf(TURBO_MODE to isEnabled.toTurboModeValue()),
    )

    class TurboModeInfoOpened : CollectiblesAnalyticsEvent(
        category = MACHINE_CATEGORY,
        event = "Info - Turbo Mode",
    )

    /** @param categoryId the machine's category, known only right after the purchase */
    class BuybackClicked(
        card: CollectiblesCardAnalyticsParams,
        source: CardSource,
        categoryId: String?,
    ) : CollectiblesAnalyticsEvent(
        category = CARD_CATEGORY,
        event = "Button - Buyback",
        params = mapOf(SOURCE to source.value) + card.toParams() + categoryId?.let { mapOf(CATEGORY to it) }.orEmpty(),
    )

    /** Unlike the inventory's card events, carries the category: the card was won from a known machine. */
    class KeepCardClicked(card: CollectiblesCardAnalyticsParams, categoryId: String) : CollectiblesAnalyticsEvent(
        category = CARD_CATEGORY,
        event = "Button - Keep Card",
        params = card.toParams() + mapOf(CATEGORY to categoryId),
    )

    class CardTapped(card: CollectiblesCardAnalyticsParams) : CollectiblesAnalyticsEvent(
        category = CARD_CATEGORY,
        event = "Tap - Card",
        params = card.toParams(),
    )

    class InventoryScreenOpened : CollectiblesAnalyticsEvent(
        category = INVENTORY_CATEGORY,
        event = "Screen Opened - Inventory",
    )

    class InventoryTabChosen(tab: InventoryTab) : CollectiblesAnalyticsEvent(
        category = INVENTORY_CATEGORY,
        event = "Inventory Tab",
        params = mapOf(INVENTORY_TAB to tab.value),
    )

    class GetPhysicalDeliveryClicked(card: CollectiblesCardAnalyticsParams) : CollectiblesAnalyticsEvent(
        category = INVENTORY_CATEGORY,
        event = "Button - Get Physical Delivery",
        params = card.toParams(),
    )

    class ActivityLogScreenOpened : CollectiblesAnalyticsEvent(
        category = ACTIVITY_LOG_CATEGORY,
        event = "Screen Opened - Activity Log",
    )

    class ActivityLogItemOpened(type: ActivityType) : CollectiblesAnalyticsEvent(
        category = ACTIVITY_LOG_CATEGORY,
        event = "Activity Log Item Opened",
        params = mapOf(TYPE to type.value),
    )

    class GetAssistanceScreenOpened(source: SupportSource, type: ActivityType) : CollectiblesAnalyticsEvent(
        category = GET_ASSISTANCE_CATEGORY,
        event = "Screen Opened - Get Assistance",
        params = mapOf(SOURCE to source.value, TYPE to type.value),
    )

    class SomethingWentWrong(source: ErrorSource) : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Something Went Wrong",
        params = mapOf(SOURCE to source.value),
    )

    class BlockaidIssue(type: BlockaidResultType, classification: String?) : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Blockaid Issue",
        params = buildMap {
            put(TYPE, type.value)
            classification?.let { put(CLASSIFICATION, it) }
        },
    )

    class LowInventory(machine: CollectibleGachaMachine, isTurboEnabled: Boolean) : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Low Inventory",
        params = machine.toParams() + mapOf(TURBO_MODE to isTurboEnabled.toTurboModeValue()),
    )

    class PaymentInProgressShown : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Payment In Progress",
    )

    class PackUnopenedShown(source: PackUnopenedSource) : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Pack Unopened",
        params = mapOf(SOURCE to source.value),
    )

    class FailedToOpenPack : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Failed To Open Pack",
    )

    class RefundOnTheWayShown : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Refund On The Way",
    )

    enum class BlockaidResultType(val value: String) {
        Warning("Warning"),
        Malicious("Malicious"),
    }

    enum class RegionRestrictionSource(val value: String) {
        Onboarding("Onboarding"),
        Funding("Funding"),
        OpenPack("Open Pack"),
        Buyback("Buyback"),
        Main("Main"),
    }

    enum class ReceiveMethod(val value: String) {
        Wallet("Wallet"),
        ExternalWallet("External Wallet"),
    }

    enum class CardSource(val value: String) {
        AfterPurchase("After Purchase"),
        Inventory("Inventory"),
    }

    enum class InventoryTab(val value: String) {
        Buyback("Buyback"),
        Collection("Collection"),
    }

    enum class ActivityType(val value: String) {
        AddFunds("Add Funds"),
        Withdrawal("Withdrawal"),
        PurchasePack("Purchase Pack"),
        PackRefund("Pack Refund"),
        InstantBuyback("Instant Buyback"),
        ManualBuyback("Manual Buyback"),
        NftReceived("NFT Received"),
    }

    enum class SupportSource(val value: String) {
        ActivityLog("Activity Log"),
        FailedOpenPack("Failed Open Pack"),
    }

    enum class ErrorSource(val value: String) {
        Onboarding("Onboarding"),
        Relink("Relink"),
        PurchasePack("Purchase Pack"),
        OpenPack("Open Pack"),
        Buyback("Buyback"),
    }

    enum class PackUnopenedSource(val value: String) {
        AccountScreen("Account Screen"),
        Spin("Spin"),
    }

    private companion object {
        const val PACKS_CATEGORY = "Packs"
        const val ONBOARDING_CATEGORY = "Collectibles Onboarding"
        const val ACCOUNT_CATEGORY = "Collectibles Account Main Screen"
        const val MACHINE_CATEGORY = "Collectibles Machine"
        const val CARD_CATEGORY = "Collectibles Card"
        const val INVENTORY_CATEGORY = "Collectibles Inventory"
        const val ACTIVITY_LOG_CATEGORY = "Collectibles Activity Log"
        const val GET_ASSISTANCE_CATEGORY = "Collectibles Get Assistance"
        const val ERRORS_CATEGORY = "Collectibles Errors"

        const val COUNTRY = "Country"
        const val CLASSIFICATION = "Classification"
        const val RECEIVE_METHOD = "Receive Method"
        const val MACHINE_SHORT_NAME = "Machine Short Name"
        const val MACHINE_NAME = "Machine Name"
        const val PRICE = "Price"
        const val BUYBACK_PERCENT = "Buyback Percent"
        const val AMOUNT = "Amount"
        const val TOTAL_AMOUNT = "Total Amount"
        const val TURBO_MODE = "Turbo Mode"
        const val YEAR = "Year"
        const val SERIAL_NUMBER = "Serial Number"
        const val INSURED_VALUE = "Insured Value"
        const val GRADING_COMPANY = "Grading Company"
        const val INVENTORY_TAB = "Inventory Tab"

        // Same literal as iOS rather than the spec's "All Packs"
        const val ALL_PACKS = "all_packs"

        val CollectiblesEntrySource.analyticsValue: String
            get() = when (this) {
                CollectiblesEntrySource.Shtorka -> "Shtorka"
                CollectiblesEntrySource.MainScreen -> "Main Screen"
                CollectiblesEntrySource.Deeplink -> "Deeplink"
                CollectiblesEntrySource.AllServices -> AnalyticsParam.ScreensSources.AllServices.value
            }

        fun CollectibleGachaMachine.toParams(): Map<String, String> = mapOf(
            MACHINE_SHORT_NAME to shortName,
            MACHINE_NAME to name,
        )

        fun CollectiblesCardAnalyticsParams.toParams(): Map<String, String> = buildMap {
            year?.let { put(YEAR, it) }
            serialNumber?.let { put(SERIAL_NUMBER, it) }
            insuredValue?.let { put(INSURED_VALUE, it.toAnalyticsValue()) }
            gradingCompany?.let { put(GRADING_COMPANY, it) }
        }

        fun Boolean.toTurboModeValue(): String = if (this) "On" else "Off"

        fun BigDecimal.toAnalyticsValue(): String = stripTrailingZeros().toPlainString()
    }
}