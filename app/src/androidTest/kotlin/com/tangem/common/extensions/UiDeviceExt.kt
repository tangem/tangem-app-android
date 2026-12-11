package com.tangem.common.extensions

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_SHORT
import java.util.regex.Pattern


fun BaseTestCase.swipeVertical(
    direction: SwipeDirection,
    startHeightRatio: Float = if (direction == SwipeDirection.UP) 0.8f else 0.03f,
    endHeightRatio: Float = if (direction == SwipeDirection.UP) 0.03f else 0.8f,
    steps: Int = 15,
) {
    device.uiDevice.swipe(
        device.uiDevice.displayWidth / 2,
        (device.uiDevice.displayHeight * startHeightRatio).toInt(),
        device.uiDevice.displayWidth / 2,
        (device.uiDevice.displayHeight * endHeightRatio).toInt(),
        steps
    )
}

fun BaseTestCase.pullToRefresh(steps: Int = 1000) {
    swipeVertical(
        direction = SwipeDirection.DOWN,
        startHeightRatio = 0.2f,
        endHeightRatio = 0.8f,
        steps = steps
    )
}

// The launcher differs per system image (AOSP launcher3, Pixel launcher), only the resource name is shared
private val RECENTS_SNAPSHOT_RESOURCE = Pattern.compile(".*:id/snapshot")

fun BaseTestCase.openTheAppFromRecents() {
    val appPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
    device.uiDevice.waitForIdle()

    device.uiDevice.pressRecentApps()
    device.uiDevice.waitForIdle()

    val snapshot = device.uiDevice.wait(Until.findObject(By.res(RECENTS_SNAPSHOT_RESOURCE)), 5_000)
    if (snapshot != null) {
        snapshot.click()
        device.uiDevice.wait(Until.hasObject(By.pkg(appPackage).depth(0)), 3_000)
    } else {
        // Recents layout is unknown: a blind tap would land on the Main token list and open a token
        bringAppToForeground(appPackage)
    }
}

fun BaseTestCase.clickNearScreenBottom() {
    device.uiDevice.click(device.uiDevice.displayWidth / 2, (device.uiDevice.displayHeight * 0.9f).toInt())
}

fun BaseTestCase.collapseAppByHomeButton() {
    device.uiDevice.pressHome()
    device.uiDevice.wait(
        Until.hasObject(By.pkg(device.uiDevice.launcherPackageName)),
        3_000
    )
}

fun BaseTestCase.disableWiFi() {
    device.uiDevice.executeShellCommand("svc wifi disable")
}

fun BaseTestCase.disableMobileData() {
    device.uiDevice.executeShellCommand("svc data disable")
}

fun BaseTestCase.enableWiFi() {
    device.uiDevice.executeShellCommand("svc wifi enable")
}

fun BaseTestCase.enableMobileData() {
    device.uiDevice.executeShellCommand("svc data enable")
}

fun BaseTestCase.stopApp(packageName: String) {
    device.apps.kill(packageName)
}

fun BaseTestCase.launchApp(packageName: String) {
    device.apps.launch(packageName)
    device.apps.waitForAppLaunchAndReady(packageName = packageName)
}

/**
 * Resumes a backgrounded app preserving its navigation state. Unlike [openTheAppFromRecents] it taps
 * nothing (a blind tap can hit a bottom sheet's scrim), and unlike [launchApp] it sends no launcher
 * intent, so the task is not reset to its root activity.
 */
fun BaseTestCase.bringAppToForeground(packageName: String) {
    val component = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
        .getLaunchIntentForPackage(packageName)
        ?.component
        ?: error("No launch activity found for $packageName")
    device.uiDevice.executeShellCommand("am start -n ${component.packageName}/${component.className}")
    device.apps.waitForAppLaunchAndReady(packageName = packageName)
    waitForIdle()
}

fun BaseTestCase.restartApp(packageName: String) {
    device.uiDevice.pressHome()
    device.apps.kill(packageName)
    waitForIdle()
    device.apps.launch(packageName)
    device.apps.waitForAppLaunchAndReady(timeout = WAIT_UNTIL_TIMEOUT_LONG, packageName = packageName)
    waitForIdle()
}

fun BaseTestCase.clickOnSystemButton(buttonName: String) {
    device.uiDevice.wait(Until.hasObject(By.text(buttonName)), WAIT_UNTIL_TIMEOUT_SHORT)
    device.uiDevice.findObject(By.text(buttonName))?.click()
        ?: throw AssertionError("System '$buttonName' button not found")
}

enum class SwipeDirection {
    UP, DOWN
}