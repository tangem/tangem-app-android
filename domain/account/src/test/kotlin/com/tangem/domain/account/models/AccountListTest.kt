package com.tangem.domain.account.models

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth
import com.tangem.domain.models.TokensGroupType
import com.tangem.domain.models.TokensSortType
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.account.AccountName
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.domain.models.account.DerivationIndex
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.mockk
import com.tangem.test.mock.MockAccounts.createAccount
import com.tangem.test.mock.MockAccounts.createAccountList
import com.tangem.test.mock.MockAccounts.createAccounts
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import io.mockk.every

/**
[REDACTED_AUTHOR]
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AccountListTest {

    @Test
    fun mainAccount() {
        // Act
        val actual = MockAccounts.onlyMainAccount.mainAccount

        // Assert
        val expected = Account.Personal.createMainAccount(userWalletId = userWalletId)
        Truth.assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun canAddMoreAccounts() {
        // Arrange
        val accountList = createAccountList(activeAccounts = 2)

        val fullAccountList = MockAccounts.fullAccountList

        // Act & Assert
        Truth.assertThat(accountList.canAddMoreCryptoAccounts).isTrue()
        Truth.assertThat(fullAccountList.canAddMoreCryptoAccounts).isFalse()
    }

    @Test
    fun `GIVEN personal cap reached WHEN canAddMoreJointAccounts THEN joint cap is unaffected`() {
        // Arrange
        val accountList = MockAccounts.fullAccountList

        // Act & Assert
        Truth.assertThat(accountList.canAddMoreCryptoAccounts).isFalse()
        Truth.assertThat(accountList.canAddMoreJointAccounts).isTrue()
    }

    @Test
    fun `GIVEN joint cap reached WHEN canAddMoreCryptoAccounts THEN personal cap is unaffected`() {
        // Arrange
        val accountList = MockAccounts.fullJointAccountList

        // Act & Assert
        Truth.assertThat(accountList.canAddMoreJointAccounts).isFalse()
        Truth.assertThat(accountList.canAddMoreCryptoAccounts).isTrue()
    }

    @Test
    fun activeAccounts() {
        // Arrange
        val accountList = createAccountList(activeAccounts = 5, totalAccounts = 10)

        // Act & Assert
        val expected = 5
        Truth.assertThat(accountList.activeAccounts).isEqualTo(expected)
    }

    @Test
    fun `GIVEN joint accounts with duplicate names WHEN create THEN list is valid`() {
        // Arrange
        val accounts = listOf(
            Account.Personal.createMainAccount(userWalletId),
            MockAccounts.createJointAccount(ownerKeyIndex = 0, name = "Family"),
            MockAccounts.createJointAccount(ownerKeyIndex = 1, name = "Family"),
        )

        // Act
        val actual = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
            totalJointAccounts = 2,
        )

        // Assert
        Truth.assertThat(actual.isRight()).isTrue()
    }

    @Test
    fun `GIVEN full crypto limit and a joint WHEN create THEN joint does not consume the limit`() {
        // Arrange
        val accounts = createAccounts(count = 20) + MockAccounts.createJointAccount(ownerKeyIndex = 0)

        // Act
        val actual = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
            totalJointAccounts = 1,
        )

        // Assert
        Truth.assertThat(actual.isRight()).isTrue()
    }

    @Test
    fun `GIVEN more joint rows than the counter WHEN create THEN the list is refused`() {
        // Arrange
        val accounts = listOf(
            Account.Personal.createMainAccount(userWalletId),
            MockAccounts.createJointAccount(ownerKeyIndex = 0),
            MockAccounts.createJointAccount(ownerKeyIndex = 1),
        )

        // Act
        val actual = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
            totalJointAccounts = 1,
        )

        // Assert
        Truth.assertThat(actual.leftOrNull()).isEqualTo(AccountList.Error.TotalJointAccountsLessThanActive)
    }

    @Test
    fun `GIVEN archived joint accounts WHEN create THEN the counter may exceed the rows`() {
        // Arrange
        val accounts = listOf(
            Account.Personal.createMainAccount(userWalletId),
            MockAccounts.createJointAccount(ownerKeyIndex = 0),
        )

        // Act
        val actual = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
            totalJointAccounts = 5,
        )

        // Assert
        Truth.assertThat(actual.isRight()).isTrue()
    }

    @Test
    fun `GIVEN a joint account WHEN added THEN it counts against the joint counter alone`() {
        // Arrange
        val accountList = AccountList(
            userWalletId = userWalletId,
            accounts = listOf(Account.Personal.createMainAccount(userWalletId)),
            totalAccounts = 1,
            totalArchivedAccounts = 0,
        ).getOrNull()!!

        // Act
        val actual = (accountList + MockAccounts.createJointAccount(ownerKeyIndex = 0)).getOrNull()!!

        // Assert
        Truth.assertThat(actual.totalJointAccounts).isEqualTo(1)
        Truth.assertThat(actual.totalAccounts).isEqualTo(1)
    }

    @Test
    fun `GIVEN a joint account in the list WHEN removed THEN the joint counter follows it`() {
        // Arrange
        val joint = MockAccounts.createJointAccount(ownerKeyIndex = 0)
        val accountList = AccountList(
            userWalletId = userWalletId,
            accounts = listOf(Account.Personal.createMainAccount(userWalletId), joint),
            totalAccounts = 1,
            totalArchivedAccounts = 0,
            totalJointAccounts = 1,
        ).getOrNull()!!

        // Act
        val actual = (accountList - joint).getOrNull()!!

        // Assert
        Truth.assertThat(actual.totalJointAccounts).isEqualTo(0)
        Truth.assertThat(actual.totalAccounts).isEqualTo(1)
    }

    @Test
    fun `GIVEN list with a joint account WHEN withAccounts THEN counters are kept and accounts replaced`() {
        // Arrange
        val joint = MockAccounts.createJointAccount(ownerKeyIndex = 0)
        val main = Account.Personal.createMainAccount(userWalletId)
        val accountList = AccountList(
            userWalletId = userWalletId,
            accounts = listOf(main, joint),
            totalAccounts = 3,
            totalArchivedAccounts = 2,
            totalJointAccounts = 1,
        ).getOrNull()!!

        // Act
        val actual = accountList.withAccounts(
            accounts = listOf(joint, main),
            sortType = TokensSortType.BALANCE,
            groupType = TokensGroupType.NETWORK,
        )

        // Assert
        val expected = AccountList(
            userWalletId = userWalletId,
            accounts = listOf(joint, main),
            totalAccounts = 3,
            totalArchivedAccounts = 2,
            totalJointAccounts = 1,
            sortType = TokensSortType.BALANCE,
            groupType = TokensGroupType.NETWORK,
        )
        Truth.assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN joint account with currencies WHEN flattenCurrencies THEN joint currencies are excluded`() {
        // Arrange
        val jointCurrency = mockk<CryptoCurrency>()
        val accounts = listOf(
            Account.Personal.createMainAccount(userWalletId),
            MockAccounts.createJointAccount(ownerKeyIndex = 0, cryptoCurrencies = listOf(jointCurrency)),
        )
        val accountList = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
            totalJointAccounts = 1,
        ).getOrNull()!!

        // Act
        val actual = accountList.flattenCurrencies()

        // Assert
        Truth.assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN collectibles account WHEN flattenCurrencies THEN it contributes no currencies`() {
        // Arrange
        val currency = mockk<CryptoCurrency>()
        val accounts = listOf(
            Account.Personal.createMainAccount(userWalletId, cryptoCurrencies = listOf(currency)),
            Account.Collectibles(userWalletId),
        )
        val accountList = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
        ).getOrNull()!!

        // Act
        val actual = accountList.flattenCurrencies()

        // Assert
        Truth.assertThat(actual).containsExactly(currency)
    }

    @Test
    fun `GIVEN joint account with currencies WHEN flattenMapCurrencies THEN joint currencies are keyed by its account`() {
        // Arrange
        val jointCurrency = mockk<CryptoCurrency> { every { id } returns mockk() }
        val joint = MockAccounts.createJointAccount(ownerKeyIndex = 0, cryptoCurrencies = listOf(jointCurrency))
        val accounts = listOf(Account.Personal.createMainAccount(userWalletId), joint)
        val accountList = AccountList(
            userWalletId = userWalletId,
            accounts = accounts,
            totalAccounts = accounts.size,
            totalArchivedAccounts = 0,
            totalJointAccounts = 1,
        ).getOrNull()!!

        // Act
        val actual = accountList.flattenMapCurrencies()

        // Assert
        Truth.assertThat(actual).containsExactly(joint.accountId to jointCurrency.id, jointCurrency)
    }

    @Test
    fun empty() {
        // Act
        val actual = AccountList.empty(userWalletId)

        // Assert
        val expected = MockAccounts.onlyMainAccount

        // Assert
        Truth.assertThat(actual).isEqualTo(expected)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Create {

        @Test
        fun `invoke with non default sort and group types`() {
            // Arrange
            val accounts = createAccounts(count = 5)
            val sortType = TokensSortType.BALANCE
            val groupType = TokensGroupType.NETWORK

            // Act
            val actual = AccountList(
                userWalletId = userWalletId,
                accounts = accounts,
                totalAccounts = accounts.size,
                totalArchivedAccounts = 0,
                sortType = sortType,
                groupType = groupType,
            )

            // Assert
            val expected = AccountList(
                userWalletId = userWalletId,
                accounts = accounts,
                totalAccounts = accounts.size,
                totalArchivedAccounts = 0,
                sortType = sortType,
                groupType = groupType,
            )
            Truth.assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN accounts named like the special ones WHEN invoke THEN list is created`() {
            // Arrange
            val accounts = listOf(
                Account.Personal.createMainAccount(userWalletId),
                createAccount(name = "Payment", derivationIndex = 1),
                createAccount(name = "Money", derivationIndex = 2),
                Account.Payment(userWalletId),
                Account.Money(userWalletId),
            )

            // Act
            val actual = AccountList(
                userWalletId = userWalletId,
                accounts = accounts,
                totalAccounts = 3,
                totalArchivedAccounts = 0,
            )

            // Assert
            Truth.assertThat(actual.getOrNull()?.accounts).containsExactlyElementsIn(accounts).inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun invoke(model: CreateTestModel) {
            // Act
            val actual = AccountList(
                userWalletId = userWalletId,
                accounts = model.accounts,
                totalAccounts = model.totalAccounts,
                totalArchivedAccounts = 0,
                totalJointAccounts = model.totalJointAccounts,
            )

            // Assert
            Truth.assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            CreateTestModel(
                accounts = emptyList(),
                expected = AccountList.Error.EmptyAccountsList.left(),
            ),
            CreateTestModel(
                accounts = createAccounts(count = 21),
                expected = AccountList.Error.ExceedsMaxAccountsCount.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    Account.Personal.createMainAccount(userWalletId),
                    Account.Money(userWalletId),
                    Account.Money(userWalletId, MoneyAccountCurrency.EUR),
                    Account.Money(userWalletId),
                ),
                expected = AccountList.Error.ExceedsMaxMoneyAccountsCount.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    Account.Personal.createMainAccount(userWalletId),
                    Account.Prediction(userWalletId),
                    Account.Prediction(userWalletId),
                ),
                expected = AccountList.Error.ExceedsMaxPredictionAccountsCount.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    Account.Personal.createMainAccount(userWalletId),
                    Account.Collectibles(userWalletId),
                    Account.Collectibles(userWalletId),
                ),
                expected = AccountList.Error.ExceedsMaxCollectiblesAccountsCount.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    createAccount(derivationIndex = 1),
                ),
                expected = AccountList.Error.MainAccountNotFound.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    Account.Personal.createMainAccount(userWalletId),
                    Account.Personal.createMainAccount(userWalletId).copy(
                        icon = CryptoPortfolioIcon.ofDefaultCustomAccount(),
                    ),
                ),
                expected = AccountList.Error.ExceedsMaxMainAccountsCount.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    createAccount(derivationIndex = 0),
                    createAccount(derivationIndex = 1),
                    createAccount(derivationIndex = 1),
                ),
                expected = AccountList.Error.DuplicateAccountIds.left(),
            ),
            CreateTestModel(
                accounts = listOf(
                    createAccount(name = "Name", derivationIndex = 0),
                    createAccount(name = "Name", derivationIndex = 1),
                ),
                expected = AccountList.Error.DuplicateAccountNames.left(),
            ),
            CreateTestModel(
                accounts = createAccounts(count = 2),
                totalAccounts = 1,
                expected = AccountList.Error.TotalAccountsLessThanActive.left(),
            ),
            // The backend counts joint accounts separately, in `totalJointAccounts`, so a wallet with one crypto
            // and one joint account arrives as `totalAccounts = 1` with two rows. Comparing the counter with the
            // whole list rejected such a wallet outright and left the producer retrying the same failure forever
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val jointAccount = MockAccounts.createJointAccount(ownerKeyIndex = 0)

                CreateTestModel(
                    accounts = listOf(mainAccount, jointAccount),
                    totalAccounts = 1,
                    totalJointAccounts = 1,
                    expected = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount, jointAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                        totalJointAccounts = 1,
                    ),
                )
            },
            createAccountList(activeAccounts = 1).let {
                CreateTestModel(
                    accounts = it.accounts,
                    expected = it.right(),
                )
            },
            createAccountList(activeAccounts = 20).let {
                CreateTestModel(
                    accounts = it.accounts,
                    expected = it.right(),
                )
            },
        )
    }

    data class CreateTestModel(
        val accounts: List<Account>,
        val totalAccounts: Int = accounts.size,
        val totalJointAccounts: Int = accounts.count { it is Account.Joint },
        val expected: Either<AccountList.Error, AccountList>,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Plus {

        @Test
        fun `GIVEN account named Payment WHEN plus payment account THEN list is created`() {
            // Arrange
            val mainAccount = Account.Personal.createMainAccount(userWalletId)
            val userNamedPayment = createAccount(name = "Payment", derivationIndex = 1)
            val paymentAccount = Account.Payment(userWalletId)
            val initial = AccountList(
                userWalletId = userWalletId,
                accounts = listOf(mainAccount, userNamedPayment),
                totalAccounts = 2,
                totalArchivedAccounts = 0,
            ).getOrNull()!!

            // Act
            val actual = initial + paymentAccount

            // Assert
            Truth.assertThat(actual.getOrNull()?.accounts)
                .containsExactly(mainAccount, userNamedPayment, paymentAccount)
                .inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun invoke(model: PlusTestModel) {
            // Act
            val actual = model.initial.plus(other = model.toAdd)

            // Assert
            Truth.assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            // region Add new account
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val newAccount = createAccount(derivationIndex = 1)

                PlusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toAdd = newAccount,
                    expected = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount, newAccount),
                        totalAccounts = 2,
                        totalArchivedAccounts = 0,
                    ),
                )
            },
            // endregion
            // region Replace existing account
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val newAccount = mainAccount.copy(accountName = AccountName("New Name").getOrNull()!!)

                PlusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toAdd = newAccount,
                    expected = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(newAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ),
                )
            },
            // endregion
            // region MainAccountNotFound
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val newAccount = Account.Personal(
                    accountId = mainAccount.accountId,
                    accountName = mainAccount.accountName,
                    derivationIndex = DerivationIndex(1).getOrNull()!!,
                    icon = mainAccount.icon,
                    cryptoCurrencies = mainAccount.cryptoCurrencies,
                )

                PlusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toAdd = newAccount,
                    expected = AccountList.Error.MainAccountNotFound.left(),
                )
            },
            // endregion
            // region ExceedsMaxMainAccountsCount
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val newAccount = Account.Personal.createMainAccount(UserWalletId("012"))

                PlusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toAdd = newAccount,
                    expected = AccountList.Error.ExceedsMaxMainAccountsCount.left(),
                )
            },
            // endregion
            // region DuplicateAccountNames
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val newAccount = createAccount(derivationIndex = 1).copy(accountName = mainAccount.accountName)

                PlusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toAdd = newAccount,
                    expected = AccountList.Error.DuplicateAccountNames.left(),
                )
            },
            // endregion
            // region ExceedsMaxAccountsCount
            PlusTestModel(
                initial = AccountList(
                    userWalletId = userWalletId,
                    accounts = createAccounts(count = 20),
                    totalAccounts = 20,
                    totalArchivedAccounts = 0,
                ).getOrNull()!!,
                toAdd = createAccount(derivationIndex = 21),
                expected = AccountList.Error.ExceedsMaxAccountsCount.left(),
            ),
            // endregion
            // region ExceedsMaxJointAccountsCount
            PlusTestModel(
                initial = AccountList(
                    userWalletId = userWalletId,
                    accounts = listOf(Account.Personal.createMainAccount(userWalletId)) +
                        MockAccounts.createJointAccounts(count = 20),
                    totalAccounts = 1,
                    totalArchivedAccounts = 0,
                    totalJointAccounts = 20,
                ).getOrNull()!!,
                toAdd = MockAccounts.createJointAccount(ownerKeyIndex = 20),
                expected = AccountList.Error.ExceedsMaxJointAccountsCount.left(),
            ),
            // endregion
        )
    }

    data class PlusTestModel(
        val initial: AccountList,
        val toAdd: Account,
        val expected: Either<AccountList.Error, AccountList>,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Minus {

        @ParameterizedTest
        @ProvideTestModels
        fun invoke(model: MinusTestModel) {
            // Act
            val actual = model.initial.minus(model.toRemove)

            // Assert
            Truth.assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            // region Remove existing account
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val secondaryAccount = createAccount(derivationIndex = 2)

                MinusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount, secondaryAccount),
                        totalAccounts = 2,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toRemove = secondaryAccount,
                    expected = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ),
                )
            },
            // endregion
            // region Remove unexisting account
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val notInList = createAccount(derivationIndex = 3)

                val accountList = AccountList(
                    userWalletId = userWalletId,
                    accounts = listOf(mainAccount),
                    totalAccounts = 1,
                    totalArchivedAccounts = 0,
                )

                MinusTestModel(
                    initial = accountList.getOrNull()!!,
                    toRemove = notInList,
                    expected = accountList,
                )
            },
            // endregion
            // region EmptyAccountsList
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)

                MinusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount),
                        totalAccounts = 1,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toRemove = mainAccount,
                    expected = AccountList.Error.EmptyAccountsList.left(),
                )
            },
            // endregion
            // region MainAccountNotFound
            run {
                val mainAccount = Account.Personal.createMainAccount(userWalletId)
                val secondaryAccount = createAccount(derivationIndex = 2)

                MinusTestModel(
                    initial = AccountList(
                        userWalletId = userWalletId,
                        accounts = listOf(mainAccount, secondaryAccount),
                        totalAccounts = 2,
                        totalArchivedAccounts = 0,
                    ).getOrNull()!!,
                    toRemove = mainAccount,
                    expected = AccountList.Error.MainAccountNotFound.left(),
                )
            },
            // endregion
        )
    }

    data class MinusTestModel(
        val initial: AccountList,
        val toRemove: Account,
        val expected: Either<AccountList.Error, AccountList>,
    )

    private companion object {

        val userWalletId = MockAccounts.userWalletId
    }
}