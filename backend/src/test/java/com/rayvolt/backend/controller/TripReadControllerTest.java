package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.service.TripReadService;
import com.rayvolt.backend.model.Trip;
import java.time.Instant;
import java.math.BigDecimal;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;

@ImportApiSecurity
@WebMvcTest(TripReadController.class)
@Tag("PT-16")
class TripReadControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean TripReadService service;

    @Test
    void anonymousCannotReadTripState() throws Exception {
        mvc.perform(get("/api/trips/current")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/trips/3")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void noActiveTripReturns204() throws Exception {
        mvc.perform(get("/api/trips/current").with(rider("1"))).andExpect(status().isNoContent());
        verify(service).current(1L);
    }

    @Test
    void readsTheAuthenticatedRidersSavedOutcome() throws Exception {
        when(service.get(3L, 1L)).thenReturn(new Trip(1L, 7L, Instant.EPOCH, 2L, 0, 30, BigDecimal.ONE));
        mvc.perform(get("/api/trips/3").with(rider("1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.riderId").value(1));
    }

}
