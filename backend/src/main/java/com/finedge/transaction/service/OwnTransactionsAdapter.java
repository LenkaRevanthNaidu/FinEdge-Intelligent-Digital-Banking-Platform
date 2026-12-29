package com.finedge.transaction.service;

import com.finedge.transaction.api.OwnTransactions;
import com.finedge.transaction.domain.EntryDirection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class OwnTransactionsAdapter implements OwnTransactions {

    private final StatementService statements;

    OwnTransactionsAdapter(StatementService statements) {
        this.statements = statements;
    }

    @Override
    public List<OwnTransaction> latest(UUID userId, UUID accountId, int count) {
        return statements.history(userId, accountId, null, null, 0, count).stream()
                .map(line -> new OwnTransaction(line.type().name(), line.direction() == EntryDirection.CREDIT,
                        line.amount(), line.createdAt())).toList();
    }
}
