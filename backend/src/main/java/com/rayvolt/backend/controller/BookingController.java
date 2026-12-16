package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.TripBooking;
import com.rayvolt.backend.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/bookings")
@SecurityRequirement(name = "bearer")
@Tag(name = "bookings")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
public class BookingController {
    /** The 400 of a missing or wrong scooter ID, as ApiExceptionHandler words it. */
    static final String SCOOTER_ID_INVALID = "scooterId: must not be null\nscooterId: must be greater than 0";
    /** Why a rider may not book or start a trip on a scooter (TripPolicy and TripRider), as an example. */
    static final String RIDE_FORBIDDEN = SecurityConfig.ACCESS_DENIED + "\nRider account not found\n"
            + "No trip policy configured for this rider category\nRider account is disabled or expired\n"
            + "This rider category cannot use scooter type cargo\nScooter use is allowed from 07:00 until 20:00 (Europe/Lisbon)";
    static final String READY_AT_HUB = "Scooter must be locked at its hub without a reported fault";
    static final String LOW_BATTERY = "Battery must be at least 10%";
    private final BookingService service;

    public BookingController(BookingService service) { this.service = service; }

    @GetMapping("/current")
    @Operation(summary = "Read the authenticated rider's active booking", description = "Riders (USER) only. Returns "
            + "the owner and exact expiry for a page refresh, or 204 if there is no unexpired booking.")
    @ApiResponse(responseCode = "200", description = "The active booking")
    @ApiResponse(responseCode = "204", description = "No unexpired booking")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Rider account not found")
    public ResponseEntity<TripBooking> current(Principal principal) {
        return service.current(UserIdentity.requireId(principal)).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Book a scooter for ten minutes", description = "Riders (USER) only. Uses the authenticated "
            + "rider ID and server-owned account, policy and telemetry data. Returns the scooter ID, rider ID and exact "
            + "expiry instant. No payment hold or unlock is made. Returns 401 without authentication, "
            + "403 for account or policy restrictions, 404 for an unknown scooter, and 409 for an "
            + "unavailable scooter, low battery or an existing booking or trip.")
    @ApiResponse(responseCode = "201", description = "Scooter booked")
    @ApiResponse(responseCode = "400", description = SCOOTER_ID_INVALID)
    @ApiResponse(responseCode = "403", description = RIDE_FORBIDDEN)
    @ApiResponse(responseCode = "404", description = "Scooter not found")
    @ApiResponse(responseCode = "409", description = "Rider already has an active booking or trip\n" + "Only an available scooter can be booked\n" + "Scooter telemetry is required to book\n" + READY_AT_HUB + "\n" + LOW_BATTERY)
    public TripBooking book(Principal principal, @Valid @RequestBody BookingRequest request) {
        return service.book(UserIdentity.requireId(principal), request.scooterId());
    }

    @DeleteMapping("/{scooterId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Cancel the rider's booking at no cost", description = "Riders (USER) only. The path "
            + "identifies the booked scooter. Only the owner may cancel before expiry. Returns 401 without "
            + "authentication, 403 for another rider's booking, 404 for a missing booking and 409 at or after expiry. "
            + "A scooter already moved to maintenance is not made available.")
    @ApiResponse(responseCode = "204", description = "Booking cancelled")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Rider account not found\n" + "Only the booking owner can cancel it")
    @ApiResponse(responseCode = "404", description = "Scooter not found\n" + "Booking not found")
    @ApiResponse(responseCode = "409", description = "Booking belongs to another rider or has expired")
    public void cancel(Principal principal,
            @Parameter(description = "Id of the booked scooter", example = "12") @PathVariable Long scooterId) {
        service.cancel(UserIdentity.requireId(principal), scooterId);
    }

    @Schema(description = "The scooter to book", example = """
            {"scooterId": 12}""")
    public record BookingRequest(@NotNull @Positive Long scooterId) { }
}
