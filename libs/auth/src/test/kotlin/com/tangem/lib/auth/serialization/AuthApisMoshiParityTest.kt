@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.lib.auth.serialization

import com.google.common.truth.Truth.assertThat
import com.tangem.lib.auth.api.models.request.DeviceMetadata
import com.tangem.lib.auth.api.models.request.WalletRegistrationRequest
import com.tangem.lib.auth.api.models.request.WalletUnregisterRequest
import com.tangem.lib.auth.api.models.response.TokenApiResponse
import com.tangem.lib.auth.social.internal.RecoveryPublicKeyApiResponse
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.assertDecodesLikeMoshi
import com.tangem.test.core.network.assertEncodesLikeMoshi
import com.tangem.test.core.network.assertWireNamesLikeMoshi
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.reflect.KClass

internal class AuthApisMoshiParityTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WireNames {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN Auth API WHEN compare property and enum names THEN kotlinx uses the Moshi ones`(api: KClass<*>) {
            assertWireNamesLikeMoshi(api)
        }

        private fun provideTestModels(): List<KClass<*>> = AUTH_APIS
    }

    @Nested
    inner class Tokens {

        @Test
        fun `GIVEN token response WHEN decode THEN kotlinx reads it as Moshi does`() {
            assertDecodesLikeMoshi<TokenApiResponse>(
                payload = """
                    {"accessToken":"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.device-access-token",
                    "accessTokenExpiresAt":"2026-04-21T15:30:00Z","refreshToken":"rt_8f4b0d93f2f44b6aa12f",
                    "refreshTokenExpiresAt":"2026-05-21T15:00:00Z","walletIds":["wallet_001","wallet_002"]}
                """.trimIndent(),
            )
        }

        @Test
        fun `GIVEN token response without a refresh token WHEN decode THEN kotlinx reads it as null as Moshi does`() {
            // Act
            val actual = assertDecodesLikeMoshi<TokenApiResponse>(
                payload = """
                    {"accessToken":"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.device-access-token",
                    "accessTokenExpiresAt":"2026-04-21T15:30:00Z","walletIds":[]}
                """.trimIndent(),
            )

            // Assert
            assertThat(actual.refreshToken).isNull()
        }
    }

    @Nested
    inner class Wallets {

        @Test
        fun `GIVEN mobile wallet registration WHEN encode THEN kotlinx leaves out the card fields as Moshi does`() {
            assertEncodesLikeMoshi(
                WalletRegistrationRequest(
                    nonce = "nonce",
                    walletId = "wallet_001",
                    walletSignature = "c2lnbmF0dXJl",
                    walletSignatureSalt = "c2FsdA==",
                    cardSignature = null,
                    cardSignatureSalt = null,
                    walletStatus = null,
                    attestationToken = null,
                    metadata = DeviceMetadata(
                        deviceModel = "Pixel 8",
                        os = "android",
                        osVersion = "15",
                        appVersion = "6.12.0-debug",
                        userAgent = "Tangem/6.12.0-debug (Pixel 8; Android 15)",
                        locale = "en",
                        timezone = "Europe/Berlin",
                    ),
                ),
            )
        }

        @Test
        fun `GIVEN unregister without erasing data WHEN encode THEN kotlinx leaves out the flag as Moshi does`() {
            assertEncodesLikeMoshi(WalletUnregisterRequest(walletId = "wallet_001"))
        }

        @Test
        fun `GIVEN unregister erasing data WHEN encode THEN kotlinx writes the flag as Moshi does`() {
            assertEncodesLikeMoshi(WalletUnregisterRequest(walletId = "wallet_001", shouldDeleteSocialRecovery = true))
        }
    }

    @Nested
    inner class SocialRecovery {

        @Test
        fun `GIVEN recovery public key JWK WHEN decode THEN kotlinx reads it as Moshi does`() {
            assertDecodesLikeMoshi<RecoveryPublicKeyApiResponse>(
                payload = """
                    {"kty":"RSA","n":"sXchDaQebHnPiGvyDOAT4saGEUetSyo9MKLOoWFsueri23bOdgWp4Dy1Wl","e":"AQAB",
                    "alg":"RSA-OAEP-256","kid":"recovery-key-1","use":"enc","key_ops":["encrypt"]}
                """.trimIndent(),
            )
        }
    }
}