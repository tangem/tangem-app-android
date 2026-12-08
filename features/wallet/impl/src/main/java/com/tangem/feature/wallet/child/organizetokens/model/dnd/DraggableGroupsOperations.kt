package com.tangem.feature.wallet.child.organizetokens.model.dnd

import com.tangem.feature.wallet.child.organizetokens.entity.OrganizeRowItemUM
import com.tangem.feature.wallet.child.organizetokens.model.common.getGroupPlaceholder

internal class DraggableGroupsOperations {

    private var groupIdToTokens: Map<String, List<OrganizeRowItemUM.Token>>? = null

    fun expandGroups(items: List<OrganizeRowItemUM>, isAccountsMode: Boolean): List<OrganizeRowItemUM> {
        if (groupIdToTokens.isNullOrEmpty()) return items

        val accountList = items.filterIsInstance<OrganizeRowItemUM.Portfolio>()
        val currentGroups = items.filterIsInstance<OrganizeRowItemUM.Network>()

        val expandedGroups = if (isAccountsMode) {
            accountList
                .asSequence()
                .flatMap { account ->
                    buildList {
                        add(account)
                        currentGroups
                            .asSequence()
                            .filter { it.accountId == account.id }
                            .forEachIndexed { index, group ->
                                if (index == 0) {
                                    add(getGroupPlaceholder(accountId = group.accountId, index = -1))
                                }
                                add(group)
                                addAll(groupIdToTokens?.get(group.id).orEmpty())
                                add(getGroupPlaceholder(accountId = group.accountId, index = index))
                            }
                    }
                }
        } else {
            currentGroups
                .asSequence()
                .flatMapIndexed { index, group ->
                    buildList {
                        if (index == 0) {
                            add(getGroupPlaceholder(accountId = group.accountId, index = -1))
                        }
                        add(group)
                        addAll(groupIdToTokens?.get(group.id).orEmpty())
                        add(getGroupPlaceholder(accountId = group.accountId, index = index))
                    }
                }
        }.toList()

        groupIdToTokens = null

        return expandedGroups
    }

    fun collapseGroup(
        items: List<OrganizeRowItemUM>,
        movingGroup: OrganizeRowItemUM.Network,
    ): List<OrganizeRowItemUM> {
        if (!groupIdToTokens.isNullOrEmpty()) return items

        groupIdToTokens = items
            .asSequence()
            .filterIsInstance<OrganizeRowItemUM.Token>()
            .groupBy { it.groupId }

        val itemsWithoutGroupTokens = items.filterNot {
            it is OrganizeRowItemUM.Token && it.groupId == movingGroup.id
        }

        return itemsWithoutGroupTokens
    }
}