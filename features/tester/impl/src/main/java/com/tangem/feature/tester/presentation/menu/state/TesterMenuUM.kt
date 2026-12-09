package com.tangem.feature.tester.presentation.menu.state

import androidx.annotation.StringRes
import com.tangem.feature.tester.impl.R
import com.tangem.feature.tester.presentation.navigation.TesterScreen
import kotlinx.collections.immutable.ImmutableSet

/**
 * Content state of tester menu screen
 *
 * @property titleResId    title of the app bar; sub-menus pass their own
 * @property onBackClick   the lambda to be invoked when back button is pressed
 * @property buttons       list of buttons
 * @property onButtonClick the lambda to be invoked when tester button is pressed
 */
internal data class TesterMenuUM(
    val onBackClick: () -> Unit,
    val buttons: ImmutableSet<ButtonUM>,
    val onButtonClick: (ButtonUM) -> Unit,
    @StringRes val titleResId: Int = R.string.tester_menu,
) {

    enum class ButtonUM(@StringRes val textResId: Int, val screen: TesterScreen) {
        FEATURE_TOGGLES(R.string.feature_toggles, TesterScreen.FEATURE_TOGGLES),
        EXCLUDED_BLOCKCHAINS(R.string.excluded_blockchains, TesterScreen.EXCLUDED_BLOCKCHAINS),
        ENVIRONMENT_TOGGLES(R.string.environment_toggles, TesterScreen.ENVIRONMENTS_TOGGLES),
        BLOCKCHAIN_PROVIDERS(R.string.blockchain_providers, TesterScreen.BLOCKCHAIN_PROVIDERS),
        TESTER_ACTIONS(R.string.tester_actions, TesterScreen.TESTER_ACTIONS),
        TEST_PUSHES(R.string.test_push, TesterScreen.TEST_PUSHES),
        ACCOUNTS(R.string.accounts, TesterScreen.ACCOUNTS),
        ADDRESSES_INFO(R.string.addresses_info, TesterScreen.ADDRESSES_INFO),
        STORY_BOOK(R.string.story_book, TesterScreen.STORY_BOOK),
        SURVEY_SPARROW(R.string.survey_sparrow, TesterScreen.SURVEY_SPARROW),
        BACKEND_AUTH_STATUS(R.string.backend_auth_status, TesterScreen.BACKEND_AUTH_STATUS),
        SELL_REDIRECT_GENERATOR(R.string.sell_redirect_generator, TesterScreen.SELL_REDIRECT_GENERATOR),
        SOCIAL_LOGIN(R.string.social_login, TesterScreen.SOCIAL_LOGIN),
        DEEP_LINKS(R.string.deep_links, TesterScreen.DEEP_LINKS),
        DEEP_LINKS_AND_PUSHES(R.string.deep_links_and_pushes, TesterScreen.DEEP_LINKS_AND_PUSHES),
    }
}