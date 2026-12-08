package com.tangem.features.polymarket.impl.fasttrading.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.model.PolymarketSessionSigner
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessment
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeySnapshot
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStage
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingActivateBannerUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyActionUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyRowUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyStatusUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingThisDeviceNoticeUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingUnknownSignerUM
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

internal class PolymarketFastTradingKeysUMConverterTest {

    private val converter = PolymarketFastTradingKeysUMConverter(
        thisDeviceName = THIS_DEVICE_NAME,
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
        locale = Locale.US,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class KeyStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN another device key WHEN convert THEN row shows the expected status`(model: StatusModel) {
            // Arrange
            val key = createKey(
                status = model.status,
                isEnabled = model.isEnabled,
                validUntil = model.validUntil,
                scopes = model.scopes,
            )
            val overview = createOverview(sessionKeys = listOf(key), missingOnExchange = model.missingOnExchange)

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            val expected = model.expected?.let { status ->
                FastTradingKeyRowUM(
                    id = OTHER_ADDRESS,
                    deviceName = stringReference(OTHER_DEVICE_NAME),
                    status = status,
                    isExpiringSoon = model.isExpiringSoon,
                    actions = if (model.offersRevoke) revokeOf(OTHER_ADDRESS) else persistentListOf(),
                )
            }
            assertThat(actual.otherDevices).containsExactlyElementsIn(listOfNotNull(expected))
        }

        private fun provideTestModels() = listOf(
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                expected = FastTradingKeyStatusUM.Active(until = "Feb 17, 2027"),
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = NOW.plus(Duration.ofDays(20)),
                expected = FastTradingKeyStatusUM.Active(until = "Nov 29, 2026"),
                isExpiringSoon = true,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = NOW.plus(Duration.ofDays(31)),
                expected = FastTradingKeyStatusUM.Active(until = "Dec 10, 2026"),
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                isEnabled = false,
                expected = FastTradingKeyStatusUM.Paused(activeUntil = "Feb 17, 2027"),
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                isEnabled = false,
                validUntil = NOW.plus(Duration.ofDays(20)),
                expected = FastTradingKeyStatusUM.Paused(activeUntil = "Nov 29, 2026"),
                isExpiringSoon = true,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = NOW.minus(Duration.ofDays(5)),
                expected = FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"),
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = null,
                expected = FastTradingKeyStatusUM.Expired(at = null),
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                missingOnExchange = setOf(OTHER_ADDRESS),
                expected = FastTradingKeyStatusUM.ReconnectNeeded,
                offersRevoke = true,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                scopes = listOf("CLOB", "ALL"),
                expected = FastTradingKeyStatusUM.ReconnectNeeded,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = NOW.plus(Duration.ofDays(20)),
                scopes = listOf("CLOB", "ALL"),
                expected = FastTradingKeyStatusUM.ReconnectNeeded,
                isExpiringSoon = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = NOW.plus(Duration.ofDays(20)),
                missingOnExchange = setOf(OTHER_ADDRESS),
                expected = FastTradingKeyStatusUM.ReconnectNeeded,
                isExpiringSoon = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                isEnabled = false,
                scopes = listOf("ALL"),
                expected = FastTradingKeyStatusUM.ReconnectNeeded,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.ACTIVE,
                validUntil = NOW.minus(Duration.ofDays(5)),
                scopes = listOf("ALL"),
                expected = FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"),
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.EXPIRED,
                validUntil = NOW.minus(Duration.ofDays(5)),
                expected = FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"),
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.PENDING,
                expected = FastTradingKeyStatusUM.Activating,
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.REVOKING,
                expected = FastTradingKeyStatusUM.Revoking,
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.FAILED,
                expected = FastTradingKeyStatusUM.ActivationFailed,
                offersRevoke = false,
            ),
            StatusModel(
                status = PolymarketSessionKeyStatus.UNKNOWN,
                expected = FastTradingKeyStatusUM.Unknown,
                offersRevoke = false,
            ),
            StatusModel(status = PolymarketSessionKeyStatus.REVOKED, expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RunningOperation {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an operation on another device key WHEN convert THEN row shows the operation`(
            model: OperationModel,
        ) {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(createKey()))
            val operation = createOperation(request = model.request, stage = model.stage, targetAddress = OTHER_ADDRESS)

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.otherDevices.single().status).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN this device activating before its key is listed WHEN convert THEN pending row is named after this device`() {
            // Arrange
            val overview = createOverview(sessionKeys = emptyList(), localKeyAddress = null)
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Activate,
                stage = PolymarketSessionKeyOperationStage.AUTHORIZING,
                targetAddress = null,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.thisDevice).containsExactly(
                FastTradingKeyRowUM(
                    id = "this_device_pending",
                    deviceName = stringReference(THIS_DEVICE_NAME),
                    status = FastTradingKeyStatusUM.Activating,
                    isExpiringSoon = false,
                    actions = persistentListOf(),
                ),
            )
        }

        @Test
        fun `GIVEN an activation signed at onboarding is being sent WHEN convert THEN this device shows activating`() {
            // Arrange
            val overview = createOverview(sessionKeys = emptyList(), localKeyAddress = OWN_ADDRESS)
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.ActivateSigned(
                    PolymarketSessionKeyAuthorization(
                        ownerAddress = "0x1111111111111111111111111111111111111111",
                        depositWalletAddress = "0x2222222222222222222222222222222222222222",
                        sessionKeyAddress = OWN_ADDRESS,
                        deviceId = "device",
                        deviceName = THIS_DEVICE_NAME,
                        validUntil = "1804982000",
                        nonce = "1",
                        deadline = "1789431140",
                        call = PolymarketApprovalCall(target = "0x22", value = "0", data = "0x"),
                        signature = "0xsig",
                    ),
                ),
                stage = PolymarketSessionKeyOperationStage.AUTHORIZING,
                targetAddress = OWN_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.Activating)
        }

        @Test
        fun `GIVEN extend after the old key is revoked WHEN convert THEN this device shows extending`() {
            // Arrange
            val ownKey = createKey(address = OWN_ADDRESS, status = PolymarketSessionKeyStatus.REVOKED)
            val overview = createOverview(sessionKeys = listOf(ownKey), localKeyAddress = OWN_ADDRESS)
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Extend,
                stage = PolymarketSessionKeyOperationStage.REVOKED,
                targetAddress = OWN_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.Extending)
            assertThat(actual.otherDevices).isEmpty()
        }

        @Test
        fun `GIVEN extend after the old key is revoked and reenable offered WHEN convert THEN no activate banner`() {
            // Arrange
            val ownKey = createKey(address = OWN_ADDRESS, status = PolymarketSessionKeyStatus.REVOKED)
            val overview = createOverview(
                sessionKeys = listOf(ownKey),
                localKeyAddress = OWN_ADDRESS,
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Extend,
                stage = PolymarketSessionKeyOperationStage.REVOKED,
                targetAddress = OWN_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.activateBanner).isNull()
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.Extending)
        }

        @Test
        fun `GIVEN renewal of this device key while revoking WHEN convert THEN this device shows activating`() {
            // Arrange
            val ownKey = createKey(address = OWN_ADDRESS)
            val overview = createOverview(sessionKeys = listOf(ownKey), localKeyAddress = OWN_ADDRESS)
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Activate,
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                targetAddress = OWN_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.Activating)
        }

        private fun provideTestModels() = listOf(
            OperationModel(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                expected = FastTradingKeyStatusUM.Active(until = "Feb 17, 2027"),
            ),
            OperationModel(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                expected = FastTradingKeyStatusUM.Revoking,
            ),
            OperationModel(
                request = PolymarketSessionKeyOperationRequest.SetEnabled(OTHER_ADDRESS, isEnabled = false),
                stage = PolymarketSessionKeyOperationStage.TOGGLING,
                expected = FastTradingKeyStatusUM.Pausing,
            ),
            OperationModel(
                request = PolymarketSessionKeyOperationRequest.SetEnabled(OTHER_ADDRESS, isEnabled = true),
                stage = PolymarketSessionKeyOperationStage.TOGGLING,
                expected = FastTradingKeyStatusUM.Resuming,
            ),
            OperationModel(
                request = PolymarketSessionKeyOperationRequest.Activate,
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                expected = FastTradingKeyStatusUM.Revoking,
            ),
        )
    }

    @Nested
    inner class Sections {

        @Test
        fun `GIVEN this device key and others WHEN convert THEN this device is split from other devices`() {
            // Arrange
            val ownKey = createKey(address = OWN_ADDRESS, deviceName = null)
            val otherKey = createKey()
            val overview = createOverview(sessionKeys = listOf(otherKey, ownKey), localKeyAddress = OWN_ADDRESS)

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice).containsExactly(
                FastTradingKeyRowUM(
                    id = OWN_ADDRESS,
                    deviceName = resourceReference(R.string.prediction_session_key_unknown_device),
                    status = FastTradingKeyStatusUM.Active(until = "Feb 17, 2027"),
                    isExpiringSoon = false,
                    actions = revokeOf(
                        address = OWN_ADDRESS,
                        name = resourceReference(R.string.prediction_session_key_unknown_device),
                    ),
                ),
            )
            assertThat(actual.otherDevices.map { it.id }).containsExactly(OTHER_ADDRESS)
        }

        @Test
        fun `GIVEN no key on this device WHEN convert THEN this device section is empty`() {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(createKey()), localKeyAddress = null)

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice).isEmpty()
        }

        @Test
        fun `GIVEN foreign signers WHEN convert THEN they are listed as unknown signers`() {
            // Arrange
            val signer = PolymarketSessionSigner(address = FOREIGN_ADDRESS, scopes = listOf("CLOB"), validUntil = null)
            val overview = createOverview(sessionKeys = emptyList(), foreignSigners = listOf(signer))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.unknownSigners).containsExactly(
                FastTradingUnknownSignerUM(address = FOREIGN_ADDRESS, actions = signerRevokeOf(FOREIGN_ADDRESS)),
            )
        }

        @Test
        fun `GIVEN reconciliation unavailable WHEN convert THEN no unknown signers nor reconnect status`() {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(createKey()), isReconciled = false)

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.unknownSigners).isEmpty()
            assertThat(actual.otherDevices.single().status)
                .isEqualTo(FastTradingKeyStatusUM.Active(until = "Feb 17, 2027"))
        }
    }

    @Nested
    inner class Actions {

        @Test
        fun `GIVEN no running operation WHEN convert THEN actions are enabled`() {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(createKey()))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.areActionsEnabled).isTrue()
        }

        @Test
        fun `GIVEN an operation awaiting signature WHEN convert THEN actions are disabled but still offered`() {
            // Arrange
            val ownKey = createKey(address = OWN_ADDRESS)
            val signer = PolymarketSessionSigner(address = FOREIGN_ADDRESS, scopes = listOf("CLOB"), validUntil = null)
            val overview = createOverview(sessionKeys = listOf(ownKey, createKey()), foreignSigners = listOf(signer))
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                targetAddress = OTHER_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.areActionsEnabled).isFalse()
            assertThat(actual.thisDevice.single().actions).isEqualTo(revokeOf(OWN_ADDRESS))
            assertThat(actual.otherDevices.single().actions).isEqualTo(revokeOf(OTHER_ADDRESS))
            assertThat(actual.unknownSigners.single().actions).isEqualTo(signerRevokeOf(FOREIGN_ADDRESS))
        }

        @Test
        fun `GIVEN a submitted revocation WHEN convert THEN only the revoked row loses its actions`() {
            // Arrange
            val ownKey = createKey(address = OWN_ADDRESS)
            val overview = createOverview(sessionKeys = listOf(ownKey, createKey()))
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                targetAddress = OTHER_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.areActionsEnabled).isFalse()
            assertThat(actual.otherDevices.single().status).isEqualTo(FastTradingKeyStatusUM.Revoking)
            assertThat(actual.otherDevices.single().actions).isEmpty()
            assertThat(actual.thisDevice.single().actions).isEqualTo(revokeOf(OWN_ADDRESS))
            assertThat(actual.isRevokeEnabled).isFalse()
        }

        @Test
        fun `GIVEN no key settles and no running operation WHEN convert THEN revoke is enabled`() {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(createKey(address = OWN_ADDRESS), createKey()))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isRevokeEnabled).isTrue()
        }

        @ParameterizedTest
        @EnumSource(value = PolymarketSessionKeyStatus::class, names = ["PENDING", "REVOKING"])
        fun `GIVEN a key of another device settles WHEN convert THEN only revoke is disabled`(
            status: PolymarketSessionKeyStatus,
        ) {
            // Arrange
            val settlingKey = createKey(address = FOREIGN_ADDRESS, status = status)
            val overview = createOverview(sessionKeys = listOf(createKey(address = OWN_ADDRESS), createKey(), settlingKey))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isRevokeEnabled).isFalse()
            assertThat(actual.areActionsEnabled).isTrue()
            assertThat(actual.thisDevice.single().actions).isEqualTo(revokeOf(OWN_ADDRESS))
            assertThat(actual.otherDevices.first().actions).isEqualTo(revokeOf(OTHER_ADDRESS))
        }

        @Test
        fun `GIVEN this device key revokes WHEN convert THEN revoke is disabled`() {
            // Arrange
            val ownRevoking = createKey(address = OWN_ADDRESS, status = PolymarketSessionKeyStatus.REVOKING)
            val overview = createOverview(sessionKeys = listOf(ownRevoking, createKey()))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isRevokeEnabled).isFalse()
            assertThat(actual.areActionsEnabled).isTrue()
        }

        @Test
        fun `GIVEN a key pending longer than the settling window WHEN convert THEN revoke is enabled`() {
            // Arrange
            val stalePending = createKey(
                address = FOREIGN_ADDRESS,
                status = PolymarketSessionKeyStatus.PENDING,
                createdAt = NOW.minus(Duration.ofMinutes(11)),
            )
            val overview = createOverview(sessionKeys = listOf(createKey(), stalePending))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isRevokeEnabled).isTrue()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ThisDevice {

        @ParameterizedTest
        @MethodSource("provideStateModels")
        fun `GIVEN this device state WHEN convert THEN banner and rows follow it`(model: ThisDeviceModel) {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(OWN_KEY, PREVIOUS_KEY, createKey()),
                listedSigners = if (model.isOwnListed) setOf(OWN_ADDRESS) else emptySet(),
                deviceState = model.deviceState,
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.activateBanner).isEqualTo(model.expectedBanner)
            assertThat(actual.thisDevice.map { it.id }).containsExactly(OWN_ADDRESS)
            assertThat(actual.otherDevices.map { it.id }).containsExactly(PREVIOUS_ADDRESS, OTHER_ADDRESS)
        }

        @ParameterizedTest
        @MethodSource("provideOperationModels")
        fun `GIVEN activation offered and an operation WHEN convert THEN banner and row follow the operation`(
            model: BannerOperationModel,
        ) {
            // Arrange
            val overview = createOverview(sessionKeys = emptyList(), localKeyAddress = null)
            val operation = createOperation(request = model.request, stage = model.stage, targetAddress = null)

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.activateBanner).isEqualTo(model.expectedBanner)
            assertThat(actual.thisDevice.map { it.status }).containsExactlyElementsIn(listOfNotNull(model.expectedRow))
            assertThat(actual.areActionsEnabled).isFalse()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN this device keys and an operation WHEN convert THEN sections follow them`(model: ScenarioModel) {
            // Arrange
            val overview = createOverview(
                sessionKeys = model.sessionKeys,
                localKeyAddress = model.localKeyAddress,
                listedSigners = model.listedSigners,
                isReconciled = model.isReconciled,
                deviceState = model.deviceState,
            )

            // Act
            val actual = converter.convert(overview, model.operation)

            // Assert
            assertThat(actual.activateBanner).isEqualTo(model.expectedBanner)
            assertThat(actual.thisDevice.map { it.id to it.status })
                .containsExactlyElementsIn(model.expectedThisDevice)
                .inOrder()
            assertThat(actual.otherDevices.map { it.id }).containsExactlyElementsIn(model.expectedOtherDevices)
        }

