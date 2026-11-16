package com.tangem.features.survey.impl.nativesurvey.invite

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isLocked
import com.tangem.features.survey.NativeSurveyInvite
import com.tangem.features.survey.NativeSurveyInviteTrigger
import com.tangem.features.survey.SurveyFeatureToggles
import com.tangem.features.survey.impl.nativesurvey.model.SurveyEntry
import com.tangem.features.survey.impl.nativesurvey.model.SurveySource
import com.tangem.features.survey.impl.nativesurvey.repository.NativeSurveyRepository
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class DefaultNativeSurveyInviteTrigger @Inject constructor(
    private val surveyFeatureToggles: SurveyFeatureToggles,
    private val repository: NativeSurveyRepository,
    private val abTestsManager: ABTestsManager,
) : NativeSurveyInviteTrigger {

    private val isChecked = AtomicBoolean(false)

    override val isInviteShown: StateFlow<Boolean>
        field = MutableStateFlow(false)

    override suspend fun findInvite(userWallet: UserWallet, isSlotTaken: suspend () -> Boolean): NativeSurveyInvite? {
        if (!surveyFeatureToggles.isNpsSurveyEnabled || !repository.isAvailable) return null
        if (!isChecked.compareAndSet(false, true)) return null
        // The survey opens only for an unlocked wallet, so the sheet would lead nowhere
        if (isSlotTaken() || userWallet.isLocked) return null

        // Reading the variant for real records the exposure, so it waits for an assigned variant with a valid payload
        abTestsManager.peekValue(FLAG_KEY) ?: return null
        val invite = abTestsManager.peekPayload(FLAG_KEY)?.toInviteOrNull(userWallet) ?: run {
            TangemLogger.i("Native survey: the variant of $FLAG_KEY has no valid survey_id")
            return null
        }
        abTestsManager.getValue(key = FLAG_KEY, defaultValue = "")

        return invite.takeUnless { repository.isSheetClosed(it.toEntry(userWallet)) }
    }

    fun markShown() {
        isInviteShown.value = true
    }

    /** Numbers may come as JSON numbers or as strings of digits; a malformed term counts as absent. */
    private fun String.toInviteOrNull(userWallet: UserWallet): NativeSurveyInvite? {
        val payload = runCatching { Json.parseToJsonElement(this) }.getOrNull() as? JsonObject ?: return null
        val surveyId = payload.primitive("survey_id")?.longOrNull?.takeIf { it > 0 } ?: return null

        return NativeSurveyInvite(
            surveyId = surveyId,
            stage = payload.primitive("stage")?.takeIf { it.isString }?.content.orEmpty(),
            repeatAfterDays = payload.days("repeat_after_days"),
            retryAfterCloseDays = payload.days("retry_after_close_days"),
            userWalletId = userWallet.walletId,
        )
    }

    private fun JsonObject.primitive(key: String): JsonPrimitive? = get(key) as? JsonPrimitive

    private fun JsonObject.days(key: String): Int? = primitive(key)?.intOrNull?.takeIf { it >= 0 }

    companion object {
        const val FLAG_KEY = "twi_1898_nps_survey"
    }
}

internal fun NativeSurveyInvite.toEntry(userWallet: UserWallet) = SurveyEntry(
    surveyId = surveyId,
    source = SurveySource.SHEET,
    stage = stage,
    repeatAfterDays = repeatAfterDays,
    userWallet = userWallet,
    retryAfterCloseDays = retryAfterCloseDays,
)