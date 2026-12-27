package com.finedge.auth.web;

import com.finedge.auth.domain.RoleName;
import com.finedge.auth.domain.UserStatus;
import com.finedge.auth.service.UserAdminService;
import com.finedge.auth.service.UserView;
import com.finedge.common.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
class UserAdminController {

    record CreateStaffRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String password,
            @NotNull RoleName role) {
    }

    record ChangeStatusRequest(@NotNull UserStatus status) {
    }

    private final UserAdminService userAdminService;

    UserAdminController(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('USER_READ')")
    PageResponse<UserView> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(userAdminService.list(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    UserView createStaff(@Valid @RequestBody CreateStaffRequest request, Authentication authentication) {
        return userAdminService.createStaff(adminId(authentication), request.email(), request.password(),
                request.role());
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    UserView changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeStatusRequest request,
                          Authentication authentication) {
        return userAdminService.changeStatus(adminId(authentication), id, request.status());
    }

    private static UUID adminId(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }
}
