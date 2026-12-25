package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.ui.P503LedgerFacade

internal fun createCounterpartyInLease(
    facade: P503LedgerFacade,
    name: String,
): DarkCounterpartyCommandOutcome {
    val commands =
        facade.counterpartyCommands
            ?: return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
    return darkCounterpartyCommandOutcome(commands.create.execute(facade.ledgerId, name))
}

internal fun renameCounterpartyInLease(
    facade: P503LedgerFacade,
    id: CounterpartyId,
    name: String,
): DarkCounterpartyCommandOutcome {
    val commands =
        facade.counterpartyCommands
            ?: return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
    return darkCounterpartyCommandOutcome(commands.rename.execute(facade.ledgerId, id, name))
}

internal fun setCounterpartyActiveInLease(
    facade: P503LedgerFacade,
    id: CounterpartyId,
    active: Boolean,
): DarkCounterpartyCommandOutcome {
    val commands =
        facade.counterpartyCommands
            ?: return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
    return darkCounterpartyCommandOutcome(commands.setActive.execute(facade.ledgerId, id, active))
}
