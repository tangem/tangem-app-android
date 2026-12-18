package com.tangem.common.constants

import com.tangem.utils.annotations.RemoveWithToggle

object TestConstants {
    const val TOTAL_BALANCE = "$3,299.18"

    const val RECIPIENT_ADDRESS = "0x7d1afa7b718fb893db30a3abc0cfc608aacfebb0"
    const val ETHEREUM_ADDRESS = "0x9FFd974772bDA94D288240C1B22F367Ce75CcD7f"
    const val ETHEREUM_RECIPIENT_ADDRESS = "0x5aa711F440Eb6d4361148bBD89d03464628ace84"
    const val ETHEREUM_RECIPIENT_SHORTENED_ADDRESS = "0x5aa711F440Eb6d43...89d03464628ace84"
    const val BITCOIN_ADDRESS = "bc1qtg9aa6jcpqtvun0pe0uct7sxm8nq2nsxfmfxm3"
    const val BITCOIN_RECIPIENT_ADDRESS = "bc1qt90qc0na7z05nh63kyd78tujfc8vqv6sl7e4a9"
    const val CARDANO_ADDRESS =
        "addr1q8f9499e58k4hhfd9vhawprxt3xd94x7rmlyp33ee4xkatakcl2zgkrg0p6ceqkndtkw4cumfe9enhdph8yhuswn785srksm9p"
    const val SOLANA_RECIPIENT_ADDRESS = "5fcy9woa8Di1QHcce65CsV3XKrxdB2pD4HJx5xx82ipM"
    const val POLKADOT_RECIPIENT_ADDRESS = "143TfgFYAFfM86LRzt4UcFNU3KosxCndBCVz2U5HCxpLidKZ"
    const val XRP_X_ADDRESS = "XVVzUQZFrRo3MUW3HT1WUaAfE5iNr7USr9ER3DvsKmguJRa"
    const val XRP_RECIPIENT_ADDRESS = "rNeY28BPda6jp5N5oESZzd2ZN7eMZy8jNf"
    const val XRP_X_RECIPIENT_ADDRESS = "XVNpatGaPNpPbiAJsQz6ZczZFt97QBbFimbtGZnxBMC7ug9"
    const val XRP_X_RECIPIENT_ADDRESS_WITH_TAG = "XVNpatGaPNpPbiAJsQz6ZczZFt97QB6jeQWyCM3uCaDHVix"
    const val ENS_NAME = "louded.eth"
    const val ENS_ETHEREUM_RECIPIENT_ADDRESS = "0x0211ff638298adcbdc99c177dc2e95ec69948865"
    const val ENS_ETHEREUM_RECIPIENT_SHORTENED_ADDRESS = "0x0211ff63829..."
    const val KUSAMA_RECIPIENT_ADDRESS = "CqNrR92Hh76vW69vDBL5iATrZoYkk9nj67iVSUbb2YHtktn"
    const val AZERO_RECIPIENT_ADDRESS = "5EA4p6DZdbt2vLZySML2dG3ZsnNrenEWZHnVCScQh4iq2KZo"
    const val TEZOS_RECIPIENT_ADDRESS = "tz1eBdC2JkU2bxgZssweLo6D3wCkWN12ioHW"
    const val KASPA_RECIPIENT_ADDRESS = "kaspa:qypc4aywf95rken57kclwdjvycugnacstrh5uzmu0a7pjtxas366ktgj5jzu8t6"
    const val CHIA_RECIPIENT_ADDRESS = "xch1dz2vua2qvxpx6fufd98rxxv2n8j9t3au733xlht3fga4gk8ks5mqq5tzsz"
    const val XLM_NON_ACTIVATED_RECIPIENT_ADDRESS = "GAGMMENFDWASIHSVO4BPVIT3ZH3YNUIM4EJ6MUDJW46OVPNOJSQIJ22K"
    const val XLM_ACTIVATED_RECIPIENT_ADDRESS = "GDKGS3UQFUNQY34P4SIAOKKGEA3NKHH6BSAXK4HIN3BZQQRBTITJLKL6"
    const val XRP_NON_ACTIVATED_RECIPIENT_ADDRESS = "rvJfSnN6JzV3rhz1RRKDHnE6MYW28BaZG"
    const val XRP_ACTIVATED_RECIPIENT_ADDRESS = "rN7n7otQDd6FczFgLdSqtcsAUxDkw6fzRH"
    const val DOGECOIN_RECIPIENT_ADDRESS = "DJQR3bdhBKcFGMHX2BkMCkrMFApNWNzr6V"
    const val DOGECOIN_ADDRESS = "DJ2TaZ5vvp3mBLugUpKjVM3pRBLi4uYaqz"
    const val TERRA_RECIPIENT_ADDRESS = "terra148dmp5ccazcwdmrcpvqz5rprnn886kemqen3tj"
    const val POLYGON_RECIPIENT_ADDRESS = "0x742d35cc6634c0532925a3b844bc9e7595f2bd18"

