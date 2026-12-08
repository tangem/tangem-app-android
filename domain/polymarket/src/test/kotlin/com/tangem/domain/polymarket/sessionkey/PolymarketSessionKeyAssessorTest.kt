package com.tangem.domain.polymarket.sessionkey

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.model.PolymarketSessionSigner
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Active
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Disabled
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Enabling
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.OfferEnable
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Reenable
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.RenewalRequired
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.RepairByRenewal
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Replace
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Revoking
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.WaitingForPrevious
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation.Checked
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation.Unavailable
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Duration
import java.time.Instant

internal class PolymarketSessionKeyAssessorTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeviceState {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN session keys and signers WHEN assess THEN resolves what this device does next`(model: Model) {
            // Act
            val actual = PolymarketSessionKeyAssessor.assess(model.snapshot).deviceState

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Model(
                case = "no session keys offers enabling",
                snapshot = snapshot(keys = emptyList()),
                expected = OfferEnable,
            ),
            Model(
                case = "no local key and no keys of this device offers enabling",
                snapshot = snapshot(keys = emptyList(), localAddress = null),
                expected = OfferEnable,
            ),
            Model(
                case = "pending local key is enabling",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.PENDING))),
                expected = Enabling(key(Owner.LOCAL, PolymarketSessionKeyStatus.PENDING)),
            ),
            Model(
                case = "local key renewed after revocation trades on its newest record",
                snapshot = snapshot(
                    keys = listOf(
                        key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKED).copy(createdAt = NOW - Duration.ofDays(2)),
                        key(Owner.LOCAL),
                    ),
                    signers = listOf(matching(key(Owner.LOCAL))),
                ),
                expected = Active(key(Owner.LOCAL), isRenewDue = false),
            ),
            Model(
                case = "local key requested again matches its newest record ignoring case",
                snapshot = snapshot(
                    keys = listOf(
                        key(Owner.LOCAL).copy(createdAt = NOW - Duration.ofDays(2)),
                        key(Owner.LOCAL, PolymarketSessionKeyStatus.PENDING),
                    ),
                    localAddress = checksummed(Owner.LOCAL),
                ),
                expected = Enabling(key(Owner.LOCAL, PolymarketSessionKeyStatus.PENDING)),
            ),
            Model(
                case = "revoking local key is revoking",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKING))),
                expected = Revoking(key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKING)),
            ),
            Model(
                case = "active enabled local key trades",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL)), signers = listOf(matching(key(Owner.LOCAL)))),
                expected = Active(key(Owner.LOCAL), isRenewDue = false),
            ),
            Model(
                case = "active local key switched off stays paused",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, isEnabled = false)),
                    signers = listOf(matching(key(Owner.LOCAL, isEnabled = false))),
                ),
                expected = Disabled(key(Owner.LOCAL, isEnabled = false), isRenewDue = false),
            ),
            Model(
                case = "revoked local key is enabled again",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKED))),
                expected = Reenable(key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKED)),
            ),
            Model(
                case = "expired local key is enabled again",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.EXPIRED))),
                expected = Reenable(key(Owner.LOCAL, PolymarketSessionKeyStatus.EXPIRED)),
            ),
            Model(
                case = "active local key past its validity is enabled again",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, validUntil = NOW.minusSeconds(1)))),
                expected = Reenable(key(Owner.LOCAL, validUntil = NOW.minusSeconds(1))),
            ),
            Model(
                case = "active local key the exchange no longer lists is enabled again",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL)), signers = emptyList()),
                expected = Reenable(key(Owner.LOCAL)),
            ),
            Model(
                case = "active local key the exchange lists with other scopes is enabled again",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL)),
                    signers = listOf(matching(key(Owner.LOCAL)).copy(scopes = listOf("ALL"))),
                ),
                expected = Reenable(key(Owner.LOCAL)),
            ),
            Model(
                case = "fresh local key the exchange lists with other terms stays active",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, authorizedAt = FRESH)),
                    signers = listOf(matching(key(Owner.LOCAL)).copy(validUntil = VALID_UNTIL.plusSeconds(1))),
                ),
                expected = Active(key(Owner.LOCAL, authorizedAt = FRESH), isRenewDue = false),
            ),
            Model(
                case = "failed local key the exchange lists anyway is repaired by renewal",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
                    signers = listOf(matching(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED))),
                ),
                expected = RepairByRenewal(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
            ),
            Model(
                case = "failed local key the exchange does not list is enabled again",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
                    signers = emptyList(),
                ),
                expected = Reenable(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
            ),
            Model(
                case = "failed local key without the exchange's list is enabled again",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)), signers = null),
                expected = Reenable(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
            ),
            Model(
                case = "failed local key the exchange lists in another case is repaired by renewal",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
                    signers = listOf(
                        matching(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED))
                            .copy(address = checksummed(Owner.LOCAL)),
                    ),
                ),
                expected = RepairByRenewal(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
            ),
            Model(
                case = "previous key whose newest record is revoked is not waited for",
                snapshot = snapshot(
                    keys = listOf(
                        key(Owner.PREVIOUS, PolymarketSessionKeyStatus.PENDING),
                        key(Owner.PREVIOUS, PolymarketSessionKeyStatus.REVOKED).copy(createdAt = IN_THE_LAST_HOUR),
                    ),
                ),
                expected = OfferEnable,
            ),
            Model(
                case = "previous key renewed after its revoked record listed first is waited for",
                snapshot = snapshot(
                    keys = listOf(
                        key(Owner.PREVIOUS, PolymarketSessionKeyStatus.REVOKED),
                        key(Owner.PREVIOUS, PolymarketSessionKeyStatus.PENDING).copy(createdAt = IN_THE_LAST_HOUR),
                    ),
                ),
                expected = WaitingForPrevious(
                    key(Owner.PREVIOUS, PolymarketSessionKeyStatus.PENDING).copy(createdAt = IN_THE_LAST_HOUR),
                ),
            ),
            Model(
                case = "pending previous key of this device is waited for",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS, PolymarketSessionKeyStatus.PENDING))),
                expected = WaitingForPrevious(key(Owner.PREVIOUS, PolymarketSessionKeyStatus.PENDING)),
            ),
            Model(
                case = "revoking previous key of this device is waited for",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS, PolymarketSessionKeyStatus.REVOKING))),
                expected = WaitingForPrevious(key(Owner.PREVIOUS, PolymarketSessionKeyStatus.REVOKING)),
            ),
            Model(
                case = "active previous key the exchange lists is revoked and replaced",
                snapshot = snapshot(
                    keys = listOf(key(Owner.PREVIOUS)),
                    signers = listOf(matching(key(Owner.PREVIOUS))),
                ),
                expected = Replace.ByRevocation(key(Owner.PREVIOUS)),
            ),
            Model(
                case = "active previous key the exchange no longer lists is replaced by overwrite",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS)), signers = emptyList()),
                expected = Replace.ByOverwrite(key(Owner.PREVIOUS)),
            ),
            Model(
                case = "active previous key without the exchange's list is revoked and replaced",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS)), signers = null),
                expected = Replace.ByRevocation(key(Owner.PREVIOUS)),
            ),
            Model(
                case = "previous key that turned active moments ago is revoked, not overwritten",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS, authorizedAt = FRESH)), signers = emptyList()),
                expected = Replace.ByRevocation(key(Owner.PREVIOUS, authorizedAt = FRESH)),
            ),
            Model(
                case = "active previous key without a local key is replaced",
                snapshot = snapshot(
                    keys = listOf(key(Owner.PREVIOUS)),
                    signers = listOf(matching(key(Owner.PREVIOUS))),
                    localAddress = null,
                ),
                expected = Replace.ByRevocation(key(Owner.PREVIOUS)),
            ),
            Model(
                case = "expired previous key of this device leaves the device free to enable",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS, validUntil = NOW.minusSeconds(1)))),
                expected = OfferEnable,
            ),
            Model(
                case = "dead previous key of this device leaves the device free to enable",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS, PolymarketSessionKeyStatus.REVOKED))),
                expected = OfferEnable,
            ),
            Model(
                case = "key of another device does not change what this device does",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = OfferEnable,
            ),
            Model(
                case = "live local key decides before a previous key of this device",
                snapshot = snapshot(
                    keys = listOf(key(Owner.PREVIOUS), key(Owner.LOCAL)),
                    signers = listOf(matching(key(Owner.LOCAL)), matching(key(Owner.PREVIOUS))),
                ),
                expected = Active(key(Owner.LOCAL), isRenewDue = false),
            ),
            Model(
                case = "active previous key decides before a dead local key",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKED), key(Owner.PREVIOUS)),
                    signers = listOf(matching(key(Owner.PREVIOUS))),
                ),
                expected = Replace.ByRevocation(key(Owner.PREVIOUS)),
            ),
            Model(
                case = "active local key past its renewal date trades with renewal due",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, renewAfter = NOW.minusSeconds(1))),
                    signers = listOf(matching(key(Owner.LOCAL, renewAfter = NOW.minusSeconds(1)))),
                ),
                expected = Active(key(Owner.LOCAL, renewAfter = NOW.minusSeconds(1)), isRenewDue = true),
            ),
            Model(
                case = "active local key before its renewal date trades without renewal due",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, renewAfter = NOW.plusSeconds(60))),
                    signers = listOf(matching(key(Owner.LOCAL, renewAfter = NOW.plusSeconds(60)))),
                ),
                expected = Active(key(Owner.LOCAL, renewAfter = NOW.plusSeconds(60)), isRenewDue = false),
            ),
            Model(
                case = "paused local key past its renewal date reports renewal due",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, isEnabled = false, renewAfter = NOW)),
                    signers = listOf(matching(key(Owner.LOCAL, isEnabled = false, renewAfter = NOW))),
                ),
                expected = Disabled(key(Owner.LOCAL, isEnabled = false, renewAfter = NOW), isRenewDue = true),
            ),
            Model(
                case = "active local key without a renewal date is due within 30 days of expiry",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(29))),
                    signers = listOf(matching(key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(29)))),
                ),
                expected = Active(key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(29)), isRenewDue = true),
            ),
            Model(
                case = "active local key within ten minutes of its validity no longer signs",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, validUntil = ALMOST_EXPIRED)),
                    signers = listOf(matching(key(Owner.LOCAL, validUntil = ALMOST_EXPIRED))),
                ),
                expected = RenewalRequired(key(Owner.LOCAL, validUntil = ALMOST_EXPIRED)),
            ),
            Model(
                case = "local key with an unknown status is enabled again",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.UNKNOWN))),
                expected = Reenable(key(Owner.LOCAL, PolymarketSessionKeyStatus.UNKNOWN)),
            ),
            Model(
                case = "active local key without the exchange's list trades",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL)), signers = null),
                expected = Active(key(Owner.LOCAL), isRenewDue = false),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Reconciliation {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN session keys and signers WHEN assess THEN reconciles them with the exchange`(
            model: ReconciliationModel,
        ) {
            // Act
            val actual = PolymarketSessionKeyAssessor.assess(model.snapshot).reconciliation

            // Assert
            assertThat((actual as? Checked)?.copy(listedSigners = emptySet()) ?: actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN addresses differing only in case WHEN assess THEN signers match their records`() {
            // Arrange
            val other = key(Owner.OTHER_DEVICE).copy(address = checksummed(Owner.OTHER_DEVICE))
            val ownFailed = key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)
            val snapshot = snapshot(
                keys = listOf(other, ownFailed),
                signers = listOf(
                    matching(other).copy(address = Owner.OTHER_DEVICE.address),
                    matching(ownFailed).copy(address = checksummed(Owner.LOCAL)),
                ),
                localAddress = checksummed(Owner.LOCAL),
            )

            // Act
            val actual = PolymarketSessionKeyAssessor.assess(snapshot).reconciliation

            // Assert
            assertThat(actual).isEqualTo(
                Checked(
                    foreignSigners = emptyList(),
                    missingOnExchange = emptySet(),
                    listedSigners = setOf(Owner.OTHER_DEVICE.address, Owner.LOCAL.address),
                ),
            )
        }

        @Test
        fun `GIVEN a renewed key listed after its revoked record WHEN assess THEN the newest record decides`() {
            // Arrange
            val revoked = key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.REVOKED)
            val renewed = key(Owner.OTHER_DEVICE).copy(createdAt = NOW - Duration.ofHours(1))
            val snapshot = snapshot(keys = listOf(revoked, renewed), signers = listOf(matching(renewed)))

            // Act
            val actual = PolymarketSessionKeyAssessor.assess(snapshot).reconciliation

            // Assert
            assertThat((actual as Checked).foreignSigners).isEmpty()
        }

        @Test
        fun `GIVEN the exchange's signers WHEN assess THEN every listed address is reported lowercased`() {
            // Arrange
            val ownFailed = key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)
            val other = key(Owner.OTHER_DEVICE)
            val unrecorded = UNRECORDED.copy(address = UNRECORDED.address.uppercase())
            val snapshot = snapshot(
                keys = listOf(ownFailed, other),
                signers = listOf(matching(ownFailed), matching(other), unrecorded),
            )

            // Act
            val actual = PolymarketSessionKeyAssessor.assess(snapshot).reconciliation

            // Assert
            assertThat((actual as Checked).listedSigners).containsExactly(
                Owner.LOCAL.address.lowercase(),
                Owner.OTHER_DEVICE.address.lowercase(),
                UNRECORDED.address.lowercase(),
            )
        }

