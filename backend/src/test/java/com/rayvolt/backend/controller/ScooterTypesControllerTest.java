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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CategoryRulesController.class)
@ImportApiSecurity
@Tag("PT-51")
class ScooterTypesControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean CategoryRulesService service;

    private ResultActions setTypes(String category, String body) throws Exception {
        return mvc.perform(put("/api/rules/categories/" + category + "/types")
                .with(jwt().jwt(token -> token.subject("1").claim("role", Role.CLIENT_MANAGER.name()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CLIENT_MANAGER")))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void theChosenTypesReachTheServiceAndTheSavedRulesComeBack() throws Exception {
        when(service.changeTypes(RiderCategory.SECURITY_GUARD, Set.of("standard", "patrol")))
                .thenReturn(new CategoryRules(RiderCategory.SECURITY_GUARD, 30, LocalTime.MIN, LocalTime.MIN,
                        "Europe/Lisbon", List.of("standard", "patrol")));

        setTypes("SECURITY_GUARD", "{\"types\":[\"standard\",\"patrol\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("SECURITY_GUARD"))
                .andExpect(jsonPath("$.allowedTypes[0]").value("standard"))
                .andExpect(jsonPath("$.allowedTypes[1]").value("patrol"))
                .andExpect(jsonPath("$.allowedTypes.length()").value(2));
    }

    @Test
    void anInvalidListIsA400WithTheReason() throws Exception {
        when(service.changeTypes(RiderCategory.WORKER, Set.of()))
                .thenThrow(new BadRequestException("Choose at least one scooter type"));

        setTypes("WORKER", "{\"types\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Choose at least one scooter type"));
    }

    @Test
    void aCategoryWithoutAPolicyIsA404() throws Exception {
        when(service.changeTypes(RiderCategory.VISITOR, Set.of("standard")))
                .thenThrow(new NotFoundException(CategoryRulesService.NO_POLICY));

        setTypes("VISITOR", "{\"types\":[\"standard\"]}").andExpect(status().isNotFound());
    }

    @Test
    void anUnknownCategoryNeverReachesTheService() throws Exception {
        setTypes("PILOT", "{\"types\":[\"standard\"]}").andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}
