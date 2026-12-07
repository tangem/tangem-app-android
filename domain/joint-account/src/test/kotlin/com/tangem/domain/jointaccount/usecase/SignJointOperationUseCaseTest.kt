package com.tangem.domain.jointaccount.usecase

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.jointaccount.safe.SafeCompositionChecker
import com.tangem.domain.jointaccount.safe.SafeDeployment
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.signing.JointOperationSigner
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.verifier.JointAccountCompositionVerifier
import com.tangem.domain.jointaccount.verifier.JointOperationVerifier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SignJointOperationUseCaseTest {

    private val repository: JointAccountRepository = mockk()
    private val signer: JointOperationSigner = mockk()
    private val fetcher: SingleJointAccountListFetcher = mockk()
    private val supplier: SingleJointAccountListSupplier = mockk()
    private val verifier: JointOperationVerifier = mockk()
    private val blockaidGate: JointOperationBlockaidGate = mockk()
    private val ownerAddressResolver: JointOwnerAddressResolver = mockk()
    private val networkReader: JointNetworkReader = mockk()
    private val compositionChecker: SafeCompositionChecker = mockk()
    private val refundReceiverProvider: JointRefundReceiverProvider = mockk()
    private val gasTokenResolver: JointGasTokenResolver = mockk()
    private val compositionVerifier: JointAccountCompositionVerifier = mockk()
    private val supportedNetworksRepository: JointAccountSupportedNetworksRepository = mockk {
        every { getSupportedNetworks() } returns listOf(Network.RawID(value = SUPPORTED_NETWORK))
    }
    private val network: Network = mockk {
        every { id } returns Network.ID(value = SUPPORTED_NETWORK, derivationPath = Network.DerivationPath.None)
    }
    private val unsupportedNetwork: Network = mockk {
        every { id } returns Network.ID(value = "xdai", derivationPath = Network.DerivationPath.None)
    }

    private val useCase = SignJointOperationUseCase(
        repository = repository,
        signer = signer,
        fetcher = fetcher,
        supplier = supplier,
        verifier = verifier,
        blockaidGate = blockaidGate,
        ownerAddressResolver = ownerAddressResolver,
        networkReader = networkReader,
        compositionChecker = compositionChecker,
        refundReceiverProvider = refundReceiverProvider,
        gasTokenResolver = gasTokenResolver,
        compositionVerifier = compositionVerifier,
        supportedNetworksRepository = supportedNetworksRepository,
    )

    private val account = MockAccounts.createJointAccount(ownerKeyIndex = 3)
    private val displayed = JointOperationIntent.Transfer(
        transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
    )
    private val signedOperation = operation(status = JointOperation.Status.PENDING)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            repository,
            signer,
            fetcher,
            supplier,
            verifier,
            blockaidGate,
            ownerAddressResolver,
            networkReader,
            compositionChecker,
            refundReceiverProvider,
            gasTokenResolver,
            compositionVerifier,
        )
        coEvery { fetcher.invoke(params = any()) } returns Unit.right()
        coEvery { compositionVerifier.isVerified(account = any(), jointAccount = any()) } returns true
        coEvery {
            gasTokenResolver.resolve(network = network, address = NATIVE, rawCurrencyId = null)
        } returns SafeGasToken.Coin.right()
        coEvery { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount()))
        coEvery { networkReader.getChainId(network) } returns CHAIN_ID.right()
        coEvery { verifier.verify(any(), any(), any(), any(), any()) } returns Unit.right()
        coEvery { networkReader.getGasPrice(any(), any()) } returns GAS_PRICE.right()
        coEvery { refundReceiverProvider.refundReceiver() } returns REFUND_RECEIVER
        coEvery { compositionChecker.ensureMatches(any(), any(), any(), any(), any()) } returns
            SafeDeployment.DEPLOYED.right()
        coEvery { ownerAddressResolver.resolve(any(), any()) } returns ALICE.right()
        coEvery { blockaidGate.verify(any(), any(), any(), any(), any(), any()) } returns
            JointOperationBlockaidGate.Verdict.Safe
        coEvery { signer.signOperation(any(), any(), any(), any(), any()) } returns SIGNATURE.right()
        coEvery { repository.signOperation(any(), any(), any(), any()) } returns signedOperation.right()
    }

    @Test
    fun `GIVEN the slot holds another operation WHEN sign THEN nothing is signed`() = runTest {
        // Act
        val actual = sign(
            account = account,
            network = network,
            operationId = "another-operation",
            displayed = displayed,
        )

        // Assert
        assertThat(actual).isEqualTo(JointOperationSignError.OperationNotFound.left())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN awaiting operation WHEN sign THEN verify gate sign send fetch in order`() = runTest {
        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual).isEqualTo(signedOperation.right())
        coVerifyOrder {
            verifier.verify(
                jointAccount = jointAccount(),
                operation = operation(),
                displayed = displayed,
                ownerAddress = ALICE,
                refundBounds = JointOperationVerifier.RefundBounds(
                    refundReceiver = REFUND_RECEIVER,
                    networkGasPrice = GAS_PRICE,
                    gasToken = SafeGasToken.Coin,
                ),
            )
            blockaidGate.verify(
                network = network,
                safeTx = operation().safeTx,
                chainId = CHAIN_ID,
                safeAddress = SAFE_ADDRESS,
                ownerAddress = ALICE,
                deployment = SafeDeployment.DEPLOYED,
            )
            signer.signOperation(
                userWalletId = MockAccounts.userWalletId,
                ownerKeyIndex = account.ownerKeyIndex,
                safeTx = operation().safeTx,
                chainId = CHAIN_ID,
                safeAddress = SAFE_ADDRESS,
            )
            repository.signOperation(
                userWalletId = MockAccounts.userWalletId,
                operationId = OPERATION_ID,
                safeTx = operation().safeTx,
                signature = SIGNATURE,
            )
            fetcher.invoke(params = SingleJointAccountListFetcher.Params(MockAccounts.userWalletId))
        }
    }

    @Test
    fun `GIVEN gas token outside smart gas WHEN sign THEN refund mismatch before the verifier runs`() = runTest {
        // Arrange
        coEvery {
            gasTokenResolver.resolve(network = network, address = NATIVE, rawCurrencyId = null)
        } returns null.right()

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        val expected = JointOperationSignError.VerificationFailed(
            reason = JointOperationSignError.VerificationFailed.Reason.REFUND_MISMATCH,
        )
        assertThat(actual).isEqualTo(expected.left())
        coVerify(exactly = 0) { verifier.verify(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN token refund WHEN sign THEN quote id of this network token found by unprefixed address`() =
        runTest {
            // Arrange
            val otherNetwork: Network = mockk()
            val usdcHere = usdc(network = network, rawId = "usd-coin")
            val sameAddressElsewhere = usdc(network = otherNetwork, rawId = "bridged-usdc")
            val tokenAccount = MockAccounts.createJointAccount(
                ownerKeyIndex = 3,
                cryptoCurrencies = listOf(sameAddressElsewhere, usdcHere),
            )
            val tokenOperation = operation(gasToken = USDC.removePrefix(prefix = "0x").uppercase())
            coEvery { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
                flowOf(listOf(jointAccount(inFlightOperations = mapOf(CHAIN_ID to tokenOperation))))
            coEvery { gasTokenResolver.resolve(network, tokenOperation.safeTx.gasToken, any()) } returns
                SafeGasToken.Coin.right()

            // Act
            sign(account = tokenAccount, network = network, operationId = OPERATION_ID, displayed = displayed)

            // Assert
            coVerify(exactly = 1) {
                gasTokenResolver.resolve(
                    network = network,
                    address = tokenOperation.safeTx.gasToken,
                    rawCurrencyId = CryptoCurrency.RawID("usd-coin"),
                )
            }
        }

    @Test
    fun `GIVEN verifier blocks WHEN sign THEN the signer is never reached`() = runTest {
        // Arrange
        val reason = JointOperationSignError.VerificationFailed(
            reason = JointOperationSignError.VerificationFailed.Reason.PAYLOAD_MISMATCH,
        )
        coEvery { verifier.verify(any(), any(), any(), any(), any()) } returns reason.left()

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual).isEqualTo(reason.left())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.signOperation(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN the composition does not verify WHEN sign THEN nothing is verified or signed`() = runTest {
        // Arrange
        coEvery { compositionVerifier.isVerified(account = any(), jointAccount = any()) } returns false

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual).isEqualTo(
            JointOperationSignError.VerificationFailed(
                reason = JointOperationSignError.VerificationFailed.Reason.COMPOSITION_MISMATCH,
            ).left(),
        )
        coVerify(exactly = 0) { verifier.verify(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a blockaid verdict WHEN prepare THEN it is handed back with the operation and nothing is signed`(
        verdict: JointOperationBlockaidGate.Verdict,
    ) = runTest {
        // Arrange
        coEvery { blockaidGate.verify(any(), any(), any(), any(), any(), any()) } returns verdict

        // Act
        val actual = useCase.prepare(account, network, OPERATION_ID, displayed)

        // Assert
        assertThat(actual).isEqualTo(prepared(verdict = verdict).right())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    private fun provideTestModels() = listOf(
        JointOperationBlockaidGate.Verdict.Safe,
        JointOperationBlockaidGate.Verdict.Warning,
        JointOperationBlockaidGate.Verdict.Malicious,
        JointOperationBlockaidGate.Verdict.NoVerdict(JointOperationBlockaidGate.Verdict.NoVerdict.Reason.ERROR),
        JointOperationBlockaidGate.Verdict.NoVerdict(JointOperationBlockaidGate.Verdict.NoVerdict.Reason.TIMEOUT),
        JointOperationBlockaidGate.Verdict.NoVerdict(
            JointOperationBlockaidGate.Verdict.NoVerdict.Reason.UNSUPPORTED_NETWORK,
        ),
    )

    @Test
    fun `GIVEN a prepared operation WHEN submit THEN it is signed and sent without another check`() = runTest {
        // Act
        val actual = useCase.submit(prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Warning))

        // Assert
        assertThat(actual).isEqualTo(signedOperation.right())
        coVerify(exactly = 0) { blockaidGate.verify(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { verifier.verify(any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { signer.signOperation(any(), any(), safeTx = operation().safeTx, any(), any()) }
    }

    @Test
    fun `GIVEN a malicious prepared operation WHEN submit THEN Malicious and nothing is signed`() = runTest {
        // Act
        val actual = useCase.submit(prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Malicious))

        // Assert
        assertThat(actual).isEqualTo(JointOperationSignError.Malicious.left())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.signOperation(any(), any(), any(), any()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LostAnswer {

        private val lostAnswer = JointOperationSignError.Failed(cause = IllegalStateException("503"))
        private val ownSignature = JointOperation.MemberSignature(
            address = ALICE.uppercase(),
            state = JointOperation.MemberSignature.State.SIGNED,
            at = null,
        )

        @ParameterizedTest
        @ProvideTestModels
        fun submit(model: LostAnswerModel) = runTest {
            // Arrange
            coEvery { repository.signOperation(any(), any(), any(), any()) } returns lostAnswer.left()
            coEvery { repository.getStoredJointAccounts(MockAccounts.userWalletId) } returns
                listOf(jointAccount(inFlightOperations = model.refreshedSlot))

            // Act
            val actual = useCase.submit(prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe))

            // Assert
            assertThat(actual).isEqualTo(model.expected)
            coVerify(exactly = 1) { fetcher.invoke(params = any()) }
        }

        private fun provideTestModels(): List<LostAnswerModel> {
            val counted = operation().copy(signatures = listOf(ownSignature))
            val otherMemberOnly = operation().copy(signatures = listOf(ownSignature.copy(address = RECIPIENT)))
            val declined = operation().copy(
                signatures = listOf(ownSignature.copy(state = JointOperation.MemberSignature.State.DECLINED)),
            )

            return listOf(
                LostAnswerModel(
                    name = "the operation carries this member's signature",
                    refreshedSlot = mapOf(CHAIN_ID to counted),
                    expected = counted.right(),
                ),
                LostAnswerModel(
                    name = "the operation already left the slot",
                    refreshedSlot = emptyMap(),
                    expected = null.right(),
                ),
                LostAnswerModel(
                    name = "another operation took the slot",
                    refreshedSlot = mapOf(CHAIN_ID to counted.copy(operationId = "another")),
                    expected = null.right(),
                ),
                LostAnswerModel(
                    name = "the operation still waits without this member's signature",
                    refreshedSlot = mapOf(CHAIN_ID to otherMemberOnly),
                    expected = lostAnswer.left(),
                ),
                LostAnswerModel(
                    name = "this member's vote is a decline",
                    refreshedSlot = mapOf(CHAIN_ID to declined),
                    expected = lostAnswer.left(),
                ),
            )
        }

        @Test
        fun `GIVEN the answer is lost and the list cannot be refreshed WHEN submit THEN the failure is shown`() =
            runTest {
                // Arrange
                coEvery { repository.signOperation(any(), any(), any(), any()) } returns lostAnswer.left()
                coEvery { fetcher.invoke(params = any()) } returns IllegalStateException("offline").left()

                // Act
                val actual = useCase.submit(prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe))

                // Assert
                assertThat(actual).isEqualTo(lostAnswer.left())
            }

        @ParameterizedTest
        @EnumSource(RefusedBy::class)
        fun `GIVEN the backend refuses the signature WHEN submit THEN its answer is kept and nothing is re-read`(
            refusal: RefusedBy,
        ) = runTest {
            // Arrange
            coEvery { repository.signOperation(any(), any(), any(), any()) } returns refusal.error.left()

            // Act
            val actual = useCase.submit(prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe))

            // Assert
            assertThat(actual).isEqualTo(refusal.error.left())
            coVerify(exactly = 0) { fetcher.invoke(params = any()) }
        }
    }

    enum class RefusedBy(val error: JointOperationSignError) {
        NOT_FOUND(JointOperationSignError.OperationNotFound),
        THRESHOLD_REACHED(JointOperationSignError.ThresholdReached),
    }

    data class LostAnswerModel(
        val name: String,
        val refreshedSlot: Map<Long, JointOperation>,
        val expected: Either<JointOperationSignError, JointOperation?>,
    ) {
        override fun toString(): String = name
    }

    /** The local checks pass on the composition the app knows; the deployed Safe is the second opinion */
    @Test
    fun `GIVEN the deployed safe answers another composition WHEN sign THEN nothing is signed`() = runTest {
        // Arrange
        coEvery { compositionChecker.ensureMatches(any(), any(), any(), any(), any()) } returns
            JointOperationCreateError.CompositionMismatch.left()

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual).isEqualTo(
            JointOperationSignError.VerificationFailed(
                reason = JointOperationSignError.VerificationFailed.Reason.COMPOSITION_MISMATCH,
            ).left(),
        )
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN the composition is checked WHEN sign THEN it is checked against the account the app knows`() =
        runTest {
            // Act
            sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

            // Assert
            coVerify(exactly = 1) {
                compositionChecker.ensureMatches(
                    userWalletId = MockAccounts.userWalletId,
                    network = network,
                    safeAddress = SAFE_ADDRESS,
                    owners = jointAccount().members.map { it.address },
                    threshold = jointAccount().threshold,
                )
            }
        }

    @Test
    fun `GIVEN a safe not deployed yet WHEN prepare THEN blockaid is asked about the first operation`() = runTest {
        // Arrange
        coEvery { compositionChecker.ensureMatches(any(), any(), any(), any(), any()) } returns
            SafeDeployment.NOT_DEPLOYED.right()

        // Act
        sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        coVerify(exactly = 1) {
            blockaidGate.verify(any(), any(), any(), any(), any(), deployment = SafeDeployment.NOT_DEPLOYED)
        }
    }

    @Test
    fun `GIVEN no safe address WHEN sign THEN the safe address check fails before anything is signed`() = runTest {
        // Arrange
        coEvery { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount(safeAddress = null)))

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        val expected = JointOperationSignError.VerificationFailed(
            reason = JointOperationSignError.VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH,
        )
        assertThat(actual).isEqualTo(expected.left())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN owner key not derived WHEN sign THEN verification fails before the verifier runs`() = runTest {
        // Arrange
        coEvery { ownerAddressResolver.resolve(any(), any()) } returns null.right()

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        val expected = JointOperationSignError.VerificationFailed(
            reason = JointOperationSignError.VerificationFailed.Reason.OWNER_KEY_NOT_DERIVED,
        )
        assertThat(actual).isEqualTo(expected.left())
        coVerify(exactly = 0) { verifier.verify(any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { ownerAddressResolver.resolve(any(), any()) }
    }

    @Test
    fun `GIVEN owner address resolver fails WHEN sign THEN Failed with the cause instead of a key error`() =
        runTest {
            // Arrange
            val cause = IllegalStateException("derived keys storage unavailable")
            coEvery { ownerAddressResolver.resolve(any(), any()) } returns cause.left()

            // Act
            val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

            // Assert
            assertThat(actual).isEqualTo(JointOperationSignError.Failed(cause = cause).left())
            coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN a network outside the supported list WHEN sign THEN Failed and nothing is verified or signed`() =
        runTest {
            // Act
            val actual = sign(
                account = account,
                network = unsupportedNetwork,
                operationId = OPERATION_ID,
                displayed = displayed,
            )

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(JointOperationSignError.Failed::class.java)
            coVerify(exactly = 0) { verifier.verify(any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN no in-flight operation WHEN sign THEN OperationNotFound`() = runTest {
        // Arrange
        coEvery { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount(inFlightOperations = emptyMap())))

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual).isEqualTo(JointOperationSignError.OperationNotFound.left())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN operation status unknown WHEN sign THEN Failed and nothing is signed`() = runTest {
        // Arrange
        coEvery { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(
                listOf(
                    jointAccount(
                        inFlightOperations = mapOf(
                            CHAIN_ID to operation(status = JointOperation.Status.UNKNOWN),
                        ),
                    ),
                ),
            )

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(JointOperationSignError.Failed::class.java)
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN operation already pending WHEN sign THEN ThresholdReached`() = runTest {
        // Arrange
        coEvery { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(
                listOf(
                    jointAccount(
                        inFlightOperations = mapOf(
                            CHAIN_ID to operation(status = JointOperation.Status.PENDING),
                        ),
                    ),
                ),
            )

        // Act
        val actual = sign(account = account, network = network, operationId = OPERATION_ID, displayed = displayed)

        // Assert
        assertThat(actual).isEqualTo(JointOperationSignError.ThresholdReached.left())
        coVerify(exactly = 0) { signer.signOperation(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a Yield Mode operation WHEN prepare THEN it is verified against the module read from the network`() =
        runTest {
            // Arrange
            val yield = JointOperationIntent.Yield(
                yield = JointYieldIntent.Disable(tokenContract = USDC, moduleAddress = YIELD_MODULE),
            )
            coEvery { networkReader.getYieldModuleAddress(MockAccounts.userWalletId, network) } returns
                YIELD_MODULE.right()
            coEvery { networkReader.getYieldFactoryAddress(MockAccounts.userWalletId, network) } returns
                YIELD_FACTORY.right()
            coEvery { verifier.verify(any(), any(), any(), any(), any(), any()) } returns Unit.right()

            // Act
            val actual = useCase.prepare(
                account = account,
                network = network,
                operationId = OPERATION_ID,
                displayed = yield,
            )

            // Assert
            assertThat(actual.isRight()).isTrue()
            coVerify(exactly = 1) {
                verifier.verify(
                    jointAccount = jointAccount(),
                    operation = operation(),
                    displayed = yield,
                    ownerAddress = ALICE,
                    refundBounds = any(),
                    yieldBounds = JointOperationVerifier.YieldBounds(
                        moduleAddress = YIELD_MODULE,
                        factoryAddress = YIELD_FACTORY,
                        maxNetworkFee = null,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN a transfer closed by a withdraw of the fee WHEN prepare THEN it is verified against the module`() =
        runTest {
            // Arrange
            val transfer = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = ALICE, amountWei = BigInteger.ONE),
                feeWithdraw = JointYieldIntent.Withdraw(
                    tokenContract = USDC,
                    moduleAddress = YIELD_MODULE,
                    amountWei = BigInteger.TEN,
                ),
            )
            coEvery { networkReader.getYieldModuleAddress(MockAccounts.userWalletId, network) } returns
                YIELD_MODULE.right()
            coEvery { networkReader.getYieldFactoryAddress(MockAccounts.userWalletId, network) } returns
                YIELD_FACTORY.right()
            coEvery { verifier.verify(any(), any(), any(), any(), any(), any()) } returns Unit.right()

            // Act
            val actual = useCase.prepare(
                account = account,
                network = network,
                operationId = OPERATION_ID,
                displayed = transfer,
            )

            // Assert
            assertThat(actual.isRight()).isTrue()
            coVerify(exactly = 1) {
                verifier.verify(
                    jointAccount = jointAccount(),
                    operation = operation(),
                    displayed = transfer,
                    ownerAddress = ALICE,
                    refundBounds = any(),
                    yieldBounds = JointOperationVerifier.YieldBounds(
                        moduleAddress = YIELD_MODULE,
                        factoryAddress = YIELD_FACTORY,
                        maxNetworkFee = null,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN the module cannot be read WHEN prepare a Yield Mode operation THEN Failed and nothing is verified`() =
        runTest {
            // Arrange
            val error = IllegalStateException("rpc")
            coEvery { networkReader.getYieldModuleAddress(MockAccounts.userWalletId, network) } returns error.left()

            // Act
            val actual = useCase.prepare(
                account = account,
                network = network,
                operationId = OPERATION_ID,
                displayed = JointOperationIntent.Yield(
                    yield = JointYieldIntent.Disable(tokenContract = USDC, moduleAddress = YIELD_MODULE),
                ),
            )

            // Assert
            assertThat(actual).isEqualTo(JointOperationSignError.Failed(cause = error).left())
            coVerify(exactly = 0) { verifier.verify(any(), any(), any(), any(), any(), any()) }
        }

    private suspend fun sign(
        account: Account.Joint,
        network: Network,
        operationId: String,
        displayed: JointOperationIntent,
    ): Either<JointOperationSignError, JointOperation?> = useCase
        .prepare(account = account, network = network, operationId = operationId, displayed = displayed)
        .flatMap { prepared -> useCase.submit(prepared = prepared) }

    private fun prepared(verdict: JointOperationBlockaidGate.Verdict) = PreparedJointOperation.Signing(
        account = account,
        network = network,
        safeTx = operation().safeTx,
        verdict = verdict,
        operationId = OPERATION_ID,
        chainId = CHAIN_ID,
        safeAddress = SAFE_ADDRESS,
    )

    private fun jointAccount(
        inFlightOperations: Map<Long, JointOperation> = mapOf(CHAIN_ID to operation(gasToken = NATIVE)),
        safeAddress: String? = SAFE_ADDRESS,
    ): JointAccount = JointAccount(
        cryptoAccountId = account.accountId.value,
        membersCount = 2,
        threshold = 2,
        safeAddress = safeAddress,
        status = JointAccount.Status.ACTIVE,
        members = listOf(
            JointAccount.Member(name = "Alice", address = ALICE, role = JointAccount.Role.CREATOR),
        ),
        source = StatusSource.ACTUAL,
        inFlightOperations = inFlightOperations,
    )

    private fun operation(
        status: JointOperation.Status = JointOperation.Status.AWAITING_SIGNATURES,
        gasToken: String = NATIVE,
    ): JointOperation = JointOperation(
        operationId = OPERATION_ID,
        chainId = CHAIN_ID,
        safeTx = SafeTx(
            to = RECIPIENT,
            value = AMOUNT,
            data = "0x",
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger("150000"),
            baseGas = BigInteger("110000"),
            gasPrice = BigInteger("60000000000"),
            gasToken = gasToken,
            refundReceiver = "0x0000000000000000000000000000000000000000",
            nonce = BigInteger.ZERO,
        ),
        status = status,
        initiator = ALICE,
        signatures = emptyList(),
    )

    private fun usdc(network: Network, rawId: String) = CryptoCurrency.Token(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId(rawId = "polygon-pos"),
            suffix = CryptoCurrency.ID.Suffix.RawID(rawId = rawId, contractAddress = USDC),
        ),
        network = network,
        name = "USD Coin",
        symbol = "USDC",
        decimals = 6,
        iconUrl = null,
        isCustom = false,
        contractAddress = USDC,
    )

    private companion object {
        const val SUPPORTED_NETWORK = "ethereum"
        const val NATIVE = "0x0000000000000000000000000000000000000000"
        const val USDC = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
        const val ALICE = "0x7e5f4552091a69125d5dfcb7b8c2659029395bdf"
        const val RECIPIENT = "0x1111111111111111111111111111111111111111"
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
        const val SIGNATURE = "0xdeadbeef"
        const val OPERATION_ID = "3f1a2b4c-5d6e-7f80-91a2-b3c4d5e6f708"
        const val CHAIN_ID = 137L
        const val REFUND_RECEIVER = "0xfee0000000000000000000000000000000000001"
        const val YIELD_MODULE = "0x2222222222222222222222222222222222222222"
        const val YIELD_FACTORY = "0x3333333333333333333333333333333333333333"
        val AMOUNT: BigInteger = BigInteger("1000000000000000000")
        val GAS_PRICE: BigInteger = BigInteger("30000000000")
    }
}