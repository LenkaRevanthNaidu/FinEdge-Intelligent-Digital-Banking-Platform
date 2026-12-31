package com.finedge.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import com.jayway.jsonpath.JsonPath;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class AssistantIT extends BankingIT {

    private static final String CONVERSATIONS = "/api/v1/assistant/conversations";

    @BeforeEach
    void resetLlm() {
        LLM.reset();
    }

    @Test
    void answersFromThePolicyAndNamesTheSource() throws Exception {
        String asha = newCustomer();
        LLM.answer = "The late fee is 2% of the instalment [1].";
        ask(asha, null, "What is the late fee?").andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("ANSWERED"))
                .andExpect(jsonPath("$.answer").value(LLM.answer))
                .andExpect(jsonPath("$.sources", hasSize(1)))
                .andExpect(jsonPath("$.sources[0].section").value("Late payment and late fee"))
                .andExpect(jsonPath("$.sources[0].text", containsString("2% of the instalment")));
        assertThat(LLM.lastRequest()).contains("use only the numbered passages", "[1] Loans and EMI");
    }

    @Test
    void repliesToAGreetingWithoutTheLlmAndStillUnderstandsTheNextFollowUp() throws Exception {
        String asha = newCustomer();
        MvcResult hi = ask(asha, null, "Hi!").andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("SMALL_TALK"))
                .andExpect(jsonPath("$.answer", startsWith("Hello! I am the FinEdge Assistant.")))
                .andExpect(jsonPath("$.sources", hasSize(0))).andReturn();
        String conversation = read(hi, "$.conversationId");
        assertThat(LLM.requests).isEmpty();

        ask(asha, conversation, "Hi, what is the late fee?").andExpect(jsonPath("$.kind").value("ANSWERED"));
        ask(asha, conversation, "Thanks").andExpect(jsonPath("$.kind").value("SMALL_TALK"));
        ask(asha, conversation, "And when is it added?").andExpect(jsonPath("$.kind").value("ANSWERED"));
        assertThat(LLM.requests).hasSize(2);
        assertThat(LLM.lastRequest()).contains("Late payment and late fee", "what is the late fee?")
                .doesNotContain("Happy to help");
    }

    /** A new tool must be added here on purpose, after asking: does it only read, and only the customer's own data? */
    @Test
    void theLlmGetsOnlyTheThreeReadOnlyToolsAndCannotNameACustomer() throws Exception {
        ask(newCustomer(), null, "What is the late fee?");
        List<String> tools = JsonPath.read(LLM.lastRequest(), "$.tools[*].function.name");
        assertThat(tools).containsExactlyInAnyOrder("my_balance", "my_latest_transactions", "my_next_emi");
        List<Map<String, Object>> parameters =
                JsonPath.read(LLM.lastRequest(), "$.tools[*].function.parameters.properties");
        assertThat(parameters).allMatch(Map::isEmpty);
    }

    @Test
    void showsOnlyTheOwnBalanceAndNeverSendsItToTheLlm() throws Exception {
        Holder asha = holder("123456.50");
        Holder ravi = holder("987654.00");
        LLM.tools = List.of("my_balance", "my_latest_transactions");
        MvcResult shown = ask(asha.authorization(), null, "What is my balance, Ravi has " + ravi.accountNumber() + "?")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("ACCOUNT_DATA"))
                .andExpect(jsonPath("$.sources", hasSize(0)))
                .andExpect(jsonPath("$.answer", startsWith("Savings account ending "
                        + asha.accountNumber().substring(8) + ": ₹1,23,456.50\nSavings account")))
                .andExpect(jsonPath("$.answer", containsString("+₹1,23,456.50, deposit")))
                .andExpect(jsonPath("$.answer", not(containsString("9,87,654")))).andReturn();
        assertThat(LLM.requests).hasSize(1);   // the result did not go back

        // The chat history of the next question does not contain it either.
        LLM.tools = List.of();
        ask(asha.authorization(), read(shown, "$.conversationId"), "What is the late fee?")
                .andExpect(jsonPath("$.kind").value("ANSWERED"));
        assertThat(LLM.lastRequest()).contains("What is my balance", "showed the customer their own data");
        assertThat(LLM.requests).noneMatch(request -> request.contains("23,456") || request.contains("123456")
                || request.contains(asha.accountNumber().substring(8)));
    }

    @Test
    void showsTheNextEmiOfTheOwnLoan() throws Exception {
        Holder asha = holder("0");
        LLM.tools = List.of("my_next_emi");
        ask(asha.authorization(), null, "When is my next EMI?")
                .andExpect(jsonPath("$.answer").value("You have no running loan."));
        String loan = read(postJson("/api/v1/loans", asha.authorization(), """
                {"accountId":"%s","type":"PERSONAL","amount":"120000.00","termMonths":12,"monthlyIncome":"60000.00"}"""
                .formatted(asha.accountId())).andExpect(status().isCreated()).andReturn(), "$.id");
        postJson("/api/v1/loans/" + loan + "/approve", newStaff("LOAN_OFFICER").authorization(), "")
                .andExpect(status().isOk());
        ask(asha.authorization(), null, "When is my next EMI?")
                .andExpect(jsonPath("$.answer", matchesPattern("Personal loan: ₹10,661\\.85 due on \\d+ \\w+ \\d{4}")));
    }

    @Test
    void anUnknownToolIsNotRun() throws Exception {
        LLM.tools = List.of("transfer_money");
        ask(newCustomer(), null, "What is the late fee?").andExpect(jsonPath("$.kind").value("PASSAGES"));
        assertThat(LLM.requests).hasSize(1);
    }

    @Test
    void savesTheConversationAndSendsItWithAFollowUp() throws Exception {
        String asha = newCustomer();
        String conversation = read(ask(asha, null, "What is the late fee?").andReturn(), "$.conversationId");
        LLM.answer = "After 3 days [1].";
        ask(asha, conversation, "When is it added?").andExpect(jsonPath("$.conversationId").value(conversation));
        assertThat(LLM.lastRequest()).contains("What is the late fee?", "It is in the policy");

        getJson(CONVERSATIONS, asha).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("What is the late fee?"));
        getJson(CONVERSATIONS + "/" + conversation, asha).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].answer").value("After 3 days [1]."))
                .andExpect(jsonPath("$[1].sources[0].number").value(1));

        remove(asha, conversation).andExpect(status().isNoContent());
        getJson(CONVERSATIONS + "/" + conversation, asha).andExpect(status().isNotFound());
        assertThat(jdbc.sql("select count(*) from chatbot_messages where conversation_id = ?")
                .param(UUID.fromString(conversation)).query(Integer.class).single()).isZero();
    }

    @Test
    void nobodyReachesTheChatOfAnotherCustomer() throws Exception {
        String asha = newCustomer();
        String ravi = newCustomer();
        String conversation = read(ask(asha, null, "What is the late fee?").andReturn(), "$.conversationId");
        LLM.reset();
        getJson(CONVERSATIONS, ravi).andExpect(jsonPath("$", hasSize(0)));
        getJson(CONVERSATIONS + "/" + conversation, ravi).andExpect(status().isNotFound());
        ask(ravi, conversation, "When is it added?").andExpect(status().isNotFound());
        remove(ravi, conversation).andExpect(status().isNotFound());
        assertThat(LLM.requests).isEmpty();
        getJson(CONVERSATIONS + "/" + conversation, asha).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void personalNumbersNeverLeaveTheBank() throws Exception {
        ask(newCustomer(), null, "What is the transfer limit for account 100000000017?")
                .andExpect(jsonPath("$.question").value("What is the transfer limit for account [hidden number]?"));
        assertThat(LLM.lastRequest()).contains("[hidden number]").doesNotContain("100000000017");
    }

    @Test
    void showsThePassagesWhenTheLlmFailsOrNamesNoSource() throws Exception {
        String asha = newCustomer();
        for (int failure : List.of(401, 429, 500)) {
            LLM.status = failure;
            LLM.requests.clear();
            ask(asha, null, "What is the late fee?").andExpect(status().isCreated())
                    .andExpect(jsonPath("$.kind").value("PASSAGES"))
                    .andExpect(jsonPath("$.sources[0].section").value("Late payment and late fee"));
            assertThat(LLM.requests).hasSize(1);   // no repeated calls while the customer waits
        }
        LLM.status = 200;
        LLM.answer = "The late fee is 50%.";
        ask(asha, null, "What is the late fee?").andExpect(jsonPath("$.kind").value("PASSAGES"))
                .andExpect(jsonPath("$.answer", not(containsString("50%"))));
    }

    @Test
    void neverShowsWhatTheLlmWritesWithoutAPolicy() throws Exception {
        LLM.answer = "Take rice and spices [1].";
        ask(newCustomer(), null, "Give me a recipe for biryani").andExpect(jsonPath("$.kind").value("NOT_FOUND"))
                .andExpect(jsonPath("$.sources", hasSize(0)));
    }

    @Test
    void theDailyLimitHoldsForParallelQuestionsAndAfterDeleting() throws Exception {
        String asha = newCustomer();
        List<Integer> answers = inParallel(Collections.nCopies(8, () ->
                ask(asha, null, "What is the late fee?").andReturn().getResponse().getStatus()));
        assertThat(answers).filteredOn(answer -> answer == 201).hasSize(5);
        assertThat(answers).filteredOn(answer -> answer == 429).hasSize(3);
        List<String> ids = JsonPath.read(getJson(CONVERSATIONS, asha).andReturn().getResponse()
                .getContentAsString(), "$[*].id");
        remove(asha, ids.getFirst());
        ask(asha, null, "What is the late fee?").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CHAT_LIMIT_REACHED"));
    }

    @Test
    void onlyCustomersChatAndAQuestionHasALimit() throws Exception {
        ask(admin(), null, "What is the late fee?").andExpect(status().isForbidden());
        ask(newEmployee().authorization(), null, "What is the late fee?").andExpect(status().isForbidden());
        String asha = newCustomer();
        ask(asha, null, " ").andExpect(status().isBadRequest());
        ask(asha, null, "a".repeat(501)).andExpect(status().isBadRequest());
    }

    private ResultActions ask(String authorization, String conversationId, String question) throws Exception {
        String id = conversationId == null ? "null" : "\"" + conversationId + "\"";
        return postJson("/api/v1/assistant/messages", authorization,
                "{\"conversationId\":%s,\"question\":\"%s\"}".formatted(id, question));
    }

    private ResultActions remove(String authorization, String conversationId) throws Exception {
        return mvc.perform(delete(CONVERSATIONS + "/" + conversationId).header("Authorization", authorization));
    }
}
