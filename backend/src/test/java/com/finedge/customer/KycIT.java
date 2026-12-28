package com.finedge.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.AbstractIT;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class KycIT extends AbstractIT {

    private static final String SUBMISSIONS = "/api/v1/kyc/submissions";

    @Test
    void assignedEmployeeReviewsAndApproves() throws Exception {
        String customer = newCustomer();
        String customerId = customerId(customer);
        Employee employee = newEmployee();
        assign(customerId, employee.id()).andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedEmployeeId").value(employee.id()));

        MvcResult submitted = submitKyc(customer).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.idNumber").value("******4567")).andReturn();
        String path = SUBMISSIONS + "/" + read(submitted, "$.id");

        getJson(SUBMISSIONS, employee.authorization()).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].idNumber").value("SIM1234567"));
        getJson(path + "/documents/" + read(submitted, "$.documents[0].id"), employee.authorization())
                .andExpect(status().isOk())
                .andExpect(content().bytes(SAMPLE_PDF))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        approve(path, employee.authorization()).andExpect(status().isOk());
        getJson("/api/v1/customers/me", customer).andExpect(jsonPath("$.kycStatus").value("VERIFIED"));

        approve(path, employee.authorization()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_ALREADY_DECIDED"));
        submitKyc(customer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("KYC_NOT_ALLOWED"));
        assertThat(jdbc.sql("select action from audit_logs where actor_user_id = ?::uuid and action like 'KYC%' order by id")
                .param(employee.id()).query(String.class).list())
                .containsExactly("KYC_DOCUMENT_VIEWED", "KYC_APPROVED");
    }

    @Test
    void rejectedCustomerSeesTheReasonAndCanTryAgain() throws Exception {
        String customer = newCustomer();
        Employee employee = newEmployee();
        assign(customerId(customer), employee.id());
        String path = SUBMISSIONS + "/" + read(submitKyc(customer).andReturn(), "$.id");

        postJson(path + "/reject", employee.authorization(), "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        postJson(path + "/reject", employee.authorization(), "{\"reason\":\"Photo is blurred\"}")
                .andExpect(status().isOk());
        getJson(SUBMISSIONS + "/me", customer)
                .andExpect(jsonPath("$[0].rejectionReason").value("Photo is blurred"));

        submitKyc(customer).andExpect(status().isCreated());
        getJson(SUBMISSIONS + "/me", customer).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void nobodyElseCanSeeOrDecideASubmission() throws Exception {
        String customer = newCustomer();
        String customerId = customerId(customer);
        Employee assigned = newEmployee();
        Employee other = newEmployee();
        assign(customerId, assigned.id());
        MvcResult submitted = submitKyc(customer).andReturn();
        String path = SUBMISSIONS + "/" + read(submitted, "$.id");
        String document = path + "/documents/" + read(submitted, "$.documents[0].id");

        getJson(document, customer).andExpect(status().isOk());
        getJson(document, newCustomer()).andExpect(status().isNotFound());
        getJson(document, other.authorization()).andExpect(status().isNotFound());
        getJson(document, admin()).andExpect(status().isForbidden());
        getJson(path, other.authorization()).andExpect(status().isNotFound());
        getJson("/api/v1/customers/" + customerId, other.authorization()).andExpect(status().isNotFound());
        approve(path, other.authorization()).andExpect(status().isNotFound());
        approve(path, customer).andExpect(status().isForbidden());
        approve(path, admin()).andExpect(status().isForbidden());

        assign(customerId, other.id());
        getJson(path, assigned.authorization()).andExpect(status().isNotFound());
        getJson(path, other.authorization()).andExpect(status().isOk());
    }

    @Test
    void employeesListOnlyTheirCustomersAndAdminsFindUnassignedOnes() throws Exception {
        String customerId = customerId(newCustomer());
        Employee employee = newEmployee();
        getJson("/api/v1/customers", employee.authorization()).andExpect(jsonPath("$.totalItems").value(0));
        getJson("/api/v1/customers?unassigned=true&size=100", admin()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id=='" + customerId + "')]").exists());

        assign(customerId, employee.id());
        getJson("/api/v1/customers?kycStatus=NOT_SUBMITTED", employee.authorization())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(customerId));
        getJson("/api/v1/customers", newCustomer()).andExpect(status().isForbidden());
    }

    @Test
    void customersCanBeAssignedOnlyToBankEmployeesAndOnlyByAdmins() throws Exception {
        String customer = newCustomer();
        String customerId = customerId(customer);
        assign(customerId, UUID.randomUUID().toString()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("NOT_A_BANK_EMPLOYEE"));
        putJson("/api/v1/customers/" + customerId + "/assignment", newEmployee().authorization(),
                "{\"employeeId\":\"" + UUID.randomUUID() + "\"}").andExpect(status().isForbidden());
    }

    @Test
    void fileTypeIsReadFromTheContentNotTheName() throws Exception {
        String customer = newCustomer();
        mvc.perform(multipart(SUBMISSIONS)
                .file(new MockMultipartFile("identityProof", "passport.pdf", "application/pdf",
                        "<script>alert(1)</script>".getBytes()))
                .file(new MockMultipartFile("addressProof", "bill.pdf", "application/pdf", SAMPLE_PDF))
                .param("idType", "PASSPORT").param("idNumber", "SIM1234567").param("address", "Pune")
                .header("Authorization", customer))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_DOCUMENT"));
        mvc.perform(multipart(SUBMISSIONS).header("Authorization", customer)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        getJson("/api/v1/customers/me", customer).andExpect(jsonPath("$.kycStatus").value("NOT_SUBMITTED"));
    }

    @Test
    void parallelSubmissionsKeepOneAndLeaveNoStrayFiles() throws Exception {
        String customer = newCustomer();
        long filesBefore = storedFiles();
        Callable<Integer> submit = () -> submitKyc(customer).andReturn().getResponse().getStatus();
        assertThat(inParallel(List.of(submit, submit))).containsExactlyInAnyOrder(201, 409);
        assertThat(storedFiles()).isEqualTo(filesBefore + 2);
    }

    private ResultActions approve(String path, String authorization) throws Exception {
        return mvc.perform(post(path + "/approve").header("Authorization", authorization));
    }

    private static long storedFiles() throws Exception {
        Path folder = Path.of("target/test-kyc");
        if (!Files.exists(folder)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.count();
        }
    }
}
