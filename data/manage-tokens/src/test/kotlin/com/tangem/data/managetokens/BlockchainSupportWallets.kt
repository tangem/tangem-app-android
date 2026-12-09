package com.tangem.data.managetokens

import com.tangem.common.card.EllipticCurve
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.card.configs.MultiWalletCardConfig
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.hot.sdk.model.HotWalletId

internal object BlockchainSupportWallets {

    val FIRMWARE_4_51 = createFirmware(minor = 51)
    val FIRMWARE_4_52 = createFirmware(minor = 52)

    fun createHotWallet(): UserWallet.Hot = UserWallet.Hot(
        name = "Hot",
        walletId = UserWalletId("012"),
        hotWalletId = HotWalletId(value = "hot", authType = HotWalletId.AuthType.NoPassword),
        wallets = emptyList(),
        isBackedUp = false,
    )

    fun createWallet1(firmware: CardDTO.FirmwareVersion, curves: Set<EllipticCurve>): UserWallet.Cold {
        val scanResponse = MockScanResponseFactory.create(cardConfig = MultiWalletCardConfig, derivedKeys = emptyMap())
        val card = scanResponse.card.copy(
            firmwareVersion = firmware,
            wallets = scanResponse.card.wallets.filter { it.curve in curves },
        )

        return MockUserWalletFactory.create(scanResponse = scanResponse.copy(card = card))
    }

    private fun createFirmware(minor: Int) = CardDTO.FirmwareVersion(
        major = 4,
        minor = minor,
        patch = 0,
        type = FirmwareVersion.FirmwareType.Release,
    )
}