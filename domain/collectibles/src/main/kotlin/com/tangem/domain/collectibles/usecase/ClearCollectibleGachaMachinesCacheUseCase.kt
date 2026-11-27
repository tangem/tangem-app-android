package com.tangem.domain.collectibles.usecase

import com.tangem.domain.collectibles.repository.CollectiblesRepository
import javax.inject.Inject

class ClearCollectibleGachaMachinesCacheUseCase @Inject constructor(
    private val repository: CollectiblesRepository,
) {

    operator fun invoke() = repository.clearMachinesCache()
}