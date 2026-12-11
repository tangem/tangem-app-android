package com.tangem.core.analytics.models

/**
 * Marker for analytics events sent at most once per sign-in session. A session starts on app start and when the user
 * leaves the lock screen, ends when the lock screen is shown, and is shared by all wallets. Events sent while the lock
 * screen is up are dropped. Unlike [OneTimePerSessionEvent], whose state lives until the process dies, the event is
 * sent again in the next session.
 *
 * This is not an Amplitude session: staying in the background does not end it. If no wallet can be locked (none has
 * an access code or biometrics), the session lasts until the app is closed.
 *
 * Events with the same [oneTimeEventId] share one slot per session.
 */
interface OncePerSignInSessionEvent {
    val oneTimeEventId: String
}