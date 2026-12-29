-- A new kind of answer: written by Java from the customer's own accounts, never sent to the LLM.
ALTER TABLE chatbot_messages DROP CONSTRAINT chatbot_messages_kind_check;
ALTER TABLE chatbot_messages ADD CONSTRAINT chatbot_messages_kind_check
    CHECK (kind IN ('ANSWERED', 'ACCOUNT_DATA', 'PASSAGES', 'NOT_FOUND'));
