package com.finedge.customer.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.common.web.PageResponse;
import com.finedge.customer.domain.KycIdType;
import com.finedge.customer.service.KycService;
import com.finedge.customer.service.KycService.DocumentFile;
import com.finedge.customer.service.KycService.SubmitCommand;
import com.finedge.customer.service.KycView;
import com.finedge.customer.service.UploadedDocument;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/kyc/submissions")
class KycController {

    /** A form with files, so it arrives as multipart/form-data instead of JSON. */
    record SubmitRequest(
            @NotNull KycIdType idType,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9-]{5,30}$", message = "must be 5 to 30 letters or digits")
            String idNumber,
            @NotBlank @Size(max = 300) String address,
            @NotNull MultipartFile identityProof,
            @NotNull MultipartFile addressProof) {
    }

    record RejectRequest(@NotBlank @Size(max = 300) String reason) {
    }

    private final KycService kycService;

    KycController(KycService kycService) {
        this.kycService = kycService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    KycView submit(@Valid @ModelAttribute SubmitRequest request, Authentication authentication) throws IOException {
        return kycService.submit(CurrentUser.id(authentication), new SubmitCommand(request.idType(),
                request.idNumber(), request.address(), read(request.identityProof()), read(request.addressProof())));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    List<KycView> mine(Authentication authentication) {
        return kycService.listOwn(CurrentUser.id(authentication));
    }

    /** The reviewer's queue: waiting submissions of customers assigned to them, oldest first. */
    @GetMapping
    @PreAuthorize("hasAuthority('KYC_REVIEW')")
    PageResponse<KycView> pending(@RequestParam(defaultValue = "0") @Min(0) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                  Authentication authentication) {
        return PageResponse.from(kycService.listPending(CurrentUser.id(authentication), page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('KYC_REVIEW')")
    KycView byId(@PathVariable UUID id, Authentication authentication) {
        return kycService.getForReview(CurrentUser.id(authentication), id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('KYC_REVIEW')")
    KycView approve(@PathVariable UUID id, Authentication authentication) {
        return kycService.approve(CurrentUser.id(authentication), id);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('KYC_REVIEW')")
    KycView reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest request, Authentication authentication) {
        return kycService.reject(CurrentUser.id(authentication), id, request.reason());
    }

    /** Sent as a download, so a browser never runs an uploaded file as part of our site. */
    @GetMapping("/{id}/documents/{documentId}")
    @PreAuthorize("hasRole('CUSTOMER') or hasAuthority('KYC_REVIEW')")
    ResponseEntity<byte[]> document(@PathVariable UUID id, @PathVariable UUID documentId,
                                    Authentication authentication) {
        DocumentFile file = kycService.openDocument(CurrentUser.id(authentication), id, documentId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(file.content());
    }

    private static UploadedDocument read(MultipartFile file) throws IOException {
        return UploadedDocument.of(file.getOriginalFilename(), file.getBytes());
    }
}
