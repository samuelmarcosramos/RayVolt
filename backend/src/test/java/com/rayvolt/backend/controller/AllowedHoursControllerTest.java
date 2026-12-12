package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.service.CategoryRulesService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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

/** PT-50: the client manager reads and sets the allowed hours of each rider role. */
@WebMvcTest(CategoryRulesController.class)
@ImportApiSecurity
@Tag("PT-50")
class AllowedHoursControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean CategoryRulesService service;

    private static RequestPostProcessor as(Role role) {
        return jwt().jwt(token -> token.subject("1").claim("role", role.name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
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
    void clientManagerSetsTheStartAndEndHourOfARole() throws Exception {
        when(service.changeHours(RiderCategory.WORKER, LocalTime.of(8, 0), LocalTime.of(18, 0)))
                .thenReturn(new CategoryRules(RiderCategory.WORKER, 30, LocalTime.of(8, 0), LocalTime.of(18, 0),
                        "Europe/Lisbon", List.of("standard", "cargo", "patrol")));
        setHours("WORKER", "{\"allowedFrom\":\"08:00\",\"allowedUntil\":\"18:00\"}", Role.CLIENT_MANAGER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("WORKER"))
                .andExpect(jsonPath("$.allowedFrom").value(org.hamcrest.Matchers.startsWith("08:00")))
                .andExpect(jsonPath("$.allowedUntil").value(org.hamcrest.Matchers.startsWith("18:00")))
                .andExpect(jsonPath("$.timeZone").value("Europe/Lisbon"));
    }

    @Test
    void theListShowsTheHoursOfEachRole() throws Exception {
        when(service.list()).thenReturn(List.of(new CategoryRules(RiderCategory.WORKER, 30, LocalTime.of(8, 0),
                LocalTime.of(18, 0), "Europe/Lisbon", List.of("standard", "cargo", "patrol"))));
        mvc.perform(get("/api/rules/categories").with(as(Role.CLIENT_MANAGER)))
                .andExpect(jsonPath("$[0].allowedFrom").value(org.hamcrest.Matchers.startsWith("08:00")))
                .andExpect(jsonPath("$[0].allowedUntil").value(org.hamcrest.Matchers.startsWith("18:00")));
    }

    @Test
    void missingHoursReturn400WithTheRule() throws Exception {
        when(service.changeHours(RiderCategory.WORKER, LocalTime.of(8, 0), null))
                .thenThrow(new BadRequestException("Start and end hour are required"));
        setHours("WORKER", "{\"allowedFrom\":\"08:00\"}", Role.CLIENT_MANAGER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Start and end hour are required"));
    }

    @Test
    void anInvalidTimeReturns400WithoutCallingTheService() throws Exception {
        setHours("WORKER", "{\"allowedFrom\":\"25:00\",\"allowedUntil\":\"18:00\"}", Role.CLIENT_MANAGER)
                .andExpect(status().isBadRequest());
        verify(service, never()).changeHours(any(), any(), any());
    }
}
