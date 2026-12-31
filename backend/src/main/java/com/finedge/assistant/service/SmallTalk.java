package com.finedge.assistant.service;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Friendly replies to "hi", "thanks" and "bye". Java writes them, because the policies say nothing about these and
 * a call to the LLM would use up the free limit. Only a message that is nothing but small talk counts:
 * "hi, what is my balance?" is a question.
 */
final class SmallTalk {

    static final String WELCOME_TEXT = """
            Hello! I am the FinEdge Assistant. You can ask me, for example:
            • What is my balance?
            • When is my next EMI due?
            • What happens if I pay an EMI late?
            • How much money can I send in one day?""";
    static final String THANKS_TEXT = "Happy to help! Ask me any time about FinEdge's rules or your own accounts.";
    static final String GOODBYE_TEXT = "Goodbye! Remember to log out if you share this computer.";

    private static final String HELLO = "(hi+|hey+|hello+|hlo|hola|namaste|namaskar|good (morning|afternoon|evening))";
    private static final String NAME = "( (there|finedge|assistant|bot|sir|madam|team|all|everyone))*";
    private static final Pattern WELCOME = Pattern.compile(
            HELLO + "( " + HELLO + ")*" + NAME + "( how are you)?|(how are you|who are you|what can you do|help|start)");
    private static final String FINE = "(ok|okay|great|nice|cool|good|super|perfect)";
    private static final String THANK = "(many )?(thanks|thank you|thank u|thankyou|thx|tq|ty)( (so much|very much|a lot))?";
    private static final Pattern THANKS = Pattern.compile(
            "((" + FINE + " )*" + THANK + "|" + FINE + "( " + FINE + ")*)" + NAME);
    private static final Pattern GOODBYE = Pattern.compile(
            "((" + FINE + "|" + THANK + ") )*(bye+|bye bye|goodbye|good night|see you)" + NAME);

    private SmallTalk() {
    }

    static Optional<String> reply(String question) {
        // "Hi!! 👋" becomes "hi"
        String words = question.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
        if (words.isEmpty()) {
            return Optional.empty();
        }
        if (WELCOME.matcher(words).matches()) {
            return Optional.of(WELCOME_TEXT);
        }
        if (GOODBYE.matcher(words).matches()) {
            return Optional.of(GOODBYE_TEXT);
        }
        return THANKS.matcher(words).matches() ? Optional.of(THANKS_TEXT) : Optional.empty();
    }
}
