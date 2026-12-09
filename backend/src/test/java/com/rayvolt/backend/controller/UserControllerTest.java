package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.service.UserService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(UserController.class)
@ImportApiSecurity
@Tag("PT-10")
class UserControllerTest {
    private static final String VALID = """
            {"name":"Rui Contractor","email":"rui@valdren.example","password":"Initial-pass","role":"USER",
             "endDate":"2027-01-31","riderCategory":"CONTRACTOR"}""";

    @Autowired MockMvc mvc;
    @MockitoBean UserService service;

    private static RequestPostProcessor as(Role role) {
        return jwt().jwt(token -> token.subject("1").claim("role", role.name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static UserAccount account(Role role) {
        UserAccount user = new UserAccount("Rui Contractor", "rui@valdren.example", "hash", role,
                LocalDate.parse("2027-01-31"));
        ReflectionTestUtils.setField(user, "id", 7L);
        return user;
    }

    private static String body(String name, String email, String password, String role) {
        return "{\"name\":" + name + ",\"email\":" + email + ",\"password\":" + password + ",\"role\":" + role + "}";
    }

    @Test
    void adminCreatesAnAccountWithNameEmailAndRole() throws Exception {
        when(service.create("Rui Contractor", "rui@valdren.example", "Initial-pass", Role.USER,
                LocalDate.parse("2027-01-31"), RiderCategory.CONTRACTOR)).thenReturn(account(Role.USER));
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.email").value("rui@valdren.example"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.endDate").value("2027-01-31"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void riderDetailsTheServiceRejectsReturn400() throws Exception {
        when(service.create(any(), any(), any(), any(), any(), any()))
                .thenThrow(new BadRequestException("Contractor and visitor accounts need an end date"));
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Contractor and visitor accounts need an end date"));
    }

    @Test
    void unknownRiderCategoryReturns400WithoutCallingTheService() throws Exception {
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID.replace("CONTRACTOR", "PILOT")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void duplicateEmailReturns409() throws Exception {
        when(service.create(any(), any(), any(), any(), any(), any()))
                .thenThrow(new ConflictException("An account with this email already exists"));
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("An account with this email already exists"));
    }

    @Test
    void passwordNeedsAtLeastEightCharacters() throws Exception {
        when(service.create(any(), any(), any(), any(), any(), any())).thenReturn(account(Role.USER));
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("\"Rui\"", "\"rui@valdren.example\"", "\"1234567\"", "\"USER\"")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                        .content(body("\"Rui\"", "\"rui@valdren.example\"", "\"12345678\"", "\"USER\"")))
                .andExpect(status().isCreated());
        verify(service, times(1)).create(any(), any(), any(), any(), any(), any());
    }

    @Test
    void missingOrInvalidFieldsReturn400WithoutCallingTheService() throws Exception {
        String[] invalid = {
                body("\" \"", "\"rui@valdren.example\"", "\"Initial-pass\"", "\"USER\""),
                body("\"Rui\"", "\"not-an-email\"", "\"Initial-pass\"", "\"USER\""),
                body("\"Rui\"", "\"rui@valdren.example\"", "null", "\"USER\""),
                body("\"Rui\"", "\"rui@valdren.example\"", "\"Initial-pass\"", "null"),
                body("\"Rui\"", "\"rui@valdren.example\"", "\"Initial-pass\"", "\"SUPERUSER\""),
        };
        for (String request : invalid) {
            mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(request))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void adminChangesARole() throws Exception {
        when(service.changeRole(7L, Role.OPERATOR)).thenReturn(account(Role.OPERATOR));
        mvc.perform(put("/api/users/7/role").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OPERATOR"));
    }

    @Test
    void changingAnUnknownAccountReturns404AndTheLastAdminReturns409() throws Exception {
        when(service.changeRole(99L, Role.USER)).thenThrow(new NotFoundException("Account not found"));
        when(service.changeRole(1L, Role.USER)).thenThrow(new ConflictException("At least one admin account must remain"));
        mvc.perform(put("/api/users/99/role").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"USER\"}")).andExpect(status().isNotFound());
        mvc.perform(put("/api/users/1/role").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"USER\"}")).andExpect(status().isConflict());
    }

    @Test
    void adminListsAccounts() throws Exception {
        when(service.list()).thenReturn(List.of(account(Role.TECHNICIAN)));
        mvc.perform(get("/api/users").with(as(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("TECHNICIAN"));
    }

    @Test
    void withoutLoginEveryAccountEndpointReturns401() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/users/7/role").contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = "ADMIN", mode = EnumSource.Mode.EXCLUDE)
    void otherRolesCannotCreateAccountsOrChangeRoles(Role role) throws Exception {
        mvc.perform(post("/api/users").with(as(role)).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Your role does not have access to this feature"));
        mvc.perform(put("/api/users/7/role").with(as(role)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users").with(as(role))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Tag("PT-11")
    @Test
    void aCreatedContractorIsMarkedAsPayingADeposit() throws Exception {
        when(service.create(any(), any(), any(), any(), any(), any())).thenReturn(account(Role.USER));
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.riderCategory").value("CONTRACTOR"))
                .andExpect(jsonPath("$.paysDeposit").value(true));
    }

    @Tag("PT-11")
    @Test
    void anEndDateInThePastReturns400WithTheRule() throws Exception {
        when(service.create(any(), any(), any(), any(), any(), any()))
                .thenThrow(new BadRequestException("The end date cannot be in the past"));
        mvc.perform(post("/api/users").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID.replace("2027-01-31", "2020-01-01")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The end date cannot be in the past"));
    }

    @Tag("PT-11")
    @Test
    void theListShowsEachRiderCategoryAndWhoPaysADeposit() throws Exception {
        UserAccount worker = new UserAccount("Wanda", "wanda@valdren.example", "hash", Role.USER, null);
        ReflectionTestUtils.setField(worker, "id", 8L);
        UserAccount operator = new UserAccount("Olga", "olga@valdren.example", "hash", Role.OPERATOR, null);
        ReflectionTestUtils.setField(operator, "id", 9L);
        when(service.list()).thenReturn(List.of(account(Role.USER), worker, operator));
        when(service.riderCategories()).thenReturn(Map.of(7L, RiderCategory.VISITOR, 8L, RiderCategory.WORKER));
        mvc.perform(get("/api/users").with(as(Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].riderCategory").value("VISITOR"))
                .andExpect(jsonPath("$[0].paysDeposit").value(true))
                .andExpect(jsonPath("$[1].riderCategory").value("WORKER"))
                .andExpect(jsonPath("$[1].paysDeposit").value(false))
                .andExpect(jsonPath("$[2].riderCategory").doesNotExist())
                .andExpect(jsonPath("$[2].paysDeposit").value(false));
    }

    @Tag("PT-11")
    @Test
    void aChangedRoleKeepsTheRiderCategory() throws Exception {
        when(service.changeRole(7L, Role.USER)).thenReturn(account(Role.USER));
        when(service.riderCategoryOf(7L)).thenReturn(Optional.of(RiderCategory.CONTRACTOR));
        mvc.perform(put("/api/users/7/role").with(as(Role.ADMIN)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paysDeposit").value(true));
    }
}
