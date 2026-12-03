package com.tangem.tap.domain.tasks.product

import com.tangem.common.card.FirmwareVersion
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.CardDTO.Companion.RING_BATCH_IDS
import com.tangem.domain.models.scan.CardDTO.Companion.RING_BATCH_PREFIX
import com.tangem.domain.models.scan.ProductType

/** The product type of a multi-currency wallet card */
internal fun CardDTO.walletProductType(): ProductType {
    return when {
        RING_BATCH_IDS.contains(batchId) || batchId.startsWith(RING_BATCH_PREFIX) -> ProductType.Ring
        firmwareVersion >= FirmwareVersion.Ed25519Slip0010Available && settings.isKeysImportAllowed ->
            ProductType.Wallet2
        else -> ProductType.Wallet
    }
}