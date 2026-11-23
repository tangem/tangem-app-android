package com.tangem.domain.feedback.models

import dagger.MapKey

/** Binds a [SupportChatInfoProvider] into the support chat logs for its [SupportChatTopic]. */
@MapKey
annotation class SupportChatTopicKey(val value: SupportChatTopic)