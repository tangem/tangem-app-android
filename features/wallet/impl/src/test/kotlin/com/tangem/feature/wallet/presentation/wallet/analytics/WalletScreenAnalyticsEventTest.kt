package com.tangem.feature.wallet.presentation.wallet.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.OncePerSignInSessionEvent
import com.tangem.domain.models.wallet.UserWalletId
import org.junit.jupiter.api.Test

internal class WalletScreenAnalyticsEventTest {

    @Test
    fun `GIVEN permanent upgrade banner WHEN notice built THEN it matches the spec`() {
        // Act
        val actual = WalletScreenAnalyticsEvent.MainScreen.NoticePermanentUpgradeBanner(UserWalletId("011"))

        // Assert
        assertThat(actual.id).isEqualTo("[Main Screen] Notice - Permanent Upgrade Banner")
        assertThat(actual.params).isEmpty()
    }

    @Test
    fun `GIVEN two wallets WHEN notices built THEN each wallet is limited to one notice per sign-in session separately`() {
        // Act
        val first = WalletScreenAnalyticsEvent.MainScreen.NoticePermanentUpgradeBanner(UserWalletId("011"))
        val sameWallet = WalletScreenAnalyticsEvent.MainScreen.NoticePermanentUpgradeBanner(UserWalletId("011"))
        val otherWallet = WalletScreenAnalyticsEvent.MainScreen.NoticePermanentUpgradeBanner(UserWalletId("022"))

        // Assert
        assertThat(first).isInstanceOf(OncePerSignInSessionEvent::class.java)
        assertThat(sameWallet.oneTimeEventId).isEqualTo(first.oneTimeEventId)
        assertThat(otherWallet.oneTimeEventId).isNotEqualTo(first.oneTimeEventId)
    }

    @Test
    fun `GIVEN accounts mode WHEN screen opened built THEN accounts count is reported with the other params`() {
        // Act
        val actual = createScreenOpened(accountsCount = 3)

        // Assert
        assertThat(actual.id).isEqualTo("[Main Screen] Screen opened")
        assertThat(actual.params).isEqualTo(
            mapOf(
                "Mobile Wallet" to "Yes",
                "Mobile Wallets Count" to "2",
                "Accounts Count" to "3",
                "App Theme" to "Dark",
                "Wallet Type" to "Seedless",
                "App Currency" to "USD",
                "Backuped" to "Yes",
                "Referral" to "False",
                "Referral_ID" to "Empty",
            ),
        )
    }

    @Test
    fun `GIVEN accounts mode is off WHEN screen opened built THEN accounts count is not reported`() {
        // Act
        val actual = createScreenOpened(accountsCount = null)

        // Assert
        assertThat(actual.params).isEqualTo(
            mapOf(
                "Mobile Wallet" to "Yes",
                "Mobile Wallets Count" to "2",
                "App Theme" to "Dark",
                "Wallet Type" to "Seedless",
                "App Currency" to "USD",
                "Backuped" to "Yes",
                "Referral" to "False",
                "Referral_ID" to "Empty",
            ),
        )
    }

    @Test
    fun `GIVEN shtorka auto open WHEN event built THEN it matches the spec`() {
        // Act
        val actual = WalletScreenAnalyticsEvent.MarketsScreenAutoOpen()

        // Assert
        assertThat(actual.id).isEqualTo("[Markets] Markets Screen Auto Open")
        assertThat(actual.params).isEqualTo(emptyMap<String, String>())
    }

    @Test
    fun `GIVEN packs owner key missing WHEN sync addresses event built THEN it matches the spec`() {
        // Act
        val actual = WalletScreenAnalyticsEvent.CollectiblesSyncAddressesClicked()

        // Assert
        assertThat(actual.id).isEqualTo("[Collectibles Main Tangem Screen] Button - Synchronize Addresses")
        assertThat(actual.params).isEqualTo(emptyMap<String, String>())
    }

    private fun createScreenOpened(accountsCount: Int?) = WalletScreenAnalyticsEvent.MainScreen.ScreenOpened(
        hasMobileWallet = true,
        mobileWalletsCount = 2,
        accountsCount = accountsCount,
        isBackedUp = true,
        completedBackups = emptySet(),
        theme = "Dark",
        isImported = false,
        referralId = null,
        appCurrency = "USD",
    )
}