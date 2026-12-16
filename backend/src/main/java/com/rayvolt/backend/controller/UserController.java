package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserSummary;
import com.rayvolt.backend.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
@SecurityRequirement(name = "bearer")
@Tag(name = "users")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class UserController {
    private final UserService service;

    public UserController(UserService service) { this.service = service; }

    @Schema(description = "A new account. riderCategory is required for USER and not allowed for other roles; "
            + "CONTRACTOR and VISITOR also need an endDate, which cannot be before today", example = """
            {"name": "Ana Costa", "email": "ana.costa@valdren.example", "password": "temporary-pass-1", "role": "USER", "endDate": "2027-06-30", "riderCategory": "CONTRACTOR"}""")
    public record CreateUserRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = 8, max = 72) String password,
            @NotNull Role role,
            LocalDate endDate,
            RiderCategory riderCategory) { }

    @Schema(description = "The new role of the account", example = """
            {"role": "OPERATOR"}""")
    public record ChangeRoleRequest(@NotNull Role role) { }

    @GetMapping
    @Operation(summary = "List accounts", description = "Admins only: 401 without login, 403 for other roles. "
            + "Each account shows its rider category (null when it has no rider account) and whether it pays a "
            + "deposit (CONTRACTOR and VISITOR).")
    @ApiResponse(responseCode = "200", description = "Every account")
    public List<UserSummary> list() {
        Map<Long, RiderCategory> categories = service.riderCategories();
        return service.list().stream().map(user -> UserSummary.from(user, categories.get(user.getId()))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account", description = "Admins only. Name, email, initial password "
            + "(8 to 72 characters), one role (USER, OPERATOR, TECHNICIAN, CLIENT_MANAGER, ADMIN) and an optional "
            + "end date (last day the account can log in). A USER also needs a rider category (WORKER, SECURITY_GUARD, "
            + "CONTRACTOR, VISITOR) and gets the rider account with the same id; CONTRACTOR and VISITOR need an end "
            + "date, receive EUR 40 of fictitious sandbox credit once for deposit holds, and are marked as paying "
            + "a deposit. Returns 400 for a missing or misplaced rider category or an end "
            + "date before today, and 409 when the email already exists, ignoring case.")
    @ApiResponse(responseCode = "201", description = "Account created")
    @ApiResponse(responseCode = "400", description = "email: must be a well-formed email address\n" + "password: size must be between 8 and 72\n" + UserService.CATEGORY_REQUIRED + "\n" + UserService.CATEGORY_ONLY_FOR_USER + "\n" + UserService.END_DATE_REQUIRED + "\n" + UserService.END_DATE_IN_PAST)
    @ApiResponse(responseCode = "409", description = UserService.DUPLICATE_EMAIL)
    public UserSummary create(@Valid @RequestBody CreateUserRequest request) {
        return UserSummary.from(service.create(request.name(), request.email(), request.password(),
                request.role(), request.endDate(), request.riderCategory()), request.riderCategory());
    }

    @PutMapping("/{id}/role")
    @Operation(summary = "Change an account's role", description = "Admins only. The new role applies from the "
            + "person's next login; tokens already issued keep the old role until they expire. Returns 404 for an "
            + "unknown account and 409 when it would remove the last admin.")
    @ApiResponse(responseCode = "200", description = "Account with its new role")
    @ApiResponse(responseCode = "400", description = "role: must not be null\n" + "role: the value is not valid")
    @ApiResponse(responseCode = "404", description = "Account not found")
    @ApiResponse(responseCode = "409", description = UserService.LAST_ADMIN)
    public UserSummary changeRole(@Parameter(description = "Id of the account", example = "4") @PathVariable Long id,
            @Valid @RequestBody ChangeRoleRequest request) {
        return UserSummary.from(service.changeRole(id, request.role()), service.riderCategoryOf(id).orElse(null));
    }
}
