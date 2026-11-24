package com.tangem.features.survey

import com.tangem.domain.models.wallet.UserWallet
import kotlinx.coroutines.flow.StateFlow

interface NativeSurveyInviteTrigger {

    /** Shown in this launch: the "Enjoying Tangem?" card stays hidden until the next one. */
    val isInviteShown: StateFlow<Boolean>

    /**
     * The invitation to show on the first main screen of a launch, if the experiment and its terms allow one.
     *
     * @param isSlotTaken whether the main screen is no longer free for the sheet. Asked before the experiment is read,
     *                    so a taken slot records no exposure
     */
    suspend fun findInvite(userWallet: UserWallet, isSlotTaken: suspend () -> Boolean): NativeSurveyInvite?
}