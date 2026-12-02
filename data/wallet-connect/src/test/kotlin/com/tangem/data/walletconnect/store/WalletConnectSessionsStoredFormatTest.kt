package com.tangem.data.walletconnect.store

import com.domain.blockaid.models.dapp.CheckDAppResult
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletconnect.model.WcPendingApprovalSessionDTO
import com.tangem.domain.walletconnect.model.WcSessionDTO
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.readStoredJson
import com.tangem.test.core.datastore.writeStoredJson
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

/**
 * Guards the stored format of the WalletConnect sessions: files written by the Moshi serializer before the stores moved
 * to kotlinx must read back unchanged, and new writes keep that format.
 *
 * kotlinx also writes the derived [UserWalletId.value] bytes, which Moshi never wrote, so writes are checked by
 * reading them back rather than byte for byte.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletConnectSessionsStoredFormatTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN stored format WHEN read from DataStore THEN sessions are kept`(model: FormatModel) {
        // Act
        val actual = readStoredJson(json = model.json, defaultValue = emptySet<WcSessionDTO>())

        // Assert
        assertThat(actual).isEqualTo(model.value)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN sessions WHEN written to DataStore THEN they read back unchanged`(model: FormatModel) {
        // Act
        val written = writeStoredJson(value = model.value, defaultValue = emptySet())
        val actual = readStoredJson(json = written, defaultValue = emptySet<WcSessionDTO>())

        // Assert
        assertThat(actual).isEqualTo(model.value)
    }

    @Test
    fun `GIVEN session stored before accounts WHEN read from DataStore THEN main account is assumed`() {
        // Arrange
        val json = """[{"topic":"topic","walletId":{"stringValue":"$WALLET_ID"},"url":"https://dapp"}]"""

        // Act
        val actual = readStoredJson(json = json, defaultValue = emptySet<WcSessionDTO>())

        // Assert
        assertThat(actual).containsExactly(
            WcSessionDTO(topic = "topic", walletId = WALLET, url = "https://dapp"),
        )
        assertThat(actual.single().accountId).isEqualTo(AccountId.forMainCryptoPortfolio(WALLET))
    }

    @Test
    fun `GIVEN stored pending approval sessions WHEN read from DataStore THEN they are kept`() {
        // Arrange
        val json = """[{"pairingTopic":"pairing","session":{"topic":"topic","walletId":$WALLET_ID_JSON,""" +
            """"accountId":$ACCOUNT_ID_JSON,"url":"https://dapp","securityStatus":"SAFE",""" +
            """"connectingTime":1700000000000},"expiredTime":1}]"""

        // Act
        val actual = readStoredJson(json = json, defaultValue = emptySet<WcPendingApprovalSessionDTO>())

        // Assert
        assertThat(actual).containsExactly(
            WcPendingApprovalSessionDTO(pairingTopic = "pairing", session = SESSION, expiredTime = 1L),
        )
    }

    @Test
    fun `GIVEN pending approval sessions WHEN written to DataStore THEN they read back unchanged`() {
        // Arrange
        val value = setOf(WcPendingApprovalSessionDTO(pairingTopic = "pairing", session = SESSION, expiredTime = 1L))

        // Act
        val written = writeStoredJson(value = value, defaultValue = emptySet())
        val actual = readStoredJson(json = written, defaultValue = emptySet<WcPendingApprovalSessionDTO>())

        // Assert
        assertThat(actual).isEqualTo(value)
    }

    private fun provideTestModels() = listOf(
        FormatModel(
            value = setOf(SESSION),
            json = """[{"topic":"topic","walletId":{"stringValue":"$WALLET_ID"},""" +
                """"accountId":$ACCOUNT_ID_JSON,"url":"https://dapp",""" +
                """"securityStatus":"SAFE","connectingTime":1700000000000}]""",
        ),
        FormatModel(
            value = setOf(
                SESSION.copy(url = null, connectingTime = null, securityStatus = CheckDAppResult.FAILED_TO_VERIFY),
            ),
            json = """[{"topic":"topic","walletId":{"stringValue":"$WALLET_ID"},""" +
                """"accountId":$ACCOUNT_ID_JSON,"securityStatus":"FAILED_TO_VERIFY"}]""",
        ),
    )

    data class FormatModel(val value: Set<WcSessionDTO>, val json: String)

    private companion object {
        const val WALLET_ID = "0123456789abcdef"
        const val WALLET_ID_JSON = """{"stringValue":"$WALLET_ID"}"""
        val WALLET = UserWalletId(WALLET_ID)
        val SESSION = WcSessionDTO(
            topic = "topic",
            walletId = WALLET,
            accountId = AccountId.forMainCryptoPortfolio(WALLET),
            url = "https://dapp",
            securityStatus = CheckDAppResult.SAFE,
            connectingTime = 1_700_000_000_000L,
        )
        val ACCOUNT_ID_JSON = """{"value":"${SESSION.accountId.value}","userWalletId":$WALLET_ID_JSON}"""
    }
}