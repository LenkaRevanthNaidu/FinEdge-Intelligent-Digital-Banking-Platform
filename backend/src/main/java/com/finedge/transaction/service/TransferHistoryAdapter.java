package com.finedge.transaction.service;

import com.finedge.transaction.api.TransferHistory;
import com.finedge.transaction.domain.LedgerEntryRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TransferHistoryAdapter implements TransferHistory {

    private final LedgerEntryRepository entries;

    TransferHistoryAdapter(LedgerEntryRepository entries) {
        this.entries = entries;
    }

    @Override
    @Transactional(readOnly = true)
    public long countSent(UUID accountId, Instant after, Instant until) {
        return entries.countTransfersOut(accountId, after, until);
    }
}
