package com.tangem.data.txhistory.csv.blockpit

internal enum class BlockpitCertainty(val title: String) {
    Understood("Понимаю"),
    Assumed("Предполагаю"),
    Unclear("Не понимаю"),
}

internal data class BlockpitRemark(val certainty: BlockpitCertainty, val text: String)

/**
 * The debug texts of the Comment column; `%s` and `%d` are filled by the rule that picks the text. The comment is read
 * from the top: the type of the transaction, how its fee was paid, the structure of the records, the method, and then
 * the remarks that tell what a reader has to know about this transaction in particular.
 */
internal object BlockpitRemarkTexts {

    const val NOT_SIGNED_BY_US = "строки call нет: подписал не наш адрес (чужая транзакция), комиссии у нас нет"
    const val FAILED = "не прошла: активы не двигались, потрачена только комиссия"
    const val CONTRACT_CREATION = "создание контракта, потрачена только комиссия"
    const val SELF_TRANSFER = "перевод самому себе: владелец не меняется, вероятно не облагается"
    const val UNREADABLE_AMOUNT = "сумма одной из ног не прочитана, в колонки не разложено"
    const val SPOOFED_OUTGOING =
        "уходящая нога в чужой транзакции без газлесс-комиссии, метод %s: похоже на подделку события, " +
            "в колонки не включена"

    const val LEGS_UNSORTED = "ног: уходит %d, приходит %d, в колонки не разложено: %s"
    const val LEGS_OVERVIEW = "ног %d: %s"
    const val LEG_OUT = "-%s %s → %s (%s%s)"
    const val LEG_IN = "+%s %s ← %s (%s%s)"
    const val LEG_FEE_MARK = ", комиссия газлесс"

    const val TOKEN_OUT_TRANSFER = "перевод токена %s наружу"
    const val TOKEN_OUT_OTHER = "токен %s уходит по вызову контракта, метод %s: перевод или вклад в протокол"
    const val COIN_OUT_PLAIN = "перевод монеты %s на %s"
    const val COIN_OUT_TAX = "платёж или вывод; если адрес свой, это перенос без налога"
    const val COIN_OUT_CALL = "монета %s уходит в вызов контракта, метод %s"
    const val INCOMING = "поступление %s от %s"
    const val INCOMING_TAX = "перенос со своего адреса или дохода, решает отправитель"
    const val SPAM_TOKEN = "токен %s, репутация %s в Etherscan: возможен спам"

    const val APPROVE = "approve: активы не двигались, только комиссия"
    const val STAKING = "стейкинг: налоговая трактовка зависит от юрисдикции"
    const val YIELD = "yield-модуль: актив уходит в протокол или возвращается, не продажа"
    const val REWARD = "награда: вероятно доход по цене на момент получения"
    const val STAKE_TRANSFER_HINT =
        "в шаблоне Blockpit нет метки Stake Transfer: после импорта заменить метку строки и ту же поставить на " +
            "выходе; liquid staking это Trade, а где Blockpit сам ведёт стейкинг (Solana, NEAR, Algorand, Sui), " +
            "метка не нужна"
    const val DEFI_TRANSFER_HINT =
        "в шаблоне Blockpit нет метки DeFi Transfer: после импорта заменить метку строки и ту же поставить на выходе"
    const val SWAP_GUESS_COLUMNS = "колонки активов заполнены по догадке о свапе: проверить по ногам"
    const val SWAP_ONE_LEG = "обмен виден одним активом: второй, вероятно, токен, которого нет в кошельке"
    const val FEE_PAYMENT_ROW =
        "записано строкой Fee: комиссия в исходящих колонках, колонки комиссии пусты, чтобы не считать её дважды"
    const val CALL_WITHOUT_MOVEMENT = "вызов контракта без движения активов, только комиссия"
    const val METHOD_KNOWN_TO_PROVIDER = "метод %s известен %s, но приложению его смысл неизвестен: по ногам"
    const val METHOD_UNKNOWN = "метод %s неизвестен ни %s, ни приложению"
    const val UNMATCHED = "ни одно правило не подошло: смотри тип, структуру и метод выше"