        @Test
        fun `GIVEN this device failed key the exchange lists WHEN convert THEN its row offers revoke`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(OWN_FAILED_KEY),
                foreignSigners = foreignSignersOf(listOf(OWN_FAILED_KEY), listedSigners = setOf(OWN_ADDRESS)),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.RepairByRenewal(OWN_FAILED_KEY),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.activateBanner).isEqualTo(IDLE_BANNER)
            assertThat(actual.isUnknownSignersWarningShown).isFalse()
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.ActivationFailed)
            assertThat(actual.thisDevice.single().actions).containsExactly(OWN_REVOKE)
            assertThat(actual.otherDevices).isEmpty()
        }

        @Test
        fun `GIVEN this device failed key the exchange does not list WHEN convert THEN only the banner is shown`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(OWN_FAILED_KEY),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_FAILED_KEY),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.activateBanner).isEqualTo(IDLE_BANNER)
            assertThat(actual.thisDevice).isEmpty()
            assertThat(actual.otherDevices).isEmpty()
        }

        @Test
        fun `GIVEN this device revoked key the exchange still lists WHEN convert THEN it is an unknown signer`() {
            // Arrange
            val ownKey = ownKey(status = PolymarketSessionKeyStatus.REVOKED, validUntil = DEFAULT_VALID_UNTIL)
            val overview = createOverview(
                sessionKeys = listOf(ownKey),
                foreignSigners = foreignSignersOf(listOf(ownKey), listedSigners = setOf(OWN_ADDRESS)),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isUnknownSignersWarningShown).isTrue()
            assertThat(actual.unknownSigners.map { it.address to it.actions })
                .containsExactly(OWN_ADDRESS to signerRevokeOf(OWN_ADDRESS))
            assertThat(actual.thisDevice).isEmpty()
        }

        @Test
        fun `GIVEN this device expired key the exchange still lists WHEN convert THEN it is offered for reactivation`() {
            // Arrange
            val ownKey = ownKey(status = PolymarketSessionKeyStatus.EXPIRED, validUntil = NOW.minus(Duration.ofDays(5)))
            val overview = createOverview(
                sessionKeys = listOf(ownKey),
                foreignSigners = foreignSignersOf(listOf(ownKey), listedSigners = setOf(OWN_ADDRESS)),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(overview.assessment.reconciliation)
                .isInstanceOf(PolymarketSessionKeyReconciliation.Checked::class.java)
            assertThat(actual.isUnknownSignersWarningShown).isFalse()
            assertThat(actual.unknownSigners).isEmpty()
            assertThat(actual.activateBanner).isNull()
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"))
            assertThat(actual.thisDevice.single().actions).containsExactly(FastTradingKeyActionUM.Reactivate)
        }

        @Test
        fun `GIVEN several records of one address WHEN convert THEN each list has one row per address`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(
                    OWN_FAILED_KEY.copy(createdAt = NOW.minus(Duration.ofDays(1))),
                    OWN_PENDING_KEY,
                    createKey(createdAt = NOW.minus(Duration.ofDays(2))),
                    createKey(status = PolymarketSessionKeyStatus.PENDING),
                ),
                deviceState = PolymarketSessionKeyDeviceState.Enabling(OWN_PENDING_KEY),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice.map { it.id to it.status })
                .containsExactly(OWN_ADDRESS to FastTradingKeyStatusUM.Activating)
            assertThat(actual.otherDevices.map { it.id to it.status })
                .containsExactly(OTHER_ADDRESS to FastTradingKeyStatusUM.Activating)
        }

        @Test
        fun `GIVEN replacement offered WHEN convert THEN previous key keeps its menu under other devices`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(PREVIOUS_KEY),
                localKeyAddress = null,
                deviceState = PolymarketSessionKeyDeviceState.Replace.ByRevocation(PREVIOUS_KEY),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.activateBanner).isEqualTo(IDLE_BANNER)
            assertThat(actual.thisDevice).isEmpty()
            assertThat(actual.otherDevices.single().actions).isEqualTo(revokeOf(PREVIOUS_ADDRESS, THIS_DEVICE))
        }

        private fun provideTestModels() = listOf(
            ScenarioModel(
                sessionKeys = listOf(createKey(address = OWN_ADDRESS, status = PolymarketSessionKeyStatus.REVOKED)),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_KEY),
                expectedBanner = IDLE_BANNER,
                expectedThisDevice = emptyList(),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_FAILED_KEY),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_FAILED_KEY),
                isReconciled = false,
                expectedBanner = null,
                expectedThisDevice = emptyList(),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_FAILED_KEY),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_FAILED_KEY),
                operation = activation(PolymarketSessionKeyOperationStage.AUTHORIZING, target = OWN_ADDRESS),
                expectedBanner = null,
                expectedThisDevice = listOf(PENDING_ROW_ID to FastTradingKeyStatusUM.Activating),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_FAILED_KEY),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.RepairByRenewal(OWN_FAILED_KEY),
                operation = activation(PolymarketSessionKeyOperationStage.AUTHORIZING, target = OWN_ADDRESS),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to FastTradingKeyStatusUM.Activating),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_PENDING_KEY, createKey()),
                deviceState = PolymarketSessionKeyDeviceState.Enabling(OWN_PENDING_KEY),
                operation = activation(PolymarketSessionKeyOperationStage.CHECKING_READINESS, target = OWN_ADDRESS),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to FastTradingKeyStatusUM.Activating),
                expectedOtherDevices = listOf(OTHER_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_PENDING_KEY),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_PENDING_KEY),
                operation = activation(PolymarketSessionKeyOperationStage.AUTHORIZING, target = PREVIOUS_ADDRESS),
                expectedBanner = null,
                expectedThisDevice = listOf(
                    PENDING_ROW_ID to FastTradingKeyStatusUM.Activating,
                    OWN_ADDRESS to FastTradingKeyStatusUM.Activating,
                ),
            ),
            ScenarioModel(
                sessionKeys = listOf(PREVIOUS_KEY),
                localKeyAddress = null,
                deviceState = PolymarketSessionKeyDeviceState.Replace.ByRevocation(PREVIOUS_KEY),
                operation = activation(PolymarketSessionKeyOperationStage.REVOKING, target = PREVIOUS_ADDRESS),
                expectedBanner = null,
                expectedThisDevice = listOf(PENDING_ROW_ID to FastTradingKeyStatusUM.Activating),
                expectedOtherDevices = listOf(PREVIOUS_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_PENDING_KEY, PREVIOUS_KEY, createKey()),
                deviceState = PolymarketSessionKeyDeviceState.Enabling(OWN_PENDING_KEY),
                operation = activation(PolymarketSessionKeyOperationStage.AUTHORIZING, target = OWN_ADDRESS),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to FastTradingKeyStatusUM.Activating),
                expectedOtherDevices = listOf(PREVIOUS_ADDRESS, OTHER_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(
                    OWN_FAILED_KEY.copy(createdAt = NOW.minus(Duration.ofDays(1))),
                    OWN_PENDING_KEY,
                    createKey(status = PolymarketSessionKeyStatus.EXPIRED, createdAt = NOW.minus(Duration.ofDays(1))),
                    createKey(),
                ),
                deviceState = PolymarketSessionKeyDeviceState.Enabling(OWN_PENDING_KEY),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to FastTradingKeyStatusUM.Activating),
                expectedOtherDevices = listOf(OTHER_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_KEY, OLD_EXPIRED_KEY, OLD_FAILED_KEY),
                deviceState = PolymarketSessionKeyDeviceState.Active(OWN_KEY, isRenewDue = false),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to OWN_ACTIVE),
                expectedOtherDevices = listOf(PREVIOUS_ADDRESS, FOREIGN_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_KEY, OLD_LAPSED_KEY),
                listedSigners = setOf(PREVIOUS_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Active(OWN_KEY, isRenewDue = false),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to OWN_ACTIVE),
                expectedOtherDevices = listOf(PREVIOUS_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_KEY, PREVIOUS_KEY),
                deviceState = PolymarketSessionKeyDeviceState.Active(OWN_KEY, isRenewDue = false),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to OWN_ACTIVE),
                expectedOtherDevices = listOf(PREVIOUS_ADDRESS),
            ),
            ScenarioModel(
                sessionKeys = listOf(OWN_KEY),
                deviceState = PolymarketSessionKeyDeviceState.Active(OWN_KEY, isRenewDue = true),
                operation = createOperation(
                    request = PolymarketSessionKeyOperationRequest.Extend,
                    stage = PolymarketSessionKeyOperationStage.REVOKING,
                    targetAddress = OWN_ADDRESS.uppercase(),
                ),
                expectedBanner = null,
                expectedThisDevice = listOf(OWN_ADDRESS to FastTradingKeyStatusUM.Extending),
            ),
        )

        private fun provideStateModels() = listOf(
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_KEY),
                isOwnListed = false,
                expectedBanner = IDLE_BANNER,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_KEY),
                isOwnListed = true,
                expectedBanner = IDLE_BANNER,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.RepairByRenewal(OWN_KEY),
                isOwnListed = false,
                expectedBanner = IDLE_BANNER,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.RepairByRenewal(OWN_KEY),
                isOwnListed = true,
                expectedBanner = IDLE_BANNER,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Replace.ByRevocation(PREVIOUS_KEY),
                isOwnListed = false,
                expectedBanner = IDLE_BANNER,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Replace.ByOverwrite(PREVIOUS_KEY),
                isOwnListed = true,
                expectedBanner = IDLE_BANNER,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Enabling(OWN_KEY),
                isOwnListed = false,
                expectedBanner = null,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Revoking(OWN_KEY),
                isOwnListed = false,
                expectedBanner = null,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Active(OWN_KEY, isRenewDue = false),
                isOwnListed = false,
                expectedBanner = null,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.Disabled(OWN_KEY, isRenewDue = false),
                isOwnListed = false,
                expectedBanner = null,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.RenewalRequired(OWN_KEY),
                isOwnListed = false,
                expectedBanner = null,
            ),
            ThisDeviceModel(
                deviceState = PolymarketSessionKeyDeviceState.WaitingForPrevious(PREVIOUS_KEY),
                isOwnListed = false,
                expectedBanner = null,
            ),
        )

        private fun provideOperationModels() = listOf(
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Activate,
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                expectedBanner = LOADING_BANNER,
                expectedRow = null,
            ),
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Reactivate,
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                expectedBanner = null,
                expectedRow = null,
            ),
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Activate,
                stage = PolymarketSessionKeyOperationStage.AUTHORIZING,
                expectedBanner = null,
                expectedRow = FastTradingKeyStatusUM.Activating,
            ),
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Reactivate,
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                expectedBanner = null,
                expectedRow = FastTradingKeyStatusUM.Activating,
            ),
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                expectedBanner = DISABLED_BANNER,
                expectedRow = null,
            ),
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                expectedBanner = DISABLED_BANNER,
                expectedRow = null,
            ),
            BannerOperationModel(
                request = PolymarketSessionKeyOperationRequest.Extend,
                stage = PolymarketSessionKeyOperationStage.REVOKED,
                expectedBanner = null,
                expectedRow = FastTradingKeyStatusUM.Extending,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ThisDeviceActions {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN this device key state WHEN convert THEN its row offers the expected actions`(model: OwnActionsModel) {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(model.key),
                missingOnExchange = model.missingOnExchange,
                foreignSigners = foreignSignersOf(listOf(model.key), model.listedSigners),
                listedSigners = model.listedSigners,
                deviceState = model.deviceState(model.key),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            val expectedRows = model.expectedStatus?.let { status ->
                listOf(
                    FastTradingKeyRowUM(
                        id = OWN_ADDRESS,
                        deviceName = THIS_DEVICE,
                        status = status,
                        isExpiringSoon = model.isExpiringSoon,
                        actions = persistentListOf<FastTradingKeyActionUM>().addAll(model.expectedActions),
                    ),
                )
            }.orEmpty()
            assertThat(actual.thisDevice).containsExactlyElementsIn(expectedRows)
            assertThat(actual.activateBanner).isEqualTo(model.expectedBanner)
            assertThat(actual.otherDevices).isEmpty()
            assertThat(actual.isUnknownSignersWarningShown).isFalse()
            assertThat(actual.unknownSigners).isEmpty()
        }

        @ParameterizedTest
        @MethodSource("provideRunningModels")
        fun `GIVEN an extension or reactivation of this device key WHEN convert THEN its row shows it without actions`(
            model: OwnRunningModel,
        ) {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(model.key), deviceState = model.deviceState)
            val operation = createOperation(request = model.request, stage = model.stage, targetAddress = OWN_ADDRESS)

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.thisDevice).containsExactly(
                FastTradingKeyRowUM(
                    id = OWN_ADDRESS,
                    deviceName = THIS_DEVICE,
                    status = model.expectedStatus,
                    isExpiringSoon = model.key.validUntil?.isAfter(NOW) == true,
                    actions = persistentListOf(),
                ),
            )
            assertThat(actual.activateBanner).isNull()
            assertThat(actual.areActionsEnabled).isFalse()
        }

        private fun provideTestModels() = listOf(
            OwnActionsModel(
                key = ownKey(validUntil = DEFAULT_VALID_UNTIL),
                expectedStatus = OWN_ACTIVE,
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(30))),
                deviceState = { PolymarketSessionKeyDeviceState.Active(it, isRenewDue = true) },
                expectedStatus = FastTradingKeyStatusUM.Active(until = "Dec 9, 2026"),
                isExpiringSoon = true,
                expectedActions = listOf(FastTradingKeyActionUM.Extend, OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(29)), renewAfter = NOW.minus(Duration.ofDays(1))),
                expectedStatus = FastTradingKeyStatusUM.Active(until = "Dec 8, 2026"),
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.minus(Duration.ofMinutes(1))),
                deviceState = { PolymarketSessionKeyDeviceState.Active(it, isRenewDue = true) },
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.Expired(at = "Nov 8, 2026"),
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(29)), renewAfter = NOW.plus(Duration.ofDays(26))),
                expectedStatus = FastTradingKeyStatusUM.Active(until = "Dec 8, 2026"),
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(29)), renewAfter = NOW),
                deviceState = { PolymarketSessionKeyDeviceState.Active(it, isRenewDue = true) },
                expectedStatus = FastTradingKeyStatusUM.Active(until = "Dec 8, 2026"),
                isExpiringSoon = true,
                expectedActions = listOf(FastTradingKeyActionUM.Extend, OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(30)).plusSeconds(1)),
                expectedStatus = FastTradingKeyStatusUM.Active(until = "Dec 9, 2026"),
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(20)), isEnabled = false),
                deviceState = { PolymarketSessionKeyDeviceState.Disabled(it, isRenewDue = true) },
                expectedStatus = FastTradingKeyStatusUM.Paused(activeUntil = "Nov 29, 2026"),
                isExpiringSoon = true,
                expectedActions = listOf(FastTradingKeyActionUM.Extend, OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofMinutes(5)), renewAfter = NOW.plus(Duration.ofDays(1))),
                deviceState = { PolymarketSessionKeyDeviceState.RenewalRequired(it) },
                expectedStatus = FastTradingKeyStatusUM.Active(until = "Nov 9, 2026"),
                isExpiringSoon = true,
                expectedActions = listOf(FastTradingKeyActionUM.Extend, OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(status = PolymarketSessionKeyStatus.EXPIRED, validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"),
                expectedActions = listOf(FastTradingKeyActionUM.Reactivate),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                expectedStatus = FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"),
                expectedActions = listOf(FastTradingKeyActionUM.Reactivate),
            ),
            OwnActionsModel(
                key = ownKey(status = PolymarketSessionKeyStatus.EXPIRED, validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = { PolymarketSessionKeyDeviceState.Replace.ByRevocation(PREVIOUS_KEY) },
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.Expired(at = "Nov 4, 2026"),
                expectedActions = listOf(OWN_REVOKE),
                expectedBanner = IDLE_BANNER,
            ),
            OwnActionsModel(
                key = ownKey(status = PolymarketSessionKeyStatus.EXPIRED, validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = { PolymarketSessionKeyDeviceState.Replace.ByRevocation(PREVIOUS_KEY) },
                expectedStatus = null,
                expectedBanner = IDLE_BANNER,
            ),
            OwnActionsModel(
                key = ownKey(validUntil = DEFAULT_VALID_UNTIL),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                missingOnExchange = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.ReconnectNeeded,
                expectedActions = listOf(FastTradingKeyActionUM.Reactivate),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(20))),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                missingOnExchange = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.ReconnectNeeded,
                isExpiringSoon = false,
                expectedActions = listOf(FastTradingKeyActionUM.Reactivate),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = DEFAULT_VALID_UNTIL),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                missingOnExchange = setOf(OWN_ADDRESS),
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.ReconnectNeeded,
                expectedActions = listOf(FastTradingKeyActionUM.Reactivate, OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = DEFAULT_VALID_UNTIL).copy(scopes = listOf("CLOB", "ALL")),
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.ReconnectNeeded,
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = DEFAULT_VALID_UNTIL).copy(scopes = listOf("CLOB", "ALL")),
                expectedStatus = FastTradingKeyStatusUM.ReconnectNeeded,
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(20))).copy(scopes = listOf("CLOB", "ALL")),
                deviceState = { PolymarketSessionKeyDeviceState.Active(it, isRenewDue = true) },
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.ReconnectNeeded,
                isExpiringSoon = false,
                expectedActions = listOf(OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(status = PolymarketSessionKeyStatus.UNKNOWN, validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                listedSigners = setOf(OWN_ADDRESS),
                expectedStatus = FastTradingKeyStatusUM.Unknown,
                expectedActions = listOf(FastTradingKeyActionUM.Reactivate, OWN_REVOKE),
            ),
            OwnActionsModel(
                key = ownKey(status = PolymarketSessionKeyStatus.FAILED, validUntil = DEFAULT_VALID_UNTIL),
                deviceState = { PolymarketSessionKeyDeviceState.Reenable(it) },
                expectedStatus = null,
                expectedBanner = IDLE_BANNER,
            ),
        )

        private fun provideRunningModels() = listOf(
            OwnRunningModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofDays(20))),
                deviceState = PolymarketSessionKeyDeviceState.Active(OWN_KEY, isRenewDue = true),
                request = PolymarketSessionKeyOperationRequest.Extend,
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                expectedStatus = FastTradingKeyStatusUM.Extending,
            ),
            OwnRunningModel(
                key = ownKey(validUntil = NOW.plus(Duration.ofMinutes(5))),
                deviceState = PolymarketSessionKeyDeviceState.RenewalRequired(OWN_KEY),
                request = PolymarketSessionKeyOperationRequest.Extend,
                stage = PolymarketSessionKeyOperationStage.AUTHORIZING,
                expectedStatus = FastTradingKeyStatusUM.Extending,
            ),
            OwnRunningModel(
                key = ownKey(validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_KEY),
                request = PolymarketSessionKeyOperationRequest.Reactivate,
                stage = PolymarketSessionKeyOperationStage.SIGNING,
                expectedStatus = FastTradingKeyStatusUM.Activating,
            ),
            OwnRunningModel(
                key = ownKey(validUntil = NOW.minus(Duration.ofDays(5))),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_KEY),
                request = PolymarketSessionKeyOperationRequest.Reactivate,
                stage = PolymarketSessionKeyOperationStage.AUTHORIZING,
                expectedStatus = FastTradingKeyStatusUM.Activating,
            ),
        )
    }

    @Nested
    inner class ThisDeviceNotice {

        @Test
        fun `GIVEN signers unreadable and a previous key to replace WHEN convert THEN status unavailable is shown`() {
            // Arrange
            val previous = createKey(address = PREVIOUS_ADDRESS, deviceId = THIS_DEVICE_ID)
            val overview = createOverview(
                sessionKeys = listOf(previous),
                localKeyAddress = null,
                isReconciled = false,
                deviceState = PolymarketSessionKeyDeviceState.Replace.ByRevocation(previous),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.StatusUnavailable)
            assertThat(actual.activateBanner).isNull()
            assertThat(actual.thisDevice).isEmpty()
        }

        @Test
        fun `GIVEN signers unreadable and this device key failed WHEN convert THEN status unavailable is shown`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(OWN_FAILED_KEY),
                isReconciled = false,
                deviceState = PolymarketSessionKeyDeviceState.Reenable(OWN_FAILED_KEY),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.StatusUnavailable)
            assertThat(actual.activateBanner).isNull()
        }

        @Test
        fun `GIVEN signers unreadable and an operation runs WHEN convert THEN status unavailable is not shown`() {
            // Arrange
            val previous = createKey(address = PREVIOUS_ADDRESS, deviceId = THIS_DEVICE_ID)
            val overview = createOverview(
                sessionKeys = listOf(previous),
                localKeyAddress = null,
                isReconciled = false,
                deviceState = PolymarketSessionKeyDeviceState.Replace.ByRevocation(previous),
            )
            val operation = activation(PolymarketSessionKeyOperationStage.SIGNING, target = OWN_ADDRESS)

            // Act
            val actual = converter.convert(overview, operation = operation)

            // Assert
            val signingBanner = FastTradingActivateBannerUM(isLoading = true, isEnabled = false)
            assertThat(actual.thisDeviceNotice).isNull()
            assertThat(actual.activateBanner).isEqualTo(signingBanner)
        }

        @Test
        fun `GIVEN signers unreadable and an expired key to reenable WHEN convert THEN activation is offered`() {
            // Arrange
            val expired = createKey(address = OWN_ADDRESS, status = PolymarketSessionKeyStatus.EXPIRED)
            val overview = createOverview(
                sessionKeys = listOf(expired),
                isReconciled = false,
                deviceState = PolymarketSessionKeyDeviceState.Reenable(expired),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isNull()
            assertThat(actual.thisDevice.single().actions).contains(FastTradingKeyActionUM.Reactivate)
        }

        @Test
        fun `GIVEN activation offered while another key is pending WHEN convert THEN change in progress replaces it`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(createKey(status = PolymarketSessionKeyStatus.PENDING)),
                localKeyAddress = null,
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.ChangeInProgress)
            assertThat(actual.activateBanner).isNull()
        }

        @Test
        fun `GIVEN activation offered while another key revokes WHEN convert THEN revocation pending replaces it`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(createKey(status = PolymarketSessionKeyStatus.REVOKING)),
                localKeyAddress = null,
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.RevocationPending)
            assertThat(actual.activateBanner).isNull()
        }

        @Test
        fun `GIVEN this device waits for its previous key to revoke WHEN convert THEN revocation pending is shown`() {
            // Arrange
            val previous = createKey(
                address = PREVIOUS_ADDRESS,
                status = PolymarketSessionKeyStatus.REVOKING,
                deviceId = THIS_DEVICE_ID,
            )
            val overview = createOverview(
                sessionKeys = listOf(previous),
                localKeyAddress = null,
                deviceState = PolymarketSessionKeyDeviceState.WaitingForPrevious(previous),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.RevocationPending)
        }

        @Test
        fun `GIVEN this device key to reactivate while another key is pending WHEN convert THEN reactivate is not offered`() {
            // Arrange
            val expired = createKey(address = OWN_ADDRESS, status = PolymarketSessionKeyStatus.EXPIRED)
            val overview = createOverview(
                sessionKeys = listOf(expired, createKey(status = PolymarketSessionKeyStatus.PENDING)),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(expired),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice.flatMap { it.actions }).doesNotContain(FastTradingKeyActionUM.Reactivate)
            assertThat(actual.activateBanner).isNull()
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.ChangeInProgress)
        }

        @Test
        fun `GIVEN an operation runs and this device has nothing to show WHEN convert THEN the pending notice is shown`() {
            // Arrange
            val previous = createKey(
                address = PREVIOUS_ADDRESS,
                status = PolymarketSessionKeyStatus.REVOKING,
                deviceId = THIS_DEVICE_ID,
            )
            val overview = createOverview(
                sessionKeys = listOf(previous, createKey()),
                localKeyAddress = null,
                deviceState = PolymarketSessionKeyDeviceState.WaitingForPrevious(previous),
            )
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                targetAddress = OTHER_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation = operation)

            // Assert
            assertThat(actual.thisDevice).isEmpty()
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.RevocationPending)
        }

        @Test
        fun `GIVEN this device key is active while another key revokes WHEN convert THEN no notice is shown`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(
                    createKey(address = OWN_ADDRESS),
                    createKey(status = PolymarketSessionKeyStatus.REVOKING),
                ),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isNull()
            assertThat(actual.thisDevice).isNotEmpty()
        }

        @Test
        fun `GIVEN activation offered and the other key pending past its window WHEN convert THEN activation is offered`() {
            // Arrange
            val stalePending = createKey(
                status = PolymarketSessionKeyStatus.PENDING,
                createdAt = NOW.minus(Duration.ofMinutes(11)),
            )
            val overview = createOverview(sessionKeys = listOf(stalePending), localKeyAddress = null)

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDeviceNotice).isNull()
            assertThat(actual.activateBanner).isEqualTo(IDLE_BANNER)
        }

        @Test
        fun `GIVEN a pending and a revoking key in either order WHEN convert THEN revocation pending is shown`() {
            // Arrange
            val pending = createKey(status = PolymarketSessionKeyStatus.PENDING)
            val revoking = createKey(address = PREVIOUS_ADDRESS, status = PolymarketSessionKeyStatus.REVOKING)
            val pendingFirst = createOverview(sessionKeys = listOf(pending, revoking), localKeyAddress = null)
            val revokingFirst = createOverview(sessionKeys = listOf(revoking, pending), localKeyAddress = null)

            // Act
            val actualPendingFirst = converter.convert(pendingFirst, operation = null)
            val actualRevokingFirst = converter.convert(revokingFirst, operation = null)

            // Assert
            assertThat(actualPendingFirst.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.RevocationPending)
            assertThat(actualRevokingFirst.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.RevocationPending)
        }

        @Test
        fun `GIVEN own key to reconnect while another key pends WHEN convert THEN row and notice are shown`() {
            // Arrange
            val ownKey = ownKey(validUntil = DEFAULT_VALID_UNTIL)
            val overview = createOverview(
                sessionKeys = listOf(ownKey, createKey(status = PolymarketSessionKeyStatus.PENDING)),
                missingOnExchange = setOf(OWN_ADDRESS),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice.single().actions).containsExactly(OWN_REVOKE)
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.ChangeInProgress)
        }

        @Test
        fun `GIVEN own unlisted key to reconnect while another key pends WHEN convert THEN only the notice is shown`() {
            // Arrange
            val ownKey = ownKey(validUntil = DEFAULT_VALID_UNTIL)
            val overview = createOverview(
                sessionKeys = listOf(ownKey, createKey(status = PolymarketSessionKeyStatus.PENDING)),
                missingOnExchange = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice).isEmpty()
            assertThat(actual.thisDeviceNotice).isEqualTo(FastTradingThisDeviceNoticeUM.ChangeInProgress)
        }

        @Test
        fun `GIVEN this device key to reconnect and nothing settles WHEN convert THEN no notice is shown`() {
            // Arrange
            val ownKey = ownKey(validUntil = DEFAULT_VALID_UNTIL)
            val overview = createOverview(
                sessionKeys = listOf(ownKey),
                missingOnExchange = setOf(OWN_ADDRESS),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice.single().actions).contains(FastTradingKeyActionUM.Reactivate)
            assertThat(actual.thisDeviceNotice).isNull()
        }
    }

    @Nested
    inner class ExchangeListing {

        @Test
        fun `GIVEN another device failed key the exchange lists WHEN convert THEN it offers revoke`() {
            // Arrange
            val key = createKey(status = PolymarketSessionKeyStatus.FAILED)
            val overview = createOverview(sessionKeys = listOf(key), listedSigners = setOf(OTHER_ADDRESS))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices.single().actions).isEqualTo(revokeOf(OTHER_ADDRESS))
        }

        @Test
        fun `GIVEN another device failed key the exchange does not list WHEN convert THEN it offers nothing`() {
            // Arrange
            val key = createKey(status = PolymarketSessionKeyStatus.FAILED)
            val overview = createOverview(sessionKeys = listOf(key), listedSigners = setOf(FOREIGN_ADDRESS))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices.single().actions).isEmpty()
        }

        @Test
        fun `GIVEN another device key needing reconnect the exchange does not list WHEN convert THEN it offers revoke`() {
            // Arrange
            val key = createKey()
            val overview = createOverview(
                sessionKeys = listOf(key),
                missingOnExchange = setOf(OTHER_ADDRESS),
                listedSigners = setOf(FOREIGN_ADDRESS),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices.single().status).isEqualTo(FastTradingKeyStatusUM.ReconnectNeeded)
            assertThat(actual.otherDevices.single().actions).isEqualTo(revokeOf(OTHER_ADDRESS))
        }

        @Test
        fun `GIVEN expired and unknown keys the exchange lists WHEN convert THEN they offer revoke`() {
            // Arrange
            val expired = createKey(address = OTHER_ADDRESS.uppercase(), status = PolymarketSessionKeyStatus.EXPIRED)
            val unknown = createKey(address = FOREIGN_ADDRESS, status = PolymarketSessionKeyStatus.UNKNOWN)
            val overview = createOverview(
                sessionKeys = listOf(expired, unknown),
                listedSigners = setOf(OTHER_ADDRESS, FOREIGN_ADDRESS),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices.map { it.actions }).containsExactly(
                revokeOf(OTHER_ADDRESS.uppercase()),
                revokeOf(FOREIGN_ADDRESS),
            ).inOrder()
        }

        @Test
        fun `GIVEN reconciliation unavailable WHEN convert THEN only active and paused keys offer revoke`() {
            // Arrange
            val active = createKey(address = OWN_ADDRESS)
            val paused = createKey(isEnabled = false)
            val expired = createKey(address = FOREIGN_ADDRESS, status = PolymarketSessionKeyStatus.EXPIRED)
            val overview = createOverview(sessionKeys = listOf(active, paused, expired), isReconciled = false)

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.thisDevice.single().actions).isEqualTo(revokeOf(OWN_ADDRESS))
            assertThat(actual.otherDevices.map { it.actions })
                .containsExactly(revokeOf(OTHER_ADDRESS), persistentListOf<FastTradingKeyActionUM>())
                .inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class UnknownSigners {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN this device expired key the exchange still lets trade WHEN convert THEN it is an unknown signer`(
            model: LiveOwnSignerModel,
        ) {
            // Arrange
            val ownKey = ownKey(status = PolymarketSessionKeyStatus.EXPIRED, validUntil = NOW.minus(Duration.ofDays(5)))
            val overview = createOverview(
                sessionKeys = listOf(ownKey),
                foreignSigners = listOf(model.signer),
                listedSigners = setOf(OWN_ADDRESS),
                deviceState = PolymarketSessionKeyDeviceState.Reenable(ownKey),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isUnknownSignersWarningShown).isTrue()
            assertThat(actual.thisDevice.single().status).isEqualTo(FastTradingKeyStatusUM.UnknownSigner)
            assertThat(actual.thisDevice.single().actions).isEqualTo(signerRevokeOf(OWN_ADDRESS))
            assertThat(actual.activateBanner).isEqualTo(IDLE_BANNER)
        }

        private fun provideTestModels() = listOf(
            LiveOwnSignerModel(
                case = "later expiry",
                signer = PolymarketSessionSigner(
                    address = OWN_ADDRESS,
                    scopes = listOf("CLOB"),
                    validUntil = DEFAULT_VALID_UNTIL,
                ),
            ),
            LiveOwnSignerModel(
                case = "broader scopes",
                signer = PolymarketSessionSigner(
                    address = OWN_ADDRESS,
                    scopes = listOf("CLOB", "ALL"),
                    validUntil = NOW.minus(Duration.ofDays(5)),
                ),
            ),
        )

        @Test
        fun `GIVEN only foreign signers shown as key rows WHEN convert THEN warning is shown without signer rows`() {
            // Arrange
            val key = createKey(status = PolymarketSessionKeyStatus.EXPIRED)
            val overview = createOverview(
                sessionKeys = listOf(key),
                foreignSigners = listOf(signerOf(OTHER_ADDRESS.uppercase())),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isUnknownSignersWarningShown).isTrue()
            assertThat(actual.unknownSigners).isEmpty()
            assertThat(actual.otherDevices.map { it.id }).containsExactly(OTHER_ADDRESS)
        }

        @Test
        fun `GIVEN a key the exchange honours on other terms WHEN convert THEN its row reads unknown signer`() {
            // Arrange
            val key = createKey(validUntil = NOW.plus(Duration.ofDays(20)))
            val overview = createOverview(
                sessionKeys = listOf(key),
                foreignSigners = listOf(signerOf(OTHER_ADDRESS.uppercase())),
                listedSigners = setOf(OTHER_ADDRESS),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices).containsExactly(
                FastTradingKeyRowUM(
                    id = OTHER_ADDRESS,
                    deviceName = stringReference(OTHER_DEVICE_NAME),
                    status = FastTradingKeyStatusUM.UnknownSigner,
                    isExpiringSoon = false,
                    actions = signerRevokeOf(OTHER_ADDRESS),
                ),
            )
        }

        @Test
        fun `GIVEN a non trading key honoured on other terms WHEN convert THEN its row reads unknown signer`() {
            // Arrange
            val key = createKey(scopes = listOf("CLOB", "ALL"))
            val overview = createOverview(
                sessionKeys = listOf(key),
                foreignSigners = listOf(signerOf(OTHER_ADDRESS)),
                listedSigners = setOf(OTHER_ADDRESS),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices.single().status).isEqualTo(FastTradingKeyStatusUM.UnknownSigner)
            assertThat(actual.otherDevices.single().actions).isEqualTo(signerRevokeOf(OTHER_ADDRESS))
        }

        @Test
        fun `GIVEN a foreign key being revoked WHEN convert THEN its row shows revoking`() {
            // Arrange
            val overview = createOverview(
                sessionKeys = listOf(createKey()),
                foreignSigners = listOf(signerOf(OTHER_ADDRESS)),
                listedSigners = setOf(OTHER_ADDRESS),
            )
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Revoke(OTHER_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                targetAddress = OTHER_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.otherDevices.single().status).isEqualTo(FastTradingKeyStatusUM.Revoking)
        }

        @Test
        fun `GIVEN a signer without key row being revoked WHEN convert THEN its row shows revoking without actions`() {
            // Arrange
            val overview = createOverview(sessionKeys = emptyList(), foreignSigners = listOf(signerOf(FOREIGN_ADDRESS)))
            val operation = createOperation(
                request = PolymarketSessionKeyOperationRequest.Revoke(FOREIGN_ADDRESS),
                stage = PolymarketSessionKeyOperationStage.REVOKING,
                targetAddress = FOREIGN_ADDRESS,
            )

            // Act
            val actual = converter.convert(overview, operation)

            // Assert
            assertThat(actual.unknownSigners).containsExactly(
                FastTradingUnknownSignerUM(address = FOREIGN_ADDRESS, actions = persistentListOf(), isRevoking = true),
            )
        }

        @Test
        fun `GIVEN no foreign signers WHEN convert THEN warning is hidden`() {
            // Arrange
            val overview = createOverview(sessionKeys = listOf(createKey()))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.isUnknownSignersWarningShown).isFalse()
        }

        @Test
        fun `GIVEN foreign signers with and without key rows WHEN convert THEN only those without get a row`() {
            // Arrange
            val key = createKey(status = PolymarketSessionKeyStatus.EXPIRED)
            val overview = createOverview(
                sessionKeys = listOf(key),
                foreignSigners = listOf(signerOf(OTHER_ADDRESS), signerOf(FOREIGN_ADDRESS)),
            )

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.unknownSigners).containsExactly(
                FastTradingUnknownSignerUM(address = FOREIGN_ADDRESS, actions = signerRevokeOf(FOREIGN_ADDRESS)),
            )
        }

        @Test
        fun `GIVEN a foreign signer whose record is revoked WHEN convert THEN it gets a signer row`() {
            // Arrange
            val key = createKey(status = PolymarketSessionKeyStatus.REVOKED)
            val overview = createOverview(sessionKeys = listOf(key), foreignSigners = listOf(signerOf(OTHER_ADDRESS)))

            // Act
            val actual = converter.convert(overview, operation = null)

            // Assert
            assertThat(actual.otherDevices).isEmpty()
            assertThat(actual.unknownSigners.map { it.address }).containsExactly(OTHER_ADDRESS)
        }
    }

    data class LiveOwnSignerModel(
        val case: String,
        val signer: PolymarketSessionSigner,
    )

    data class StatusModel(
        val status: PolymarketSessionKeyStatus,
        val expected: FastTradingKeyStatusUM?,
        val isEnabled: Boolean = true,
        val validUntil: Instant? = DEFAULT_VALID_UNTIL,
        val missingOnExchange: Set<String> = emptySet(),
        val scopes: List<String> = listOf("CLOB"),
        val isExpiringSoon: Boolean = false,
        val offersRevoke: Boolean = true,
    )

    data class ThisDeviceModel(
        val deviceState: PolymarketSessionKeyDeviceState,
        val isOwnListed: Boolean,
        val expectedBanner: FastTradingActivateBannerUM?,
    )

    data class ScenarioModel(
        val sessionKeys: List<PolymarketSessionKey>,
        val deviceState: PolymarketSessionKeyDeviceState,
        val expectedBanner: FastTradingActivateBannerUM?,
        val expectedThisDevice: List<Pair<String, FastTradingKeyStatusUM>>,
        val expectedOtherDevices: List<String> = emptyList(),
        val localKeyAddress: String? = OWN_ADDRESS,
        val listedSigners: Set<String> = emptySet(),
        val isReconciled: Boolean = true,
        val operation: PolymarketSessionKeyOperation? = null,
    )

    data class OwnActionsModel(
        val key: PolymarketSessionKey,
        val expectedStatus: FastTradingKeyStatusUM?,
        val deviceState: (PolymarketSessionKey) -> PolymarketSessionKeyDeviceState = {
            PolymarketSessionKeyDeviceState.Active(it, isRenewDue = false)
        },
        val missingOnExchange: Set<String> = emptySet(),
        val listedSigners: Set<String> = emptySet(),
        val isExpiringSoon: Boolean = false,
        val expectedActions: List<FastTradingKeyActionUM> = emptyList(),
        val expectedBanner: FastTradingActivateBannerUM? = null,
    )

    data class OwnRunningModel(
        val key: PolymarketSessionKey,
        val deviceState: PolymarketSessionKeyDeviceState,
        val request: PolymarketSessionKeyOperationRequest,
        val stage: PolymarketSessionKeyOperationStage,
        val expectedStatus: FastTradingKeyStatusUM,
    )

    data class BannerOperationModel(
        val request: PolymarketSessionKeyOperationRequest,
        val stage: PolymarketSessionKeyOperationStage,
        val expectedBanner: FastTradingActivateBannerUM?,
        val expectedRow: FastTradingKeyStatusUM?,
    )

    data class OperationModel(
        val request: PolymarketSessionKeyOperationRequest,
        val stage: PolymarketSessionKeyOperationStage,
        val expected: FastTradingKeyStatusUM,
    )

    private companion object {
        val NOW: Instant = Instant.ofEpochSecond(1_794_182_400)
        val DEFAULT_VALID_UNTIL: Instant = NOW.plus(Duration.ofDays(100))
        val OWN_KEY = createKey(address = OWN_ADDRESS, deviceName = THIS_DEVICE_NAME)
        val PREVIOUS_KEY = createKey(
            address = PREVIOUS_ADDRESS,
            deviceName = THIS_DEVICE_NAME,
            deviceId = THIS_DEVICE_ID,
        )
        val OWN_FAILED_KEY = createKey(
            address = OWN_ADDRESS,
            deviceName = THIS_DEVICE_NAME,
            status = PolymarketSessionKeyStatus.FAILED,
        )
        val OWN_ACTIVE = FastTradingKeyStatusUM.Active(until = "Feb 17, 2027")
        val OLD_EXPIRED_KEY = createKey(
            address = PREVIOUS_ADDRESS,
            status = PolymarketSessionKeyStatus.EXPIRED,
            validUntil = NOW.minus(Duration.ofDays(5)),
            deviceId = THIS_DEVICE_ID,
        )
        val OLD_LAPSED_KEY = createKey(
            address = PREVIOUS_ADDRESS,
            validUntil = NOW.minus(Duration.ofDays(5)),
            deviceId = THIS_DEVICE_ID,
        )
        val OLD_FAILED_KEY = createKey(
            address = FOREIGN_ADDRESS,
            status = PolymarketSessionKeyStatus.FAILED,
            deviceId = THIS_DEVICE_ID,
        )
        val OWN_PENDING_KEY = createKey(
            address = OWN_ADDRESS,
            deviceName = THIS_DEVICE_NAME,
            status = PolymarketSessionKeyStatus.PENDING,
        )
        const val THIS_DEVICE_NAME = "Pixel 9"
        const val OTHER_DEVICE_NAME = "Galaxy S24"
        const val OWN_ADDRESS = "0x5e55000000000000000000000000000000000001"
        const val OTHER_ADDRESS = "0x5e55000000000000000000000000000000000002"
        const val FOREIGN_ADDRESS = "0x5e55000000000000000000000000000000000003"
        const val PREVIOUS_ADDRESS = "0x5e55000000000000000000000000000000000004"
        val THIS_DEVICE = stringReference(THIS_DEVICE_NAME)
        val IDLE_BANNER = FastTradingActivateBannerUM(isLoading = false, isEnabled = true)
        val DISABLED_BANNER = FastTradingActivateBannerUM(isLoading = false, isEnabled = false)
        val LOADING_BANNER = FastTradingActivateBannerUM(isLoading = true, isEnabled = false)
        const val PENDING_ROW_ID = "this_device_pending"
        val OWN_REVOKE = FastTradingKeyActionUM.Revoke(
            OWN_ADDRESS,
            FastTradingKeyActionUM.RevokeSubject.Device(stringReference(THIS_DEVICE_NAME)),
        )

        fun ownKey(
            validUntil: Instant?,
            status: PolymarketSessionKeyStatus = PolymarketSessionKeyStatus.ACTIVE,
            isEnabled: Boolean = true,
            renewAfter: Instant? = null,
        ) = createKey(
            address = OWN_ADDRESS,
            deviceName = THIS_DEVICE_NAME,
            status = status,
            isEnabled = isEnabled,
            validUntil = validUntil,
            renewAfter = renewAfter,
        )
        const val THIS_DEVICE_ID = "this-device"

        fun signerOf(address: String) =
            PolymarketSessionSigner(address = address, scopes = listOf("CLOB"), validUntil = null)

        fun foreignSignersOf(
            sessionKeys: List<PolymarketSessionKey>,
            listedSigners: Set<String>,
        ): List<PolymarketSessionSigner> {
            val snapshot = PolymarketSessionKeySnapshot(
                sessionKeys = sessionKeys,
                localKeyAddress = OWN_ADDRESS,
                deviceId = THIS_DEVICE_ID,
                signers = listedSigners.map { address ->
                    sessionKeys.firstOrNull { it.address == address }?.let(::signerWithTermsOf) ?: signerOf(address)
                },
                now = NOW,
            )
            val reconciliation = PolymarketSessionKeyAssessor.assess(snapshot).reconciliation
            return (reconciliation as PolymarketSessionKeyReconciliation.Checked).foreignSigners
        }

        fun signerWithTermsOf(key: PolymarketSessionKey) =
            PolymarketSessionSigner(address = key.address, scopes = key.scopes, validUntil = key.validUntil)

        fun revokeOf(address: String, name: TextReference = stringReference(OTHER_DEVICE_NAME)) =
            persistentListOf<FastTradingKeyActionUM>(
                FastTradingKeyActionUM.Revoke(address, FastTradingKeyActionUM.RevokeSubject.Device(name)),
            )

        fun signerRevokeOf(address: String) = persistentListOf<FastTradingKeyActionUM>(
            FastTradingKeyActionUM.Revoke(address, FastTradingKeyActionUM.RevokeSubject.UnknownSigner),
        )

        fun createKey(
            address: String = OTHER_ADDRESS,
            deviceName: String? = OTHER_DEVICE_NAME,
            status: PolymarketSessionKeyStatus = PolymarketSessionKeyStatus.ACTIVE,
            isEnabled: Boolean = true,
            validUntil: Instant? = DEFAULT_VALID_UNTIL,
            deviceId: String = "device-$address",
            createdAt: Instant = NOW,
            renewAfter: Instant? = null,
            scopes: List<String> = listOf("CLOB"),
        ) = PolymarketSessionKey(
            address = address,
            deviceId = deviceId,
            deviceName = deviceName,
            isEnabled = isEnabled,
            status = status,
            scopes = scopes,
            validUntil = validUntil,
            renewAfter = renewAfter,
            authorizedAt = null,
            createdAt = createdAt,
        )

        fun createOverview(
            sessionKeys: List<PolymarketSessionKey>,
            localKeyAddress: String? = OWN_ADDRESS,
            missingOnExchange: Set<String> = emptySet(),
            foreignSigners: List<PolymarketSessionSigner> = emptyList(),
            listedSigners: Set<String> = emptySet(),
            isReconciled: Boolean = true,
            deviceState: PolymarketSessionKeyDeviceState = sessionKeys
                .firstOrNull { it.address == localKeyAddress }
                ?.let { PolymarketSessionKeyDeviceState.Active(sessionKey = it, isRenewDue = false) }
                ?: PolymarketSessionKeyDeviceState.OfferEnable,
        ) = PolymarketSessionKeyOverview(
            wallet = PolymarketWalletState(
                depositWalletAddress = "0x2222222222222222222222222222222222222222",
                status = PolymarketWalletStatus.READY_TO_TRADE,
                sessionKeys = sessionKeys,
            ),
            localKeyAddress = localKeyAddress,
            deviceId = THIS_DEVICE_ID,
            assessment = PolymarketSessionKeyAssessment(
                deviceState = deviceState,
                reconciliation = if (isReconciled) {
                    PolymarketSessionKeyReconciliation.Checked(
                        foreignSigners = foreignSigners,
                        missingOnExchange = missingOnExchange,
                        listedSigners = listedSigners,
                    )
                } else {
                    PolymarketSessionKeyReconciliation.Unavailable
                },
                nextChangeAt = null,
            ),
            isTradable = true,
            isSignersReadFailed = false,
        )

        fun activation(stage: PolymarketSessionKeyOperationStage, target: String) = createOperation(
            request = PolymarketSessionKeyOperationRequest.Activate,
            stage = stage,
            targetAddress = target,
        )

        fun createOperation(
            request: PolymarketSessionKeyOperationRequest,
            stage: PolymarketSessionKeyOperationStage,
            targetAddress: String?,
        ) = PolymarketSessionKeyOperation(id = 1, request = request, targetAddress = targetAddress, stage = stage)
    }
}