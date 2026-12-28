package com.finedge.transaction.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.transaction.service.BeneficiaryService;
import com.finedge.transaction.service.BeneficiaryService.BeneficiaryView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/beneficiaries")
@PreAuthorize("hasAuthority('TRANSFER_CREATE')")
class BeneficiaryController {

    record AddBeneficiaryRequest(
            @NotBlank @Pattern(regexp = "^[0-9]{12}$", message = "must be 12 digits") String accountNumber,
            @NotBlank @Size(max = 60) String nickname) {
    }

    private final BeneficiaryService beneficiaryService;

    BeneficiaryController(BeneficiaryService beneficiaryService) {
        this.beneficiaryService = beneficiaryService;
    }

    @GetMapping
    List<BeneficiaryView> list(Authentication authentication) {
        return beneficiaryService.list(CurrentUser.id(authentication));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    BeneficiaryView add(@Valid @RequestBody AddBeneficiaryRequest request, Authentication authentication) {
        return beneficiaryService.add(CurrentUser.id(authentication), request.accountNumber(), request.nickname());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id, Authentication authentication) {
        beneficiaryService.remove(CurrentUser.id(authentication), id);
    }
}
