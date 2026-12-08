package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserSummary;
import com.rayvolt.backend.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/users")
@SecurityRequirement(name = "bearer")
public class UserController {
    private final UserService service;

    public UserController(UserService service) { this.service = service; }

    public record CreateUserRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = 8, max = 72) String password,
            @NotNull Role role,
            LocalDate endDate,
            RiderCategory riderCategory) { }

    public record ChangeRoleRequest(@NotNull Role role) { }

    @GetMapping
    @Operation(summary = "List accounts", description = "Admins only: 401 without login, 403 for other roles.")
    public List<UserSummary> list() {
        return service.list().stream().map(UserSummary::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account", description = "Admins only. Name, email, initial password "
            + "(8 to 72 characters), one role (USER, OPERATOR, TECHNICIAN, CLIENT_MANAGER, ADMIN) and an optional "
            + "end date (last day the account can log in). A USER also needs a rider category (WORKER, SECURITY_GUARD, "
            + "CONTRACTOR, VISITOR) and gets the rider account with the same id; CONTRACTOR and VISITOR need an end "
            + "date. Returns 400 for a missing or misplaced rider category and 409 when the email already exists, "
            + "ignoring case.")
    public UserSummary create(@Valid @RequestBody CreateUserRequest request) {
        return UserSummary.from(service.create(request.name(), request.email(), request.password(),
                request.role(), request.endDate(), request.riderCategory()));
    }

    @PutMapping("/{id}/role")
    @Operation(summary = "Change an account's role", description = "Admins only. The new role applies from the "
            + "person's next login; tokens already issued keep the old role until they expire. Returns 404 for an "
            + "unknown account and 409 when it would remove the last admin.")
    public UserSummary changeRole(@PathVariable Long id, @Valid @RequestBody ChangeRoleRequest request) {
        return UserSummary.from(service.changeRole(id, request.role()));
    }
}
