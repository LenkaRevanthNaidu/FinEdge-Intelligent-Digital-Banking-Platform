-- A new kind of answer: the friendly reply to "hi" or "thanks", written by Java.
ALTER TABLE chatbot_messages DROP CONSTRAINT chatbot_messages_kind_check;
ALTER TABLE chatbot_messages ADD CONSTRAINT chatbot_messages_kind_check
    CHECK (kind IN ('ANSWERED', 'ACCOUNT_DATA', 'PASSAGES', 'NOT_FOUND', 'SMALL_TALK'));
