package com.tangem.features.collectibles.impl.common.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ActivityType
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.BlockaidResultType
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.CardSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.InventoryTab
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.PackUnopenedSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ReceiveMethod
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.SupportSource
import com.tangem.features.collectibles.impl.createInventoryNft
import com.tangem.features.collectibles.impl.createMachine
import com.tangem.features.collectibles.impl.createOpenedPack
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryTab
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN built THEN its id and params match the spec`(model: EventModel) {
        // Act
        val actual = model.event

        // Assert
        assertThat(actual.id).isEqualTo(model.expectedId)
        assertThat(actual.params).isEqualTo(model.expectedParams)
    }

    @ParameterizedTest
    @MethodSource("provideActivityTypes")
    fun `GIVEN an activity event WHEN mapped THEN its analytics type matches the spec`(model: ActivityModel) {
        // Act
        val actual = model.event.toAnalyticsType().value

        // Assert
        assertThat(actual).isEqualTo(model.expectedType)
    }

    @ParameterizedTest
    @MethodSource("provideInventoryTabs")
    fun `GIVEN an inventory tab WHEN mapped THEN its analytics value matches the spec`(model: InventoryTabModel) {
        // Act
        val actual = model.tab.toAnalyticsTab().value

        // Assert
        assertThat(actual).isEqualTo(model.expectedValue)
    }

    @Test
    fun `GIVEN an inventory card WHEN converted THEN the grading company comes from the grade`() {
        // Act
        val actual = CollectiblesCardAnalyticsParams.from(createInventoryNft())

        // Assert
        assertThat(actual).isEqualTo(
            CollectiblesCardAnalyticsParams(
                year = "2002",
                serialNumber = "88/105",
                insuredValue = BigDecimal("13"),
                gradingCompany = "CGC",
            ),
        )
    }

    @Test
    fun `GIVEN an opened pack WHEN converted THEN its card facts are taken`() {
        // Act
        val actual = CollectiblesCardAnalyticsParams.from(createOpenedPack())

        // Assert
        assertThat(actual).isEqualTo(
            CollectiblesCardAnalyticsParams(
                year = "2024",
                serialNumber = "216",
                insuredValue = BigDecimal("62"),
                gradingCompany = "PSA",
            ),
        )
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = CollectiblesAnalyticsEvent.OnboardingScreenOpened(CollectiblesEntrySource.Shtorka),
            expectedId = "[Collectibles Onboarding] Screen Opened - Onboarding",
            expectedParams = mapOf("Source" to "Shtorka"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.OnboardingScreenOpened(CollectiblesEntrySource.MainScreen),
            expectedId = "[Collectibles Onboarding] Screen Opened - Onboarding",
            expectedParams = mapOf("Source" to "Main Screen"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.OnboardingScreenOpened(CollectiblesEntrySource.Deeplink),
            expectedId = "[Collectibles Onboarding] Screen Opened - Onboarding",
            expectedParams = mapOf("Source" to "Deeplink"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.OnboardingScreenOpened(CollectiblesEntrySource.AllServices),
            expectedId = "[Collectibles Onboarding] Screen Opened - Onboarding",
            expectedParams = mapOf("Source" to "All Services"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.PacksOnboardingScreenOpened(CollectiblesEntrySource.AllServices),
            expectedId = "[Packs] Onboarding Screen Opened",
            expectedParams = mapOf("Source" to "All Services"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.CreatePacksAccountClicked(),
            expectedId = "[Collectibles Onboarding] Button - Create Packs Account",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RegionRestrictionsShown("US", RegionRestrictionSource.Onboarding),
            expectedId = "[Collectibles Errors] Region Restrictions",
            expectedParams = mapOf("Country" to "US", "Source" to "Onboarding"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RegionRestrictionsShown(null, RegionRestrictionSource.Funding),
            expectedId = "[Collectibles Errors] Region Restrictions",
            expectedParams = mapOf("Source" to "Funding"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RegionRestrictionsShown("CA", RegionRestrictionSource.OpenPack),
            expectedId = "[Collectibles Errors] Region Restrictions",
            expectedParams = mapOf("Country" to "CA", "Source" to "Open Pack"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RegionRestrictionsShown("CA", RegionRestrictionSource.Buyback),
            expectedId = "[Collectibles Errors] Region Restrictions",
            expectedParams = mapOf("Country" to "CA", "Source" to "Buyback"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RegionRestrictionsShown("US", RegionRestrictionSource.Main),
            expectedId = "[Collectibles Errors] Region Restrictions",
            expectedParams = mapOf("Country" to "US", "Source" to "Main"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.OnboardingPassed(),
            expectedId = "[Collectibles Onboarding] Onboarding Passed",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.AccountScreenOpened(CollectiblesEntrySource.MainScreen),
            expectedId = "[Collectibles Account Main Screen] Screen Opened - Gacha Account",
            expectedParams = mapOf("Source" to "Main Screen"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RelinkAccountClicked(),
            expectedId = "[Collectibles Account Main Screen] Button - Relink Account",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.PacksCategoryChosen(categoryId = null),
            expectedId = "[Collectibles Account Main Screen] Choose Packs Category",
            expectedParams = mapOf("Category" to "all_packs"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.PacksCategoryChosen(categoryId = "pokemon"),
            expectedId = "[Collectibles Account Main Screen] Choose Packs Category",
            expectedParams = mapOf("Category" to "pokemon"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.AddFundsClicked(ReceiveMethod.Wallet),
            expectedId = "[Collectibles Account Main Screen] Button - Add Funds",
            expectedParams = mapOf("Receive Method" to "Wallet"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.AddFundsClicked(ReceiveMethod.ExternalWallet),
            expectedId = "[Collectibles Account Main Screen] Button - Add Funds",
            expectedParams = mapOf("Receive Method" to "External Wallet"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.WithdrawalClicked(),
            expectedId = "[Collectibles Account Main Screen] Button - Withdrawal",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.MachineScreenOpened(MACHINE),
            expectedId = "[Collectibles Machine] Gacha Machine Screen Opened",
            expectedParams = mapOf(
                "Machine Short Name" to "Pokemon 50",
                "Machine Name" to "Pokemon Legendary 50",
                "Price" to "50",
                "Buyback Percent" to "85",
            ),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.OpenForClicked(MACHINE),
            expectedId = "[Collectibles Machine] Button - Open For",
            expectedParams = mapOf(
                "Machine Short Name" to "Pokemon 50",
                "Machine Name" to "Pokemon Legendary 50",
                "Amount" to "50",
            ),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.ApproveClicked(MACHINE, isTurboEnabled = true),
            expectedId = "[Collectibles Machine] Button - Approve",
            expectedParams = mapOf(
                "Machine Short Name" to "Pokemon 50",
                "Machine Name" to "Pokemon Legendary 50",
                "Total Amount" to "52.5",
                "Turbo Mode" to "On",
            ),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.TurboModeToggled(MACHINE, isEnabled = false),
            expectedId = "[Collectibles Machine] Toggle - Turbo Mode",
            expectedParams = mapOf(
                "Machine Short Name" to "Pokemon 50",
                "Machine Name" to "Pokemon Legendary 50",
                "Turbo Mode" to "Off",
            ),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.TurboModeInfoOpened(),
            expectedId = "[Collectibles Machine] Info - Turbo Mode",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.BuybackClicked(CARD, CardSource.AfterPurchase, categoryId = "pokemon"),
            expectedId = "[Collectibles Card] Button - Buyback",
            expectedParams = mapOf("Source" to "After Purchase") + CARD_PARAMS + mapOf("Category" to "pokemon"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.BuybackClicked(CARD, CardSource.Inventory, categoryId = null),
            expectedId = "[Collectibles Card] Button - Buyback",
            expectedParams = mapOf("Source" to "Inventory") + CARD_PARAMS,
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.KeepCardClicked(CARD, categoryId = "pokemon"),
            expectedId = "[Collectibles Card] Button - Keep Card",
            expectedParams = CARD_PARAMS + mapOf("Category" to "pokemon"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.CardTapped(CARD),
            expectedId = "[Collectibles Card] Tap - Card",
            expectedParams = CARD_PARAMS,
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.CardTapped(EMPTY_CARD),
            expectedId = "[Collectibles Card] Tap - Card",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.GetPhysicalDeliveryClicked(CARD),
            expectedId = "[Collectibles Inventory] Button - Get Physical Delivery",
            expectedParams = CARD_PARAMS,
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.GetPhysicalDeliveryClicked(EMPTY_CARD),
            expectedId = "[Collectibles Inventory] Button - Get Physical Delivery",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.InventoryScreenOpened(),
            expectedId = "[Collectibles Inventory] Screen Opened - Inventory",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.InventoryTabChosen(InventoryTab.Buyback),
            expectedId = "[Collectibles Inventory] Inventory Tab",
            expectedParams = mapOf("Inventory Tab" to "Buyback"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.InventoryTabChosen(InventoryTab.Collection),
            expectedId = "[Collectibles Inventory] Inventory Tab",
            expectedParams = mapOf("Inventory Tab" to "Collection"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.ActivityLogScreenOpened(),
            expectedId = "[Collectibles Activity Log] Screen Opened - Activity Log",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.ActivityLogItemOpened(ActivityType.InstantBuyback),
            expectedId = "[Collectibles Activity Log] Activity Log Item Opened",
            expectedParams = mapOf("Type" to "Instant Buyback"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                SupportSource.ActivityLog,
                ActivityType.AddFunds,
            ),
            expectedId = "[Collectibles Get Assistance] Screen Opened - Get Assistance",
            expectedParams = mapOf("Source" to "Activity Log", "Type" to "Add Funds"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                SupportSource.FailedOpenPack,
                ActivityType.PurchasePack,
            ),
            expectedId = "[Collectibles Get Assistance] Screen Opened - Get Assistance",
            expectedParams = mapOf("Source" to "Failed Open Pack", "Type" to "Purchase Pack"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.BlockaidIssue(BlockaidResultType.Malicious, "untrusted_contract"),
            expectedId = "[Collectibles Errors] Blockaid Issue",
            expectedParams = mapOf("Type" to "Malicious", "Classification" to "untrusted_contract"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.BlockaidIssue(BlockaidResultType.Warning, classification = null),
            expectedId = "[Collectibles Errors] Blockaid Issue",
            expectedParams = mapOf("Type" to "Warning"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Onboarding),
            expectedId = "[Collectibles Errors] Something Went Wrong",
            expectedParams = mapOf("Source" to "Onboarding"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Relink),
            expectedId = "[Collectibles Errors] Something Went Wrong",
            expectedParams = mapOf("Source" to "Relink"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.PurchasePack),
            expectedId = "[Collectibles Errors] Something Went Wrong",
            expectedParams = mapOf("Source" to "Purchase Pack"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.OpenPack),
            expectedId = "[Collectibles Errors] Something Went Wrong",
            expectedParams = mapOf("Source" to "Open Pack"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Buyback),
            expectedId = "[Collectibles Errors] Something Went Wrong",
            expectedParams = mapOf("Source" to "Buyback"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.LowInventory(MACHINE, isTurboEnabled = true),
            expectedId = "[Collectibles Errors] Low Inventory",
            expectedParams = mapOf(
                "Machine Short Name" to "Pokemon 50",
                "Machine Name" to "Pokemon Legendary 50",
                "Turbo Mode" to "On",
            ),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.PaymentInProgressShown(),
            expectedId = "[Collectibles Errors] Payment In Progress",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.PackUnopenedShown(PackUnopenedSource.AccountScreen),
            expectedId = "[Collectibles Errors] Pack Unopened",
            expectedParams = mapOf("Source" to "Account Screen"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.PackUnopenedShown(PackUnopenedSource.Spin),
            expectedId = "[Collectibles Errors] Pack Unopened",
            expectedParams = mapOf("Source" to "Spin"),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.FailedToOpenPack(),
            expectedId = "[Collectibles Errors] Failed To Open Pack",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = CollectiblesAnalyticsEvent.RefundOnTheWayShown(),
            expectedId = "[Collectibles Errors] Refund On The Way",
            expectedParams = emptyMap(),
        ),
    )

    private fun provideActivityTypes(): List<ActivityModel> {
        val card = CollectibleActivityEvent.Card(year = null, serialNumber = null, cardName = null)
        return listOf(
            ActivityModel(
                CollectibleActivityEvent.FundsAdded(ID, AT, ID, ID, BigDecimal.ONE, fromAddress = "a"),
                "Add Funds",
            ),
            ActivityModel(
                CollectibleActivityEvent.Withdrawn(ID, AT, ID, ID, BigDecimal.ONE, toAddress = "a"),
                "Withdrawal",
            ),
            ActivityModel(
                CollectibleActivityEvent.PackPurchased(ID, AT, ID, ID, BigDecimal.ONE, machineName = "m"),
                "Purchase Pack",
            ),
            ActivityModel(
                CollectibleActivityEvent.PackRefunded(ID, AT, ID, ID, BigDecimal.ONE, machineName = "m"),
                "Pack Refund",
            ),
            ActivityModel(
                CollectibleActivityEvent.InstantBuyback(ID, AT, ID, ID, BigDecimal.ONE, card),
                "Instant Buyback",
            ),
            ActivityModel(
                CollectibleActivityEvent.ManualBuyback(ID, AT, ID, ID, BigDecimal.ONE, card),
                "Manual Buyback",
            ),
            ActivityModel(
                CollectibleActivityEvent.NftReceived(ID, AT, ID, ID, card, insuredValue = null),
                "NFT Received",
            ),
        )
    }

    data class EventModel(
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    )

    private fun provideInventoryTabs() = listOf(
        InventoryTabModel(CollectiblesInventoryTab.Buyback, expectedValue = "Buyback"),
        InventoryTabModel(CollectiblesInventoryTab.Collection, expectedValue = "Collection"),
    )

    data class ActivityModel(val event: CollectibleActivityEvent, val expectedType: String)

    data class InventoryTabModel(val tab: CollectiblesInventoryTab, val expectedValue: String)

    private companion object {
        const val ID = "id"
        val AT: Instant = Instant.parse("2026-12-01T10:00:00Z")

        val MACHINE = createMachine(
            name = "Pokemon Legendary 50",
            shortName = "Pokemon 50",
            price = BigDecimal("50.00"),
            feeAmount = BigDecimal("2.50"),
            instantBuybackPercent = 85,
        )

        val CARD = CollectiblesCardAnalyticsParams(
            year = "2002",
            serialNumber = "88/105",
            insuredValue = BigDecimal("13.50"),
            gradingCompany = "PSA",
        )
        val CARD_PARAMS = mapOf(
            "Year" to "2002",
            "Serial Number" to "88/105",
            "Insured Value" to "13.5",
            "Grading Company" to "PSA",
        )
        val EMPTY_CARD = CollectiblesCardAnalyticsParams(
            year = null,
            serialNumber = null,
            insuredValue = null,
            gradingCompany = null,
        )
    }
}