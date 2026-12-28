package com.finedge.account.service;

import com.finedge.account.domain.BankAccount;
import com.finedge.customer.api.CustomerDirectory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Every change of a balance or status goes through here, so the cached summary is never forgotten. */
@Component
class AccountChanges {

    private final CustomerDirectory customers;
    private final ApplicationEventPublisher events;

    AccountChanges(CustomerDirectory customers, ApplicationEventPublisher events) {
        this.customers = customers;
        this.events = events;
    }

    void announce(BankAccount account) {
        if (account.getCustomerId() != null) {   // the bank's own accounts have no summary
            customers.findById(account.getCustomerId())
                    .ifPresent(owner -> events.publishEvent(new AccountChanged(owner.userId())));
        }
    }
}
