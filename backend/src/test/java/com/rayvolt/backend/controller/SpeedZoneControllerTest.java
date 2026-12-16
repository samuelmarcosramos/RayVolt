package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.SpeedZone;
import com.rayvolt.backend.service.SpeedZoneService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(SpeedZoneController.class)
@ImportApiSecurity
@Tag("PT-68")
class SpeedZoneControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean SpeedZoneService service;

    private static RequestPostProcessor manager() {
        return jwt().jwt(token -> token.subject("1").claim("role", Role.CLIENT_MANAGER.name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Role.CLIENT_MANAGER));
    }

    private ResultActions setLimit(long id, String body) throws Exception {
        return mvc.perform(put("/api/rules/zones/" + id + "/speed-limit").with(manager())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void listsEachZoneWithItsAreaAndLimit() throws Exception {
        when(service.list()).thenReturn(List.of(new SpeedZone(2L, "Production yard", 40.6043, -8.7202, 120, 10)));
        mvc.perform(get("/api/rules/zones").with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[0].name").value("Production yard"))
                .andExpect(jsonPath("$[0].lat").value(40.6043))
                .andExpect(jsonPath("$[0].lon").value(-8.7202))
                .andExpect(jsonPath("$[0].radiusMeters").value(120))
                .andExpect(jsonPath("$[0].speedLimitKmh").value(10));
    }

    @Test
    void setsTheLimitInKmh() throws Exception {
        when(service.changeSpeedLimit(2L, 15))
                .thenReturn(new SpeedZone(2L, "Production yard", 40.6043, -8.7202, 120, 15));
        setLimit(2, "{\"speedLimitKmh\":15}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.speedLimitKmh").value(15));
    }

    @Test
    void aLimitOutsideTheRangeReturns400WithTheRule() throws Exception {
        when(service.changeSpeedLimit(2L, 26))
                .thenThrow(new BadRequestException("Speed limit must be between 5 and 25 km/h"));
        setLimit(2, "{\"speedLimitKmh\":26}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Speed limit must be between 5 and 25 km/h"));
    }

    @Test
    void anUnknownZoneReturns404() throws Exception {
        when(service.changeSpeedLimit(9L, 15)).thenThrow(new NotFoundException("Speed zone not found"));
        setLimit(9, "{\"speedLimitKmh\":15}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Speed zone not found"));
    }

    @Test
    void aMissingBodyReturns400() throws Exception {
        mvc.perform(put("/api/rules/zones/2/speed-limit").with(manager()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
