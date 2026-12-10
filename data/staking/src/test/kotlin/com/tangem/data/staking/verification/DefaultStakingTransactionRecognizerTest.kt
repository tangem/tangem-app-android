package com.tangem.data.staking.verification

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.staking.model.NetworkType
import com.tangem.domain.staking.model.StakingIntegrationID
import org.junit.jupiter.api.Test

/**
 * The exhaustive per-network parsing is covered by the SDK
 * (com.tangem.blockchain.transaction.staking.StakingTransactionRecognizerTest). Here we only verify
 * that the adapter routes each supported [NetworkType] and integration rule to the SDK and reports
 * unsupported ones as not recognized.
 */
internal class DefaultStakingTransactionRecognizerTest {

    private val recognizer = DefaultStakingTransactionRecognizer()

    @Test
    fun `GIVEN tron staking tx WHEN recognize THEN delegates to true`() {
        // Arrange
        val json = """{"raw_data_hex":"$TRON_FREEZE_BALANCE_V2_RAW_DATA_HEX"}"""

        // Act & Assert
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.TRON, json)).isTrue()
    }

    @Test
    fun `GIVEN cosmos staking tx WHEN recognize THEN delegates to true`() {
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.COSMOS, COSMOS_DELEGATE_HEX)).isTrue()
    }

    @Test
    fun `GIVEN cardano staking tx WHEN recognize THEN delegates to true`() {
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.CARDANO, "81a10480")).isTrue()
    }

    @Test
    fun `GIVEN solana staking tx WHEN recognize THEN delegates to true`() {
        // Arrange
        val signatureAndHeader = "01" + "00".repeat(SOLANA_SIGNATURE_BYTES) + "010001"
        val accountKeys = "11".repeat(SOLANA_ACCOUNT_KEY_BYTES) + SOLANA_STAKE_PROGRAM_KEY
        val hex = signatureAndHeader + "02" + accountKeys

        // Act & Assert
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.SOLANA, hex)).isTrue()
    }

    @Test
    fun `GIVEN bsc staking tx WHEN recognize THEN delegates to true`() {
        // Arrange
        val json = """{"to":"0x0000000000000000000000000000000000002002"}"""

        // Act & Assert
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.BINANCE, json)).isTrue()
    }

    @Test
    fun `GIVEN supported network non-staking tx WHEN recognize THEN delegates to false`() {
        // Arrange
        val json = """{"raw_data_hex":"$TRON_TRIGGER_SMART_CONTRACT_RAW_DATA_HEX"}"""

        // Act & Assert
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.TRON, json)).isFalse()
    }

    @Test
    fun `GIVEN unsupported network WHEN recognize THEN false`() {
        assertThat(recognizer.isRecognizedStakingTransaction(NetworkType.ETHEREUM, "deadbeef")).isFalse()
    }

    @Test
    fun `GIVEN p2p deposit for account WHEN recognize by integration rule THEN true`() {
        // Act
        val actual = recognizer.isRecognizedByIntegrationRule(
            integrationId = StakingIntegrationID.P2PEthPool,
            accountAddress = P2P_ACCOUNT,
            unsignedTransaction = p2pDeposit(to = P2P_VAULT),
        )

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN p2p deposit to foreign contract WHEN recognize by integration rule THEN false`() {
        // Act
        val actual = recognizer.isRecognizedByIntegrationRule(
            integrationId = StakingIntegrationID.P2PEthPool,
            accountAddress = P2P_ACCOUNT,
            unsignedTransaction = p2pDeposit(to = "0x0000000000000000000000000000000000000001"),
        )

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN pol withdraw rewards WHEN recognize by integration rule THEN true`() {
        // Arrange
        val json = """{"to":"0x15C2b3AdcA66E26B6F230b4023f52a285b7f9995","data":"0xe0db556b","value":"0x0"}"""

        // Act
        val actual = recognizer.isRecognizedByIntegrationRule(
            integrationId = StakingIntegrationID.StakeKit.EthereumToken.Polygon,
            accountAddress = "addr",
            unsignedTransaction = json,
        )

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN ton deposit to chorus one pool WHEN recognize by integration rule THEN true`() {
        // Act
        val actual = recognizer.isRecognizedByIntegrationRule(
            integrationId = StakingIntegrationID.StakeKit.Coin.Ton,
            accountAddress = "addr",
            unsignedTransaction = TON_POOL_DEPOSIT_JSON,
        )

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN ton tx not matching the pools rule WHEN recognize by integration rule THEN false`() {
        // Act
        val actual = recognizer.isRecognizedByIntegrationRule(
            integrationId = StakingIntegrationID.StakeKit.Coin.Ton,
            accountAddress = "addr",
            unsignedTransaction = "deadbeef",
        )

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN integration without rule WHEN recognize by integration rule THEN null`() {
        // Act
        val actual = recognizer.isRecognizedByIntegrationRule(
            integrationId = StakingIntegrationID.StakeKit.Coin.Solana,
            accountAddress = "addr",
            unsignedTransaction = "00",
        )

        // Assert
        assertThat(actual).isNull()
    }

    private fun p2pDeposit(to: String) =
        """{"from":"$P2P_ACCOUNT","to":"$to","data":"$P2P_DEPOSIT_DATA","value":"0x0b1a2bc2ec500000"}"""

    private companion object {

        // Compiled TON transfer to a Chorus One pool with the "Deposit" text comment, bounceable.
        const val TON_POOL_DEPOSIT_JSON = "{\"seqno\":7,\"message\":\"te6ccgEBAQEAQQAAfmIAIrbaQVYE6+y6x0aVW1U4GP4y" +
            "LuO2DJAtVcsnoen2s2Ih3NZQAAAAAAAAAAAAAAAAAAAAAAAARGVwb3NpdA==\"}"

        // Mainnet P2P pool deposit (tx 0x094b91b3…), receiver = sender.
        const val P2P_ACCOUNT = "0x14C642E5A60481B692c0FaF77805419370e11A1F"
        const val P2P_VAULT = "0x4c09bc47db288f998b33cd63bcc1b6ddcce13f33"
        const val P2P_DEPOSIT_DATA = "0xf9609f08" +
            "00000000000000000000000014c642e5a60481b692c0faf77805419370e11a1f" +
            "0000000000000000000000000000000000000000000000000000000000000000"

        // Tron `Transaction.raw` protobuf with a single contract: field 11 (contract) → field 1 (type).
        // 0x36 = FreezeBalanceV2Contract (54), 0x1f = TriggerSmartContract (31).
        const val TRON_FREEZE_BALANCE_V2_RAW_DATA_HEX = "5a020836"
        const val TRON_TRIGGER_SMART_CONTRACT_RAW_DATA_HEX = "5a02081f"

        // `CosmosProtoMessage` protobuf whose delegate messageType is "/cosmos.staking.v1beta1.MsgDelegate".
        const val COSMOS_DELEGATE_HEX = "0a400a270a232f636f736d6f732e7374616b696e672e763162657461312e4d7367" +
            "44656c656761746512001215766961205374616b654b6974204349442d3130303912440a2d0a250a1f2f636f736d6f" +
            "732e63727970746f2e736563703235366b312e5075624b657912020a0012040a02080112130a0d0a057561746f6d12" +
            "043635363510cd88281a0b636f736d6f736875622d342001"

        const val SOLANA_STAKE_PROGRAM_KEY = "06a1d8179137542a983437bdfe2a7ab2557f535c8a78722b68a49dc000000000"
        const val SOLANA_SIGNATURE_BYTES = 64
        const val SOLANA_ACCOUNT_KEY_BYTES = 32
    }
}