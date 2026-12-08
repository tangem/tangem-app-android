package com.tangem.common

import android.Manifest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.printToLog
import androidx.datastore.preferences.core.MutablePreferences
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.kaspersky.components.alluresupport.interceptors.step.ScreenshotStepInterceptor
import com.kaspersky.components.alluresupport.withForcedAllureSupport
import com.kaspersky.components.composesupport.config.addComposeSupport
import com.kaspersky.kaspresso.kaspresso.Kaspresso
import com.kaspersky.kaspresso.testcases.api.testcase.TestCase
import com.tangem.common.allure.FailedStepScreenshotInterceptor
import com.tangem.common.constants.TestConstants.ALLURE_LABEL_NAME
import com.tangem.common.constants.TestConstants.ALLURE_LABEL_VALUE
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.rules.ApiEnvironmentRule
import com.tangem.common.utils.resetWireMockScenarios
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.store.datasource.preferences.StorePreferencesKeys
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.datasource.remote.interceptors.WireMockRedirectInterceptor
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.features.pushnotifications.api.utils.PUSH_PERMISSION
import com.tangem.tap.MainActivity
import dagger.hilt.android.testing.HiltAndroidRule
import io.qameta.allure.kotlin.Allure
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import javax.inject.Inject

abstract class BaseTestCase : TestCase(
    kaspressoBuilder = Kaspresso.Builder.withForcedAllureSupport(
        shouldRecordVideo = false
    ).apply {
        stepWatcherInterceptors = stepWatcherInterceptors.filter {
            it !is ScreenshotStepInterceptor
        }.toMutableList()
        stepWatcherInterceptors.addAll(
            listOf(
                FailedStepScreenshotInterceptor(screenshots)
            )
        )
    }.addComposeSupport()
) {

    @Inject
    lateinit var apiConfigsManager: ApiConfigsManager

    @Inject
    lateinit var appPreferencesStore: AppPreferencesStore

    private val storePreferencesKeys = StorePreferencesKeys()

    @Inject
    lateinit var walletManagersFacade: WalletManagersFacade

    @Inject
    lateinit var getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase

    @Inject
    lateinit var singleAccountListSupplier: SingleAccountListSupplier

    private val hiltRule = HiltAndroidRule(this)
    private val apiEnvironmentRule = ApiEnvironmentRule()
    private val permissionRule = GrantPermissionRule.grant(
        Manifest.permission.POST_NOTIFICATIONS,
    )

    /**
     * It is important to use `ComposeRule` without specifying an activity to ensure that the initialization order of
     * all test rules is fully controlled.
     */
    val composeTestRule = createEmptyComposeRule()

    private val semanticTreePrinterRule = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description?) {
            runCatching {
                runBlocking {
                    withTimeoutOrNull(SEMANTIC_TREE_PRINT_TIMEOUT_MS) { printAllRoots() }
                }
            }
        }
    }

    @Rule
    @JvmField
    val ruleChain: TestRule = RuleChain
        .outerRule(hiltRule)
        .around(applicationInjectionRule())
        .around(permissionRule)
        .around(apiEnvironmentRule)
        .around(composeTestRule)
        .around(semanticTreePrinterRule)

    /**
     * Initialization order is important:
     * – all WireMock scenarios are reset first, so a test never inherits state from its predecessor,
     * – DI dependencies must be injected next,
     * – then the API environment should be set up,
     * – and only after that the activity should be launched.
     *
     * Because of the leading reset, tests declare only the scenario states they need and never roll them
     * back: [additionalAfterSection] is for non-WireMock cleanup (system properties, clipboard, network).
     */
    protected fun setupHooks(
        useWireMock: Boolean = true,
        additionalBeforeAppLaunchSection: () -> Unit = {},
        additionalPreferencesSection: ((MutablePreferences) -> Unit)? = null,
        additionalStorageSection: () -> Unit = {},
        additionalBeforeSection: () -> Unit = {},
        additionalAfterSection: () -> Unit = {},
    ) = before {
        Allure.label(ALLURE_LABEL_NAME, ALLURE_LABEL_VALUE)
        // Record the launch-time feature-toggle overrides so the report shows the run configuration.
        FeatureToggleArgs.rawArg()?.takeIf { it.isNotBlank() }?.let { overrides ->
            Allure.parameter("feature_toggles", overrides)
        }
        if (useWireMock) {
            val wiremockUrl = InstrumentationRegistry.getArguments().getString(WIREMOCK_BASE_URL_ARG)
            WireMockRedirectInterceptor.overriddenBaseUrl = wiremockUrl
            // Every test starts from a clean WireMock: all scenarios back to their initial state. This runs before
            // `additionalBeforeAppLaunchSection` and the activity launch, because scenarios read at app start
            // (`/v1/networks/providers`, stories) must already be reset by the time the app boots. Tests therefore
            // only declare the states they need — they never have to roll them back afterwards.
            check(resetWireMockScenarios()) {
                "Failed to reset WireMock scenarios at ${wiremockUrl ?: "the remote instance"}. Every test depends " +
                    "on a clean scenario state, so continuing would fail later for an unrelated-looking reason."
            }
        } else {
            // E2E tests run against production: never redirect to or depend on a local/remote WireMock.
            WireMockRedirectInterceptor.overriddenBaseUrl = null
        }
        additionalBeforeAppLaunchSection()
        hiltRule.inject()
        runBlocking {
            appPreferencesStore.editData { mutablePreferences ->
                mutablePreferences.set(
                    key = storePreferencesKeys.notificationsUserAllowSendAddressesKey,
                    value = false
                )
            }
            appPreferencesStore.editData { mutablePreferences ->
                mutablePreferences.set(
                    key = storePreferencesKeys.getShouldShowNotificationKey("EnablePushesReminderNotification"),
                    value = false
                )
            }
            // Since [REDACTED_TASK_KEY] the ask also lives inside onboarding (AddressSyncStep.ASK_NOTIFICATIONS),
            // which reads this key — without it the import flow stops on the Notifications step.
            appPreferencesStore.editData { mutablePreferences ->
                mutablePreferences.set(
                    key = storePreferencesKeys.getShouldShowPermission(PUSH_PERMISSION),
                    value = false
                )
            }
            // A fresh install raises the shtorka over Main 2 s after launch (TWI-1961) and covers the screen.
            // A test of the auto-open itself sets this back to false in `additionalPreferencesSection`.
            appPreferencesStore.editData { mutablePreferences ->
                mutablePreferences.set(key = storePreferencesKeys.shtorkaAutoOpenDisabledKey, value = true)
            }
            additionalPreferencesSection?.let { section -> appPreferencesStore.editData { section(it) } }
        }
        // Repositories edit their DataStores themselves, which would hang inside the preferences transaction above
        additionalStorageSection()
        apiEnvironmentRule.setup(apiConfigsManager)
        ActivityScenario.launch(MainActivity::class.java)
        Intents.init()
        additionalBeforeSection()
    }.after {
        additionalAfterSection()
        Intents.release()
    }

    /**
     * Prints the Compose semantics tree to logcat for debugging UI tests.
     *
     * @param rootIndex       Use rootIndex > 0, if you need to print semantics tree for bottom sheet.
     *                        Default: 0.
     * @param useUnmergedTree When true, shows unmerged tree with all individual nodes.
     *                        Use for accessing inner elements of compound components.
     *                        Default: false (merged tree - accessibility view).
     * @param tag             Log tag for filtering in logcat. Default: "SEMANTIC_TREE".
     * @param maxDepth        Maximum nesting level to print. Use to avoid log overflow.
     *                        Default: Int.MAX_VALUE (unlimited depth).
     */
    fun printSemanticTree(
        rootIndex: Int = 0,
        useUnmergedTree: Boolean = false,
        tag: String = "SEMANTIC_TREE",
        maxDepth: Int = Int.MAX_VALUE
    ) {
        composeTestRule.onAllNodes(isRoot(), useUnmergedTree = useUnmergedTree)[rootIndex]
            .printToLog(tag, maxDepth)
    }

    fun printAllRoots(
        tag: String = "ComposeTree",
    ) {
        val roots = composeTestRule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        repeat(count) { index ->
            roots[index].printToLog("$tag[$index]")
        }
    }

    fun waitForIdle() = composeTestRule.waitForIdle()

    /**
     * Waits until [block] stops throwing (or [timeoutMillis] elapses). Use in scenario (BaseTestCase extension)
     * code where flakySafely is unavailable; in test bodies prefer flakySafely.
     */
    fun awaitSuccess(timeoutMillis: Long = WAIT_UNTIL_TIMEOUT, block: () -> Unit) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) { runCatching(block).isSuccess }
    }

    /**
     * Like [awaitSuccess], but on timeout runs [block] once more so the failure carries its own assertion
     * message ("expected X, was Y") instead of a bare `ComposeTimeoutException`.
     */
    fun awaitAssert(timeoutMillis: Long = WAIT_UNTIL_TIMEOUT, block: () -> Unit) {
        runCatching { awaitSuccess(timeoutMillis, block) }.onFailure { block() }
    }

    /**
     * Per-test feature-toggle overrides, keyed by [com.tangem.core.configtoggle.FeatureToggles] `rawName`.
     * A subclass overrides this to flip a toggle only for its own tests, without changing the shared base
     * defaults (which would leak into every other test). Merged between the base map and the launch-time
     * overrides, so a launch arg still wins.
     */
    protected open val featureToggleOverrides: Map<String, Boolean> = emptyMap()

    private fun applicationInjectionRule(): ApplicationInjectionExecutionRule {
        // Toggle states can be set from code here — base defaults for the UI-test build. Launch-time
        // overrides (the `feature_toggles` GitHub Actions input / Allure TestOps launch parameter, delivered
        // via the `featureToggles` instrumentation arg) merge on top and win. Keys must be current
        // FeatureToggles rawNames; stale keys match nothing and are logged as ignored.
        // The auto-opened shtorka covers the Main token list, so taps land on its blocks (e.g. Referral)
        val baseToggles = mapOf(FeatureToggles.TWI_1961_SHTORKA_AUTO_OPEN_ENABLED.rawName to false)
        // Overrides supplied at launch time (GitHub Actions `feature_toggles` input / Allure TestOps launch
        // parameter, delivered via the `featureToggles` instrumentation arg) win over the base map. Empty
        // when nothing was passed, so the default behaviour is unchanged.
        val launchOverrides = FeatureToggleArgs.fromInstrumentation()

        // Lazy: featureToggleOverrides is a subclass property, initialized after this rule is constructed.
        return ApplicationInjectionExecutionRule(
            toggleStates = { baseToggles + featureToggleOverrides + launchOverrides },
        )
    }

    private companion object {
        const val WIREMOCK_BASE_URL_ARG = "wiremockBaseUrl"
        const val SEMANTIC_TREE_PRINT_TIMEOUT_MS = 5_000L
    }
}