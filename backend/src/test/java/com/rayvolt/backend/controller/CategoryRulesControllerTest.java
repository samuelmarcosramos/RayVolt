package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.service.CategoryRulesService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import java.time.LocalTime;
import java.util.List;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CategoryRulesController.class)
@ImportApiSecurity
@Tag("PT-49")
class CategoryRulesControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean CategoryRulesService service;

    private static RequestPostProcessor as(Role role) {
        return jwt().jwt(token -> token.subject("1").claim("role", role.name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static CategoryRules allDay(RiderCategory category, int maxMinutes) {
        return new CategoryRules(category, maxMinutes, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon");
    }

    private org.springframework.test.web.servlet.ResultActions setMax(String category, String body, Role role)
            throws Exception {
        return mvc.perform(put("/api/rules/categories/" + category + "/max-minutes").with(as(role))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private org.springframework.test.web.servlet.ResultActions setHours(String category, String body, Role role)
            throws Exception {
        return mvc.perform(put("/api/rules/categories/" + category + "/hours").with(as(role))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void clientManagerReadsTheMaxTripTimeOfEachCategory() throws Exception {
        when(service.list()).thenReturn(List.of(allDay(RiderCategory.WORKER, 30),
                allDay(RiderCategory.VISITOR, 20)));
        mvc.perform(get("/api/rules/categories").with(as(Role.CLIENT_MANAGER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("WORKER"))
                .andExpect(jsonPath("$[0].maxMinutes").value(30))
                .andExpect(jsonPath("$[1].category").value("VISITOR"))
                .andExpect(jsonPath("$[1].maxMinutes").value(20));
    }

    @Test
    void clientManagerSetsTheMaxTripTimeInMinutes() throws Exception {
        when(service.changeMaxMinutes(RiderCategory.VISITOR, 45)).thenReturn(allDay(RiderCategory.VISITOR, 45));
        setMax("VISITOR", "{\"maxMinutes\":45}", Role.CLIENT_MANAGER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("VISITOR"))
                .andExpect(jsonPath("$.maxMinutes").value(45));
    }

    @Test
    void aValueNotGreaterThanZeroReturns400WithTheRule() throws Exception {
        when(service.changeMaxMinutes(RiderCategory.VISITOR, 0))
                .thenThrow(new BadRequestException("Max trip time must be greater than 0 minutes"));
        setMax("VISITOR", "{\"maxMinutes\":0}", Role.CLIENT_MANAGER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Max trip time must be greater than 0 minutes"));
    }

    @Test
    void aNonNumericValueOrUnknownCategoryReturns400WithoutCallingTheService() throws Exception {
        setMax("VISITOR", "{\"maxMinutes\":\"soon\"}", Role.CLIENT_MANAGER).andExpect(status().isBadRequest());
        setMax("PILOT", "{\"maxMinutes\":45}", Role.CLIENT_MANAGER).andExpect(status().isBadRequest());
        verify(service, never()).changeMaxMinutes(any(), any());
    }

    @Test
    void aCategoryWithoutPolicyReturns404() throws Exception {
        when(service.changeMaxMinutes(RiderCategory.WORKER, 45))
                .thenThrow(new NotFoundException("No trip policy configured for this rider category"));
        setMax("WORKER", "{\"maxMinutes\":45}", Role.CLIENT_MANAGER).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = "CLIENT_MANAGER", mode = EnumSource.Mode.EXCLUDE)
    void otherRolesCannotReadOrChangeTheMaxTripTime(Role role) throws Exception {
        mvc.perform(get("/api/rules/categories").with(as(role))).andExpect(status().isForbidden());
        setMax("WORKER", "{\"maxMinutes\":45}", role).andExpect(status().isForbidden());
        setHours("WORKER", "{\"allowedFrom\":\"08:00\",\"allowedUntil\":\"18:00\"}", role)
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Tag("PT-50")
    @Test
    void clientManagerSetsTheStartAndEndHourOfARole() throws Exception {
        when(service.changeHours(RiderCategory.WORKER, LocalTime.of(8, 0), LocalTime.of(18, 0)))
                .thenReturn(new CategoryRules(RiderCategory.WORKER, 30, LocalTime.of(8, 0), LocalTime.of(18, 0),
                        "Europe/Lisbon"));
        setHours("WORKER", "{\"allowedFrom\":\"08:00\",\"allowedUntil\":\"18:00\"}", Role.CLIENT_MANAGER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("WORKER"))
                .andExpect(jsonPath("$.allowedFrom").value(org.hamcrest.Matchers.startsWith("08:00")))
                .andExpect(jsonPath("$.allowedUntil").value(org.hamcrest.Matchers.startsWith("18:00")))
                .andExpect(jsonPath("$.timeZone").value("Europe/Lisbon"));
    }

    @Tag("PT-50")
    @Test
    void theListShowsTheHoursOfEachRole() throws Exception {
        when(service.list()).thenReturn(List.of(new CategoryRules(RiderCategory.WORKER, 30, LocalTime.of(8, 0),
                LocalTime.of(18, 0), "Europe/Lisbon")));
        mvc.perform(get("/api/rules/categories").with(as(Role.CLIENT_MANAGER)))
                .andExpect(jsonPath("$[0].allowedFrom").value(org.hamcrest.Matchers.startsWith("08:00")))
                .andExpect(jsonPath("$[0].allowedUntil").value(org.hamcrest.Matchers.startsWith("18:00")));
    }

    @Tag("PT-50")
    @Test
    void missingHoursReturn400WithTheRule() throws Exception {
        when(service.changeHours(RiderCategory.WORKER, LocalTime.of(8, 0), null))
                .thenThrow(new BadRequestException("Start and end hour are required"));
        setHours("WORKER", "{\"allowedFrom\":\"08:00\"}", Role.CLIENT_MANAGER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Start and end hour are required"));
    }

    @Tag("PT-50")
    @Test
    void anInvalidTimeReturns400WithoutCallingTheService() throws Exception {
        setHours("WORKER", "{\"allowedFrom\":\"25:00\",\"allowedUntil\":\"18:00\"}", Role.CLIENT_MANAGER)
                .andExpect(status().isBadRequest());
        verify(service, never()).changeHours(any(), any(), any());
    }
}
