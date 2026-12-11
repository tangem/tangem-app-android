package com.tangem.domain.card.common.extensions

import com.tangem.common.card.FirmwareVersion
import com.tangem.domain.card.common.TwinsHelper
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.models.scan.CardDTO
import java.util.Locale

// Checks on a raw card, for code that runs before the product type is known (scan, wallet creation, wallet ID).
// Once a ScanResponse exists, use CardTypesResolver instead.

private const val START_2_COIN_ISSUER = "start2coin"
private const val TEST_CARD_BATCH = "99FF"
private const val TEST_CARD_ID_PREFIX = "FF99"
private val oldStyleDerivationBatches = setOf("AC01", "AC02", "CB95")
private val backupRequiredFirmwareVersion = FirmwareVersion(major = 6, minor = 21)

val CardDTO.isTangemTwins: Boolean
    get() = TwinsHelper.getTwinCardNumber(cardId) != null

val CardDTO.isStart2Coin: Boolean
    get() = issuer.name.lowercase(Locale.US) == START_2_COIN_ISSUER

val CardDTO.isWallet2: Boolean
    get() = firmwareVersion >= FirmwareVersion.Ed25519Slip0010Available && settings.isKeysImportAllowed

val CardDTO.isTestCard: Boolean
    get() = batchId == TEST_CARD_BATCH && cardId.startsWith(TEST_CARD_ID_PREFIX)

val CardDTO.hasOldStyleDerivation: Boolean
    get() = batchId in oldStyleDerivationBatches

/** Backup is mandatory on cards with firmware 6.21 and higher, demo cards excepted. */
val CardDTO.canSkipBackup: Boolean
    get() = firmwareVersion < backupRequiredFirmwareVersion || DemoConfig.isDemoCardId(cardId)