    const val NO_VALUE = "нет"
    const val PROVIDER_LINE = "Провайдер: %s"
    const val STRUCTURE_LINE = "call: %s, internal: %d, token: %d"
    const val METHOD_LINE = "метод %s, %s: %s"
    const val NO_METHOD_LINE = "метода нет"

    const val UTXO_STRUCTURE_LINE = "входов %d (своих %d), выходов %d (своих %d)"
    const val UTXO_FLOW_LINE = "поток адреса: входы %s, выходы %s, комиссия сети %s"
    const val UTXO_FLOW_REMARK =
        "сумма в колонках = входы адреса минус выходы адреса минус комиссия; получателей может быть несколько, " +
            "в колонках сумма по всем"
    const val UTXO_SHARED_INPUTS = "входы не только адреса: сумма и доля комиссии неточны, комиссия не записана"

    const val SOLANA_STRUCTURE_LINE = "инструкций %d, вложенных вызовов %d, токенов с изменением баланса %d"
    const val SOLANA_PROGRAMS_LINE = "программы: %s"
    const val SOLANA_STAKE_LINE = "инструкции стейкинга: %s"
    const val SOLANA_FLOW_REMARK =
        "суммы в колонках = изменение баланса адреса без комиссии; кто отправитель и получатель, Solana не говорит"
    const val SOLANA_RENT_REMARK =
        "аренда токен-аккаунтов %s SOL (открытие или закрытие) в сумму не входит: это депозит на своём аккаунте"

    const val XRP_STRUCTURE_LINE =
        "тип %s, результат %s, объектов адреса: аккаунт %d, trust line %d, оффер %d"
    const val XRP_DESTINATION_TAG_LINE = "тег назначения %d"
    const val XRP_SOURCE_TAG_LINE = "тег отправителя %d"
    const val XRP_BATCH_LINE = "часть Batch %s"
    const val XRP_FLOW_REMARK =
        "суммы в колонках = изменение баланса адреса без комиссии: XRP по аккаунту, валюты по trust line; " +
            "кто отправитель и получатель, считано из платежа, а для обмена в реестре их нет"
    const val XRP_ACTIVATION_REMARK =
        "сеть заблокировала часть суммы в резерв аккаунта: в колонках сумма платежа полностью, " +
            "резерв остаётся на балансе"
    const val XRP_CONVERSION_REMARK =
        "платёж с конвертацией: отправлено в одной валюте, получатель получил другую, " +
            "в колонках только то, что ушло с адреса"
    const val XRP_FAILED_REMARK = "результат %s: транзакция в реестре, потрачена только комиссия"

    const val TRON_CONTRACT_LINE = "контракт Tron %s, операция %s"
    const val TRON_RESOURCES_LINE = "ресурсы Tron: bandwidth %s, energy %s, комиссия сети %s"
    const val TRON_VOTES_LINE = "голоса: %s"
    const val TRON_AMOUNTS_LINE = "суммы Tron: %s"
    const val TRON_AMOUNT_STAKE = "заморожено"
    const val TRON_AMOUNT_UNSTAKE = "разморожено"
    const val TRON_AMOUNT_WITHDRAWN = "возвращено после разморозки"
    const val TRON_AMOUNT_DELEGATE = "делегировано ресурсов на"
    const val TRON_AMOUNT_REWARD = "награда за голоса"
    const val TRON_VOTE_ENTRY = "%s → %s"

