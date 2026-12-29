# Accounts and interest

## Savings and current accounts
A customer can have one savings account and one current account at FinEdge. Both can receive money, send transfers and repay loans. Only the savings account earns interest. To open an account, go to the Accounts page and choose the type. The KYC check must be verified first. An account cannot be closed on the website.

## Fees and minimum balance
Opening an account is free. There is no monthly fee and no minimum balance. A new account starts with a balance of zero. A balance can never go below zero, so there is no overdraft.

## Savings interest
A savings account earns {number:finedge.day-end.savings-annual-rate}% interest a year. The bank calculates interest every day on the balance at the end of that day, and pays it into the account on the last day of the month. A current account earns no interest.

## Putting money into an account
There are two ways to put money into an account. A bank employee can enter a cash deposit of at most {money:finedge.transactions.deposit-limit} at a time. Or the customer can use the Add money page, from {money:finedge.razorpay.minimum-amount} to {money:finedge.razorpay.maximum-amount} per payment. Add money works only in test mode, with simulated payments. No real money is ever charged.

## Statements and transaction history
The Transactions page lists every debit and credit of an account with the balance after it. A debit takes money out of the account. A credit puts money in. Entries are never changed or deleted. A correction is always a new entry in the opposite direction.