    const val WAIT_UNTIL_TIMEOUT_SHORT = 5_000L
    const val WAIT_UNTIL_TIMEOUT = 20_000L
    const val WAIT_UNTIL_TIMEOUT_LONG = 30_000L
    const val WAIT_UNTIL_TIMEOUT_VERY_LONG = 60_000L

    // Hot-wallet creation derives keys for every supported network while the first balance scan is already
    // in flight; on a cold emulator that regularly runs past a minute, so it gets its own ceiling.
    const val WAIT_UNTIL_TIMEOUT_WALLET_CREATION = 180_000L
    const val HOLD_DURATION_MS = 2_000L

    const val MARKETS_MAIN_NETWORK_SUFFIX = "MAIN"

    const val ALLURE_LABEL_NAME = "Owner"
    const val ALLURE_LABEL_VALUE = "Kaspresso"

    const val USER_TOKENS_API_SCENARIO = "user_tokens_api"
    const val COINS_API_SCENARIO = "coins_api"
    const val REFERRAL_API_SCENARIO = "referral_api"
    const val QUOTES_API_SCENARIO = "quotes_api"
    const val CREATE_USER_WALLET_API_SCENARIO = "create_user_wallet_api"
    @RemoveWithToggle("AND_19990_USER_TOKENS_V2_ENABLED", "Only the v1 tokens stubs use this scenario")
    const val WALLET_TOKENS_API_SCENARIO = "wallet_tokens_api"
    const val MORALIS_EVM_TOKEN_BALANCES_API_SCENARIO = "moralis_evm_token_balances_api"
    const val MORALIS_EVM_NFT_API_SCENARIO = "moralis_evm_nft_api"
    const val PROVIDERS_API_SCENARIO = "networks_providers"

    const val SEED_PHRASE_12 = "they cram join fantasy unfair observe true theory buffalo bus exchange walk"
    const val SEED_PHRASE_15 = "genuine try deer upset connect sausage diary rule price shallow fit faculty leopard " +
        "hawk when"
    const val SEED_PHRASE_18 = "crush idle include refuse expose kiss slot budget uphold when dinner certain holiday " +
        "slow word armor butter suffer"
    const val SEED_PHRASE_21 = "employ space oval venue wash clog zebra cover icon wash assist word debris inform " +
        "cable meadow add game meat rigid pride"
    const val SEED_PHRASE_24 = "force visit fresh brown razor target ill scissors figure cave feel genre cargo category " +
        "bread much nature basic fun iron benefit egg error prosper"
    const val SVS_SEED_PHRASE_12 = "diagram thunder merit soup muscle amused refuse usual ring couch popular wash"

    const val SECOND_SVS_SEED_PHRASE_12 = "legal winner thank year wave sausage worth useful legal winner thank yellow"

    const val SEED_PHRASE_HAPPY_PATH =
        "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"

    const val TANGEM_PAY_ELIGIBILITY_SCENARIO = "tangem_pay_eligibility"
    const val TANGEM_PAY_ELIGIBILITY_CHANNELS_SCENARIO = "tangem_pay_eligibility_channels"
    const val TANGEM_PAY_KYC_STATUS_SCENARIO = "tangem_pay_kyc_status"
    const val TANGEM_PAY_GEO_COUNTRIES_SCENARIO = "tangem_pay_geo_countries"
    const val TANGEM_PAY_ELIGIBILITY_CHECK_SCENARIO = "tangem_pay_eligibility_check"
    const val TANGEM_PAY_DEEPLINK_VALIDATE_SCENARIO = "tangem_pay_deeplink_validate"
    const val TANGEM_PAY_ACCESS_CODE = "517384"
}