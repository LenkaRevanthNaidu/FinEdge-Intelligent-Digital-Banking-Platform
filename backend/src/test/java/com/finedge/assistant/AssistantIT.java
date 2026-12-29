package com.finedge.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.AbstractIT;
import com.jayway.jsonpath.JsonPath;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AssistantIT extends AbstractIT {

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
        // The LLM got the rules and the passages, and no tool that could do anything.
        assertThat(LLM.lastRequest()).contains("Use only the numbered passages", "[1] Loans and EMI")
                .doesNotContain("\"tools\"");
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
    void doesNotAskTheLlmAboutOtherTopics() throws Exception {
        ask(newCustomer(), null, "Give me a recipe for biryani").andExpect(jsonPath("$.kind").value("NOT_FOUND"))
                .andExpect(jsonPath("$.sources", hasSize(0)));
        assertThat(LLM.requests).isEmpty();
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