        private fun provideTestModels() = listOf(
            ReconciliationModel(
                case = "signer the backend never recorded is foreign",
                snapshot = snapshot(keys = emptyList(), signers = listOf(UNRECORDED)),
                expected = checked(foreign = listOf(UNRECORDED)),
            ),
            ReconciliationModel(
                case = "signer of a revoked record is foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.REVOKED)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.REVOKED))),
                ),
                expected = checked(foreign = listOf(matching(key(Owner.OTHER_DEVICE)))),
            ),
            ReconciliationModel(
                case = "signer of an expired record is foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.EXPIRED)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = checked(foreign = listOf(matching(key(Owner.OTHER_DEVICE)))),
            ),
            ReconciliationModel(
                case = "signer of a record with an unknown status is foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.UNKNOWN)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = checked(foreign = listOf(matching(key(Owner.OTHER_DEVICE)))),
            ),
            ReconciliationModel(
                case = "failed record of another device the exchange lists is foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.FAILED)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = checked(foreign = listOf(matching(key(Owner.OTHER_DEVICE)))),
            ),
            ReconciliationModel(
                case = "failed local key the exchange lists is not foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.FAILED)),
                    signers = listOf(matching(key(Owner.LOCAL))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "active record the exchange lists with other scopes is foreign",
                snapshot = snapshot(keys = listOf(key(Owner.OTHER_DEVICE)), signers = listOf(OTHER_DEVICE_ALL_SCOPES)),
                expected = checked(foreign = listOf(OTHER_DEVICE_ALL_SCOPES)),
            ),
            ReconciliationModel(
                case = "active record the exchange lists with another validity is foreign",
                snapshot = snapshot(keys = listOf(key(Owner.OTHER_DEVICE)), signers = listOf(OTHER_DEVICE_LONGER)),
                expected = checked(foreign = listOf(OTHER_DEVICE_LONGER)),
            ),
            ReconciliationModel(
                case = "expired active record the exchange lists with another validity is still foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, validUntil = NOW.minusSeconds(1))),
                    signers = listOf(OTHER_DEVICE_LONGER),
                ),
                expected = checked(foreign = listOf(OTHER_DEVICE_LONGER)),
            ),
            ReconciliationModel(
                case = "expired active record the exchange lists with its own terms is not foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, validUntil = NOW.minusSeconds(1))),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE, validUntil = NOW.minusSeconds(1)))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "active local key the exchange lists with other scopes is foreign and missing",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL)),
                    signers = listOf(matching(key(Owner.LOCAL)).copy(scopes = listOf("CLOB", "ALL"))),
                ),
                expected = checked(
                    foreign = listOf(matching(key(Owner.LOCAL)).copy(scopes = listOf("CLOB", "ALL"))),
                    missing = setOf(Owner.LOCAL.address),
                ),
            ),
            ReconciliationModel(
                case = "active local key the exchange lists a second later is foreign and missing",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL)),
                    signers = listOf(matching(key(Owner.LOCAL)).copy(validUntil = VALID_UNTIL.plusSeconds(1))),
                ),
                expected = checked(
                    foreign = listOf(matching(key(Owner.LOCAL)).copy(validUntil = VALID_UNTIL.plusSeconds(1))),
                    missing = setOf(Owner.LOCAL.address),
                ),
            ),
            ReconciliationModel(
                case = "active local key the exchange lists in the recorded second is ours",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL)),
                    signers = listOf(matching(key(Owner.LOCAL)).copy(validUntil = VALID_UNTIL.plusMillis(700))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "fresh local key the exchange lists with other terms is not judged yet",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, authorizedAt = FRESH)),
                    signers = listOf(matching(key(Owner.LOCAL)).copy(scopes = listOf("ALL"))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "active record listed with its own scopes other than CLOB is foreign",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE).copy(scopes = listOf("ALL"))),
                    signers = listOf(OTHER_DEVICE_ALL_SCOPES),
                ),
                expected = checked(foreign = listOf(OTHER_DEVICE_ALL_SCOPES)),
            ),
            ReconciliationModel(
                case = "scopes are compared ignoring case",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE)).copy(scopes = listOf("clob"))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "fresh active record with other terms is not judged yet",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, authorizedAt = FRESH)),
                    signers = listOf(OTHER_DEVICE_ALL_SCOPES),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "signer of a pending record is not judged yet",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.PENDING)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "signer of a revoking record is not judged yet",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, PolymarketSessionKeyStatus.REVOKING)),
                    signers = listOf(matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "key that turned active moments ago is not reported missing",
                snapshot = snapshot(keys = listOf(key(Owner.OTHER_DEVICE, authorizedAt = FRESH)), signers = emptyList()),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "active key without a confirmation time is not reported missing",
                snapshot = snapshot(keys = listOf(key(Owner.OTHER_DEVICE, authorizedAt = null)), signers = emptyList()),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "active key the exchange does not list is reported missing",
                snapshot = snapshot(keys = listOf(key(Owner.OTHER_DEVICE)), signers = emptyList()),
                expected = checked(missing = setOf(Owner.OTHER_DEVICE.address)),
            ),
            ReconciliationModel(
                case = "expired active key the exchange does not list is not reported missing",
                snapshot = snapshot(
                    keys = listOf(key(Owner.OTHER_DEVICE, validUntil = NOW.minusSeconds(1))),
                    signers = emptyList(),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "matching lists report nothing",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL), key(Owner.OTHER_DEVICE)),
                    signers = listOf(matching(key(Owner.LOCAL)), matching(key(Owner.OTHER_DEVICE))),
                ),
                expected = checked(),
            ),
            ReconciliationModel(
                case = "without the exchange's list nothing is judged",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL)), signers = null),
                expected = Unavailable,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NextChange {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN session keys and signers WHEN assess THEN schedules the next moment time changes the result`(
            model: NextChangeModel,
        ) {
            // Act
            val actual = PolymarketSessionKeyAssessor.assess(model.snapshot).nextChangeAt

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            NextChangeModel(
                case = "no active key changes nothing",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.REVOKED))),
                expected = null,
            ),
            NextChangeModel(
                case = "pending own key changes nothing",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, PolymarketSessionKeyStatus.PENDING, validUntil = IN_ONE_HOUR)),
                ),
                expected = null,
            ),
            NextChangeModel(
                case = "own active key changes when the signing margin starts",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, validUntil = IN_ONE_HOUR))),
                expected = IN_ONE_HOUR - Duration.ofMinutes(10),
            ),
            NextChangeModel(
                case = "own active key inside the signing margin changes when it expires",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, validUntil = ALMOST_EXPIRED))),
                expected = ALMOST_EXPIRED,
            ),
            NextChangeModel(
                case = "own active key changes when the extension offer opens",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(40)))),
                expected = NOW + Duration.ofDays(10),
            ),
            NextChangeModel(
                case = "own active key with a renewal date changes when the renewal is due, not 30 days before expiry",
                snapshot = snapshot(
                    keys = listOf(
                        key(
                            Owner.LOCAL,
                            validUntil = NOW + Duration.ofDays(40),
                            renewAfter = NOW + Duration.ofDays(37),
                        ),
                    ),
                ),
                expected = NOW + Duration.ofDays(37),
            ),
            NextChangeModel(
                case = "own active key changes when its renewal is due",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, renewAfter = IN_ONE_HOUR))),
                expected = IN_ONE_HOUR,
            ),
            NextChangeModel(
                case = "previous active key changes when it expires",
                snapshot = snapshot(keys = listOf(key(Owner.PREVIOUS, validUntil = IN_ONE_HOUR))),
                expected = IN_ONE_HOUR,
            ),
            NextChangeModel(
                case = "freshly authorized key changes when its readiness grace ends",
                snapshot = snapshot(
                    keys = listOf(key(Owner.LOCAL, authorizedAt = FRESH)),
                    signers = listOf(matching(key(Owner.LOCAL, authorizedAt = FRESH))),
                ),
                expected = FRESH + Duration.ofMinutes(10),
            ),
            NextChangeModel(
                case = "readiness grace changes nothing without signers",
                snapshot = snapshot(keys = listOf(key(Owner.LOCAL, authorizedAt = FRESH)), signers = null),
                expected = VALID_UNTIL - Duration.ofDays(30),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RenewDue {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a session key WHEN isRenewDue THEN tells whether to offer the extension`(model: RenewDueModel) {
            // Act
            val actual = PolymarketSessionKeyAssessor.isRenewDue(model.key, NOW)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a session key WHEN renewDueFrom THEN returns when the extension is offered`(model: RenewDueModel) {
            // Act
            val actual = PolymarketSessionKeyAssessor.renewDueFrom(model.key)

            // Assert
            assertThat(actual).isEqualTo(model.expectedFrom)
        }

        private fun provideTestModels() = listOf(
            RenewDueModel(
                case = "before its renewal date, even within 30 days of expiry",
                key = key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(29), renewAfter = NOW + Duration.ofDays(26)),
                expected = false,
                expectedFrom = NOW + Duration.ofDays(26),
            ),
            RenewDueModel(
                case = "at its renewal date",
                key = key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(3), renewAfter = NOW),
                expected = true,
                expectedFrom = NOW,
            ),
            RenewDueModel(
                case = "past its renewal date",
                key = key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(2), renewAfter = NOW - Duration.ofDays(1)),
                expected = true,
                expectedFrom = NOW - Duration.ofDays(1),
            ),
            RenewDueModel(
                case = "without a renewal date, exactly 30 days before expiry",
                key = key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(30)),
                expected = true,
                expectedFrom = NOW,
            ),
            RenewDueModel(
                case = "without a renewal date, more than 30 days before expiry",
                key = key(Owner.LOCAL, validUntil = NOW + Duration.ofDays(30).plusSeconds(1)),
                expected = false,
                expectedFrom = NOW.plusSeconds(1),
            ),
            RenewDueModel(
                case = "once expired",
                key = key(Owner.LOCAL, validUntil = NOW, renewAfter = NOW - Duration.ofDays(3)),
                expected = false,
                expectedFrom = NOW - Duration.ofDays(3),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeviceStateRenewDue {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a device state WHEN isRenewDue THEN tells whether this device offers the extension`(
            model: DeviceStateRenewDueModel,
        ) {
            // Act
            val actual = model.state.isRenewDue

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels(): List<DeviceStateRenewDueModel> {
            val own = key(Owner.LOCAL)
            return listOf(
                DeviceStateRenewDueModel(Active(own, isRenewDue = true), expected = true),
                DeviceStateRenewDueModel(Active(own, isRenewDue = false), expected = false),
                DeviceStateRenewDueModel(Disabled(own, isRenewDue = true), expected = true),
                DeviceStateRenewDueModel(Disabled(own, isRenewDue = false), expected = false),
                DeviceStateRenewDueModel(RenewalRequired(own), expected = true),
                DeviceStateRenewDueModel(OfferEnable, expected = false),
                DeviceStateRenewDueModel(Enabling(own), expected = false),
                DeviceStateRenewDueModel(Revoking(own), expected = false),
                DeviceStateRenewDueModel(Reenable(own), expected = false),
                DeviceStateRenewDueModel(RepairByRenewal(own), expected = false),
                DeviceStateRenewDueModel(WaitingForPrevious(own), expected = false),
                DeviceStateRenewDueModel(Replace.ByRevocation(own), expected = false),
                DeviceStateRenewDueModel(Replace.ByOverwrite(own), expected = false),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OutOfSync {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a session key WHEN isOutOfSync THEN tells whether it needs a reconnect`(model: OutOfSyncModel) {
            // Act
            val actual = PolymarketSessionKeyAssessor.isOutOfSync(model.key, model.missingOnExchange)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            OutOfSyncModel(
                case = "record scoped to CLOB alone and listed",
                key = key(Owner.OTHER_DEVICE),
                expected = false,
            ),
            OutOfSyncModel(
                case = "record scoped to clob in another case",
                key = key(Owner.OTHER_DEVICE).copy(scopes = listOf("clob")),
                expected = false,
            ),
            OutOfSyncModel(
                case = "record scoped to CLOB and more",
                key = key(Owner.OTHER_DEVICE).copy(scopes = listOf("CLOB", "ALL")),
                expected = true,
            ),
            OutOfSyncModel(
                case = "record scoped to other than CLOB",
                key = key(Owner.OTHER_DEVICE).copy(scopes = listOf("ALL")),
                expected = true,
            ),
            OutOfSyncModel(
                case = "record without scopes",
                key = key(Owner.OTHER_DEVICE).copy(scopes = emptyList()),
                expected = true,
            ),
            OutOfSyncModel(
                case = "record the exchange no longer honours",
                key = key(Owner.OTHER_DEVICE),
                missingOnExchange = setOf(Owner.OTHER_DEVICE.address),
                expected = true,
            ),
        )
    }

    data class OutOfSyncModel(
        val case: String,
        val key: PolymarketSessionKey,
        val missingOnExchange: Set<String> = emptySet(),
        val expected: Boolean,
    ) {
        override fun toString(): String = case
    }

    data class DeviceStateRenewDueModel(
        val state: PolymarketSessionKeyDeviceState,
        val expected: Boolean,
    ) {
        override fun toString(): String = state.toString()
    }

    data class RenewDueModel(
        val case: String,
        val key: PolymarketSessionKey,
        val expected: Boolean,
        val expectedFrom: Instant?,
    ) {
        override fun toString(): String = case
    }

    data class Model(
        val case: String,
        val snapshot: PolymarketSessionKeySnapshot,
        val expected: PolymarketSessionKeyDeviceState,
    ) {
        override fun toString(): String = case
    }

    data class ReconciliationModel(
        val case: String,
        val snapshot: PolymarketSessionKeySnapshot,
        val expected: PolymarketSessionKeyReconciliation,
    ) {
        override fun toString(): String = case
    }

    data class NextChangeModel(
        val case: String,
        val snapshot: PolymarketSessionKeySnapshot,
        val expected: Instant?,
    ) {
        override fun toString(): String = case
    }

    enum class Owner(val address: String, val deviceId: String) {
        LOCAL(address = "0x5e55000000000000000000000000000000000001", deviceId = DEVICE_ID),
        PREVIOUS(address = "0x5e55000000000000000000000000000000000002", deviceId = DEVICE_ID),
        OTHER_DEVICE(address = "0x5e55000000000000000000000000000000000003", deviceId = "other-device"),
    }

    private companion object {
        const val DEVICE_ID = "this-device"
        val NOW: Instant = Instant.ofEpochSecond(1_789_430_400)
        val VALID_UNTIL: Instant = NOW + Duration.ofDays(180)
        val ALMOST_EXPIRED: Instant = NOW + Duration.ofMinutes(9)
        val FRESH: Instant = NOW - Duration.ofMinutes(1)
        val IN_ONE_HOUR: Instant = NOW + Duration.ofHours(1)
        val IN_THE_LAST_HOUR: Instant = NOW - Duration.ofHours(1)

        val UNRECORDED = PolymarketSessionSigner(
            address = "0xf0e1000000000000000000000000000000000009",
            scopes = listOf("CLOB"),
            validUntil = VALID_UNTIL,
        )
        val OTHER_DEVICE_ALL_SCOPES = PolymarketSessionSigner(
            address = Owner.OTHER_DEVICE.address,
            scopes = listOf("ALL"),
            validUntil = VALID_UNTIL,
        )
        val OTHER_DEVICE_LONGER = PolymarketSessionSigner(
            address = Owner.OTHER_DEVICE.address,
            scopes = listOf("CLOB"),
            validUntil = VALID_UNTIL + Duration.ofDays(1),
        )

        fun key(
            owner: Owner,
            status: PolymarketSessionKeyStatus = PolymarketSessionKeyStatus.ACTIVE,
            isEnabled: Boolean = true,
            validUntil: Instant = VALID_UNTIL,
            renewAfter: Instant? = null,
            authorizedAt: Instant? = NOW - Duration.ofDays(1),
        ) = PolymarketSessionKey(
            address = owner.address,
            deviceId = owner.deviceId,
            deviceName = "Pixel",
            isEnabled = isEnabled,
            status = status,
            scopes = listOf("CLOB"),
            validUntil = validUntil,
            renewAfter = renewAfter,
            authorizedAt = authorizedAt,
            createdAt = NOW - Duration.ofDays(1),
        )

        fun checksummed(owner: Owner) = "0x" + owner.address.drop(2).uppercase()

        fun matching(key: PolymarketSessionKey) = PolymarketSessionSigner(
            address = key.address,
            scopes = key.scopes,
            validUntil = key.validUntil,
        )

        fun snapshot(
            keys: List<PolymarketSessionKey>,
            signers: List<PolymarketSessionSigner>? = emptyList(),
            localAddress: String? = Owner.LOCAL.address,
        ) = PolymarketSessionKeySnapshot(
            sessionKeys = keys,
            localKeyAddress = localAddress,
            deviceId = DEVICE_ID,
            signers = signers,
            now = NOW,
        )

        fun checked(
            foreign: List<PolymarketSessionSigner> = emptyList(),
            missing: Set<String> = emptySet(),
        ) = Checked(foreignSigners = foreign, missingOnExchange = missing, listedSigners = emptySet())
    }
}