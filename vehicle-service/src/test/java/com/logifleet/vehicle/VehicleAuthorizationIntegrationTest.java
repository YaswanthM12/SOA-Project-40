package com.logifleet.vehicle;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:vehicle-auth-it;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "app.jwt.secret=integration-test-jwt-secret-key-must-be-at-least-32-bytes"
})
@AutoConfigureMockMvc
class VehicleAuthorizationIntegrationTest {

    private static final String SECRET = "integration-test-jwt-secret-key-must-be-at-least-32-bytes";

    @Autowired
    MockMvc mvc;

    @Autowired
    VehicleRepository repository;

    @Test
    void dispatcherCanReadButCannotCreateVehicles() throws Exception {
        mvc.perform(get("/vehicles").header("Authorization", token("DISPATCHER")))
                .andExpect(status().isOk());

        mvc.perform(post("/vehicles")
                        .header("Authorization", token("DISPATCHER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("DISPATCHER1")))
                .andExpect(status().isForbidden());

        mvc.perform(post("/vehicles")
                        .header("Authorization", token("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("ADMIN001")))
                .andExpect(status().isCreated());
    }

    @Test
    void customerCanReadVehiclesButCannotChangeThem() throws Exception {
        mvc.perform(get("/vehicles?status=AVAILABLE").header("Authorization", token("USER")))
                .andExpect(status().isOk());

        mvc.perform(post("/vehicles")
                        .header("Authorization", token("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(vehicleJson("CUSTOMER1")))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerOnlySeesAvailableVehiclesAndCannotUpdateVehicleStatus() throws Exception {
        repository.deleteAll();
        Vehicle available = repository.save(vehicle("AVAILABLE1", "AVAILABLE"));
        Vehicle unavailable = repository.save(vehicle("ONTRIP1", "ON_TRIP"));
        String customerToken = token("USER");

        mvc.perform(get("/vehicles?status=ON_TRIP").header("Authorization", customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(available.id));

        mvc.perform(get("/vehicles/{id}", unavailable.id).header("Authorization", customerToken))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/vehicles/{id}/status", available.id)
                        .queryParam("status", "ON_TRIP")
                        .header("Authorization", customerToken))
                .andExpect(status().isForbidden());
    }

    private Vehicle vehicle(String registrationNumber, String status) {
        Vehicle vehicle = new Vehicle();
        vehicle.registrationNumber = registrationNumber;
        vehicle.type = "TRUCK";
        vehicle.status = status;
        vehicle.location = "Bengaluru";
        return vehicle;
    }

    private String vehicleJson(String registrationNumber) {
        return """
                {
                  "registrationNumber": "%s",
                  "type": "TRUCK",
                  "status": "AVAILABLE",
                  "location": "Bengaluru"
                }
                """.formatted(registrationNumber);
    }

    private String token(String role) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return "Bearer " + Jwts.builder()
                .subject("test-user")
                .claim("role", role)
                .signWith(key)
                .compact();
    }
}