    const val TYPE_TRANSFER = "Тип: Transfer (обычный перевод)"
    const val TYPE_TRANSFER_WITH_WITHDRAWAL =
        "Тип: Transfer со снятием из yield (обычный перевод, перед которым средства сняты из yield-модуля)"
    const val TYPE_APPROVE = "Тип: Approve (spender %s, токен %s, лимит %s)"
    const val TYPE_SWAP = "Тип: Swap (уходит %s, приходит %s)"
    const val TYPE_SWAP_HEURISTIC =
        "Тип: Swap, ЭВРИСТИКА: догадка по имени метода и ногам (метод %s, имя %s), уходит %s, приходит %s"
    const val TYPE_FEE_PAYMENT = "Тип: FeePayment (в транзакции видна только оплата комиссии)"
    const val TYPE_INCENTIVE_CLAIM = "Тип: IncentiveClaim (получение наград Merkl)"
    const val TYPE_ACCOUNT_ACTIVATION = "Тип: AccountActivation (первое пополнение создало аккаунт)"
    const val TYPE_CONTRACT_CALL = "Тип: ContractCall (вызов контракта без известного смысла, метод %s, имя %s)"
    const val TYPE_STAKE = "Тип: Staking.Stake (вклад в стейкинг)"
    const val TYPE_UNSTAKE = "Тип: Staking.Unstake (запуск вывода из стейкинга)"
    const val TYPE_STAKING_WITHDRAW = "Тип: Staking.Withdraw (вывод из стейкинга)"
    const val TYPE_CLAIM_REWARDS = "Тип: Staking.ClaimRewards (награды стейкинга)"
    const val TYPE_RESTAKE = "Тип: Staking.Restake (перенос стейка на другого валидатора)"
    const val TYPE_VOTE = "Тип: Staking.Vote (голос за валидатора %s)"
    const val TYPE_YIELD_DEPOSIT = "Тип: Yield.Deposit (вклад в yield: %s)"
    const val TYPE_YIELD_TOP_UP = "Тип: Yield.TopUp (пополнение вклада в yield)"
    const val TYPE_YIELD_EXIT = "Тип: Yield.Exit (выход из yield, весь вклад: %s)"
    const val TYPE_YIELD_WITHDRAW = "Тип: Yield.Withdraw (вывод из yield: %s, %s)"
    const val TYPE_YIELD_DEPLOY = "Тип: Yield.DeployModule (создание модуля yield %s)"
    const val TYPE_YIELD_INIT_TOKEN = "Тип: Yield.InitToken (подключение токена %s к модулю yield)"
    const val TYPE_YIELD_REACTIVATE = "Тип: Yield.ReactivateToken (возобновление токена %s в модуле yield)"
    const val TYPE_JOINT_TRANSFER =
        "Тип: Joint.Transfer (перевод %s получателю %s, подписей %d, максимум возврата релейеру %s)"

    const val SIDE_UNKNOWN = "не определено"
    const val COIN_OF_NETWORK = "монета сети"
    const val WITHDRAW_PARTIAL = "часть"
    const val WITHDRAW_PARTIAL_OF = "часть, запрошено %s"
    const val ALLOWANCE_UNLIMITED = "без ограничения"
    const val ALLOWANCE_REVOKE = "0, отзыв"
    const val ALLOWANCE_UNKNOWN_TOKEN = "токен неизвестен, сумму не прочитать"
    const val AMOUNT_OF_ASSET = "%s %s"

    const val YIELD_WITHDRAWAL_NONE = "Снятие из yield: нет"
    const val YIELD_WITHDRAWAL_PRESENT = "Снятие из yield: есть, %s (токен %s, модуль %s), %s"
    const val YIELD_WITHDRAWAL_AS_ROW = "записано второй строкой Deposit"
    const val YIELD_WITHDRAWAL_NO_ROW = "второй строкой не записано"
    const val TYPE_YIELD_WITHDRAWAL_ROW =
        "Тип: Yield.Withdraw, вторая строка транзакции (основная: %s): снятие из yield перед ней"
    const val FEE_ON_MAIN_ROW = "Комиссия: на основной строке с тем же Trx. ID"
    const val YIELD_WITHDRAWAL_ROW =
        "вторая строка транзакции: вклад в yield записан как Withdrawal, поэтому снятие записано как Deposit"

    const val FEE_NETWORK = "Комиссия: сети, %s"
    const val FEE_GASLESS = "Комиссия: газлесс, %s"
    const val FEE_NONE = "Комиссия: нет"
}