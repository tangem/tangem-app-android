package com.tangem.features.txhistory.joint.operation.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointOperationSignerState
import com.tangem.domain.jointaccount.model.JointOperationSignerState.Answer
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.joint.operation.model.JointOperationFiat
import com.tangem.features.txhistory.joint.operation.model.JointOperationRecipient
import com.tangem.features.txhistory.joint.operation.model.JointOperationSnapshot
import com.tangem.features.txhistory.joint.operation.model.JointOperationState
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions.Outcome
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions.Progress
import com.tangem.features.txhistory.joint.operation.ui.state.JointOperationUM
import com.tangem.features.txhistory.model.ResolvedOwner
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointOperationContentFactoryTest {

    private val inFlightConverter: JointOperationUMConverter = mockk()
    private val convertedOperation: TxHistoryDetailsUM.SingleAsset = mockk()
    private val converterInput = slot<JointOperationUMConverter.Input>()

    private val factory = JointOperationContentFactory(
        currency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum),
        isColdWallet = true,
        inFlightConverter = inFlightConverter,
        finishedMenu = { _, _ -> persistentListOf() },
        onCopyAddress = {},
        onSignersClick = {},
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(inFlightConverter)
        every { inFlightConverter.convert(capture(converterInput)) } returns convertedOperation
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN nothing to show of the operation WHEN create THEN no content is built`(model: NoContentModel) {
        // Act
        val actual = factory.create(model.input)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        verify(exactly = 0) { inFlightConverter.convert(any()) }
    }

    private fun provideTestModels() = listOf(
        NoContentModel(
            input = input(snapshot = JointOperationSnapshot.NotSynced),
            expected = JointOperationUM.Loading,
        ),
        NoContentModel(
            input = input(snapshot = JointOperationSnapshot.Unreadable),
            expected = JointOperationUM.Gone,
        ),
        NoContentModel(
            input = input(
                snapshot = JointOperationSnapshot.InFlight(state()),
                actions = JointOperationUserActions(outcome = Outcome.Gone),
            ),
            expected = JointOperationUM.Gone,
        ),
        NoContentModel(
            input = input(snapshot = JointOperationSnapshot.InFlight(state()), recipient = null),
            expected = JointOperationUM.Loading,
        ),
    )

    @Test
    fun `GIVEN an operation collecting signatures WHEN create THEN it is content of the converted operation`() {
        // Arrange
        val state = state()
        val input = input(snapshot = JointOperationSnapshot.InFlight(state))

        // Act
        val actual = factory.create(input)

        // Assert
        assertThat((actual as JointOperationUM.Content).operation).isSameInstanceAs(convertedOperation)
        assertThat(converterInput.captured).isEqualTo(
            JointOperationUMConverter.Input(
                state = state,
                isSigning = false,
                isRefusing = false,
                hasAnswered = false,
                recipient = RECIPIENT,
                isBalanceHidden = false,
                isColdWallet = true,
                fiat = FIAT,
            ),
        )
    }

    @Test
    fun `GIVEN a Yield Mode operation WHEN create THEN content is built without a recipient`() {
        // Arrange
        val state = state(displayed = JointOperationIntent.Yield(yield = YIELD_DISABLE))

        // Act
        val actual = factory.create(input(snapshot = JointOperationSnapshot.InFlight(state), recipient = null))

        // Assert
        assertThat(actual).isInstanceOf(JointOperationUM.Content::class.java)
        assertThat(converterInput.captured.recipient).isNull()
    }

    @Test
    fun `GIVEN the user signed here WHEN create THEN the own answer is shown before the backend returns it`() {
        // Arrange
        val state = state()
        val actions = JointOperationUserActions(outcome = Outcome.Answered(Answer.SIGNED))

        // Act
        factory.create(input(snapshot = JointOperationSnapshot.InFlight(state), actions = actions))

        // Assert
        val captured = converterInput.captured
        assertThat(captured.hasAnswered).isTrue()
        assertThat(captured.state).isEqualTo(state.withOwnAnswer(answeredLocally = Answer.SIGNED))
    }

    @ParameterizedTest
    @MethodSource("provideProgressModels")
    fun `GIVEN an action in progress or an operation on its way out WHEN create THEN its button shows it`(
        model: ProgressModel,
    ) {
        // Act
        factory.create(input(snapshot = model.snapshot, actions = model.actions))

        // Assert
        val captured = converterInput.captured
        assertThat(captured.isSigning to captured.isRefusing).isEqualTo(model.isSigning to model.isRefusing)
    }

    private fun provideProgressModels() = listOf(
        ProgressModel(
            snapshot = JointOperationSnapshot.InFlight(state()),
            actions = JointOperationUserActions(progress = Progress.SIGNING),
            isSigning = true,
            isRefusing = false,
        ),
        ProgressModel(
            snapshot = JointOperationSnapshot.InFlight(state()),
            actions = JointOperationUserActions(progress = Progress.REFUSING),
            isSigning = false,
            isRefusing = true,
        ),
        ProgressModel(
            snapshot = JointOperationSnapshot.InFlight(state()),
            actions = JointOperationUserActions(outcome = Outcome.Deleted),
            isSigning = false,
            isRefusing = true,
        ),
        ProgressModel(
            snapshot = JointOperationSnapshot.InFlight(state = state(), isHeld = true),
            actions = JointOperationUserActions(),
            isSigning = false,
            isRefusing = true,
        ),
        // Two of three declined: a threshold of two is out of reach
        ProgressModel(
            snapshot = JointOperationSnapshot.InFlight(state(otherAnswer = Answer.DECLINED, ownAnswer = Answer.DECLINED)),
            actions = JointOperationUserActions(),
            isSigning = false,
            isRefusing = true,
        ),
    )

    private fun input(
        snapshot: JointOperationSnapshot,
        actions: JointOperationUserActions = JointOperationUserActions(),
        recipient: JointOperationRecipient? = RECIPIENT,
    ) = JointOperationContentFactory.Input(
        snapshot = snapshot,
        actions = actions,
        recipient = recipient,
        isBalanceHidden = false,
        fiat = FIAT,
    )

    private fun state(
        displayed: JointOperationIntent = JointOperationIntent.Transfer(
            transfer = JointTransferIntent.Native(recipient = OTHER, amountWei = BigInteger.TEN.pow(18)),
        ),
        otherAnswer: Answer = Answer.CREATED,
        ownAnswer: Answer = Answer.WAITING,
    ) = JointOperationState(
        account = MockAccounts.createJointAccount(),
        displayed = displayed,
        feeAmount = BigInteger.ZERO,
        feeCurrency = null,
        threshold = 2,
        membersCount = 3,
        signers = listOf(signer(address = OTHER, answer = otherAnswer), signer(address = OWN, answer = ownAnswer)),
        canSign = ownAnswer == Answer.WAITING,
        ownAddress = OWN,
        initiator = OTHER,
        isSending = false,
    )

    private fun signer(address: String, answer: Answer) = JointOperationSignerState(
        member = JointAccount.Member(name = "Isaac", address = address, role = JointAccount.Role.MEMBER),
        answer = answer,
        at = null,
    )

    internal data class NoContentModel(val input: JointOperationContentFactory.Input, val expected: JointOperationUM)

    internal data class ProgressModel(
        val snapshot: JointOperationSnapshot.InFlight,
        val actions: JointOperationUserActions,
        val isSigning: Boolean,
        val isRefusing: Boolean,
    )

    private companion object {
        const val OWN = "0xowner"
        const val OTHER = "0xother"

        val YIELD_DISABLE = JointYieldIntent.Disable(tokenContract = "0xtoken", moduleAddress = "0xmodule")
        val RECIPIENT = JointOperationRecipient(owner = ResolvedOwner.External(address = OTHER), canCreateContact = true)
        val FIAT = JointOperationFiat(
            rate = null,
            appCurrency = AppCurrency(name = "US Dollar", code = "USD", symbol = "$"),
        )
    }
}