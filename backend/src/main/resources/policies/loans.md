# Loans and EMI

## Loan products and interest rates
FinEdge offers three loans. A personal loan costs {number:finedge.loans.products.PERSONAL.annual-rate}% interest a year, up to {money:finedge.loans.products.PERSONAL.max-amount} for at most {number:finedge.loans.products.PERSONAL.max-months} months. An education loan costs {number:finedge.loans.products.EDUCATION.annual-rate}% a year, up to {money:finedge.loans.products.EDUCATION.max-amount} for at most {number:finedge.loans.products.EDUCATION.max-months} months. A home loan costs {number:finedge.loans.products.HOME.annual-rate}% a year, up to {money:finedge.loans.products.HOME.max-amount} for at most {number:finedge.loans.products.HOME.max-months} months. The smallest loan is {money:finedge.loans.minimum-amount}.

## Who can get a loan
You can apply for a loan when your KYC is verified and you have a FinEdge account. All your monthly instalments together, the new loan included, may be at most {share:finedge.loans.max-emi-share-of-income}% of your monthly income. You can have only one application waiting for a decision at a time.

## How a loan is approved
Apply on the Loans page. A loan officer reads the application and approves or rejects it. The AI assistant cannot approve a loan or promise one. After the approval, the money is paid into your account immediately. You receive a notification about the decision.

## What an EMI is and how it is calculated
EMI means equated monthly instalment. It is the fixed amount you pay every month until the loan is repaid. Each EMI pays the interest of that month first, and the rest reduces the loan. The formula is EMI = P x r x (1 + r)^n / ((1 + r)^n - 1). P is the loan amount, r is the yearly rate divided by 12 and by 100, and n is the number of months. The EMI calculator page works out the exact amount for you.

## Paying an instalment
The first instalment is due one month after the loan is paid out. On the due date the bank collects the instalment automatically from the account that received the loan. You can also pay an instalment earlier yourself on the loan's page. Instalments are paid in order. A whole loan cannot be repaid early in one payment.

## Late payment and late fee
An instalment that cannot be collected becomes overdue. The bank tries again every day. If it is still unpaid {number:finedge.loans.late-fee.grace-days} days after the due date, a late fee of {number:finedge.loans.late-fee.percent}% of the instalment is added. The late fee is charged once for each instalment, and no interest is charged on it.
