package com.logifleet.trip;

import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:trip-it;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "app.jwt.secret=integration-test-jwt-secret-key-must-be-at-least-32-bytes"
})
@AutoConfigureMockMvc
class TripWorkflowIntegrationTest {

    private static final String SECRET = "integration-test-jwt-secret-key-must-be-at-least-32-bytes";

    @Autowired
    MockMvc mvc;

    @Autowired
    TripRepository trips;

    @MockitoBean
    VehicleClient vehicles;

    @MockitoBean
    MaintenanceClient maintenance;

    @BeforeEach
    void resetState() {
        trips.deleteAll();
        reset(vehicles, maintenance);
    }

    @Test
    void dispatcherCanAssignStartAndCompleteTripAndVehicleIsReleased() throws Exception {
        when(vehicles.get(5L)).thenReturn(Map.of("status", "AVAILABLE"));
        when(maintenance.clear(5L)).thenReturn(Map.of("clear", true));

        mvc.perform(post("/trips")
                        .header("Authorization", dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": 5,
                                  "driverId": "DRV-105",
                                  "origin": "Bengaluru",
                                  "destination": "Chennai"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tripStatus").value("ASSIGNED"));

        Trip trip = trips.findAll().get(0);
        verify(vehicles).status(5L, "ON_TRIP");

        mvc.perform(patch("/trips/{id}/status", trip.id)
                        .queryParam("status", "IN_PROGRESS")
                        .header("Authorization", dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripStatus").value("IN_PROGRESS"));

        mvc.perform(patch("/trips/{id}/status", trip.id)
                        .queryParam("status", "COMPLETED")
                        .header("Authorization", dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripStatus").value("COMPLETED"));

        verify(vehicles).status(5L, "AVAILABLE");
    }

    @Test
    void assignmentIsRejectedWhenMaintenanceIsOpen() throws Exception {
        when(vehicles.get(5L)).thenReturn(Map.of("status", "AVAILABLE"));
        when(maintenance.clear(5L)).thenReturn(Map.of("clear", false));

        mvc.perform(post("/trips")
                        .header("Authorization", dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": 5,
                                  "driverId": "DRV-105",
                                  "origin": "Bengaluru",
                                  "destination": "Chennai"
                                }
                                """))
                .andExpect(status().isConflict());

        org.junit.jupiter.api.Assertions.assertEquals(0, trips.count());
    }

    @Test
    void customerCanRequestOwnTripAndDispatcherCanAcceptIt() throws Exception {
        when(vehicles.get(5L)).thenReturn(Map.of("status", "AVAILABLE"));
        when(maintenance.clear(5L)).thenReturn(Map.of("clear", true));

        mvc.perform(post("/trips/request")
                        .header("Authorization", userToken("rider-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": 5,
                                  "origin": "Bengaluru",
                                  "destination": "Chennai"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tripStatus").value("REQUESTED"))
                .andExpect(jsonPath("$.requestedBy").value("rider-1"));

        Trip request = trips.findAll().get(0);
        verify(vehicles, never()).status(5L, "ON_TRIP");

        mvc.perform(get("/trips").header("Authorization", userToken("rider-1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(request.id));

        mvc.perform(get("/trips").header("Authorization", userToken("rider-2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get("/trips").header("Authorization", dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mvc.perform(get("/trips/{id}", request.id)
                        .header("Authorization", userToken("rider-2")))
                .andExpect(status().isForbidden());

        mvc.perform(post("/trips")
                        .header("Authorization", userToken("rider-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": 5,
                                  "driverId": "DRV-105",
                                  "origin": "Bengaluru",
                                  "destination": "Chennai"
                                }
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/trips/{id}/accept", request.id)
                        .header("Authorization", userToken("rider-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "driverId": "DRV-105"
                                }
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/trips/{id}/accept", request.id)
                        .header("Authorization", dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "driverId": "DRV-105"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$.driverId").value("DRV-105"))
                .andExpect(jsonPath("$.requestedBy").value("rider-1"));

        verify(vehicles).status(5L, "ON_TRIP");
    }

    @Test
    void customerTripRequestIsNotAcceptedIfVehicleIsNoLongerAvailable() throws Exception {
        when(vehicles.get(5L)).thenReturn(
                Map.of("status", "AVAILABLE"),
                Map.of("status", "ON_TRIP"));
        when(maintenance.clear(5L)).thenReturn(Map.of("clear", true));

        mvc.perform(post("/trips/request")
                        .header("Authorization", userToken("rider-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": 5,
                                  "origin": "Bengaluru",
                                  "destination": "Chennai"
                                }
                                """))
                .andExpect(status().isCreated());

        Trip request = trips.findAll().get(0);
        mvc.perform(patch("/trips/{id}/accept", request.id)
                        .header("Authorization", dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "driverId": "DRV-105"
                                }
                                """))
                .andExpect(status().isConflict());

        org.junit.jupiter.api.Assertions.assertEquals("REQUESTED", trips.findById(request.id).orElseThrow().tripStatus);
        verify(vehicles, never()).status(5L, "ON_TRIP");
    }

    @Test
    void customerTripRequestIsNotAcceptedIfVehicleHasOpenMaintenance() throws Exception {
        when(vehicles.get(5L)).thenReturn(
                Map.of("status", "AVAILABLE"),
                Map.of("status", "AVAILABLE"));
        when(maintenance.clear(5L)).thenReturn(
                Map.of("clear", true),
                Map.of("clear", false));

        mvc.perform(post("/trips/request")
                        .header("Authorization", userToken("rider-1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": 5,
                                  "origin": "Bengaluru",
                                  "destination": "Chennai"
                                }
                                """))
                .andExpect(status().isCreated());

        Trip request = trips.findAll().get(0);
        mvc.perform(patch("/trips/{id}/accept", request.id)
                        .header("Authorization", dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "driverId": "DRV-105"
                                }
                                """))
                .andExpect(status().isConflict());

        org.junit.jupiter.api.Assertions.assertEquals("REQUESTED", trips.findById(request.id).orElseThrow().tripStatus);
        verify(vehicles, never()).status(5L, "ON_TRIP");
    }

    @Test
    void protectedTripEndpointsRejectRequestsWithoutToken() throws Exception {
        mvc.perform(get("/trips"))
                .andExpect(status().isUnauthorized());
    }

    private String dispatcherToken() {
        return token("dispatcher", "DISPATCHER");
    }

    private String userToken(String username) {
        return token(username, "USER");
    }

    private String token(String username, String role) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return "Bearer " + Jwts.builder()
                .subject(username)
                .claim("role", role)
                .signWith(key)
                .compact();
    }
}
