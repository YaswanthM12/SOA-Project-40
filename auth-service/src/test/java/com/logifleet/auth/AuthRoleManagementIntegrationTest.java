package com.logifleet.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth-role-it;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "app.jwt.secret=integration-test-jwt-secret-key-must-be-at-least-32-bytes"
})
@AutoConfigureMockMvc
class AuthRoleManagementIntegrationTest {

    private static final String SECRET = "integration-test-jwt-secret-key-must-be-at-least-32-bytes";

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository users;

    @BeforeEach
    void clearUsers() {
        users.deleteAll();
    }

    @Test
    void onlyAdminsCanListAccountsAndPasswordsAreNotReturned() throws Exception {
        registerUser("rider");

        mvc.perform(get("/auth/users"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/auth/users").header("Authorization", token("rider", "USER")))
                .andExpect(status().isForbidden());

        mvc.perform(get("/auth/users").header("Authorization", token("admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("rider"))
                .andExpect(jsonPath("$[0].role").value("USER"))
                .andExpect(jsonPath("$[0].password").doesNotExist());
    }

    @Test
    void adminsCanDeleteOtherAccountsButCannotDeleteTheirOwn() throws Exception {
        registerUser("rider");
        Long riderId = users.findByUsername("rider").orElseThrow().id;

        mvc.perform(delete("/auth/users/{id}", riderId)
                        .header("Authorization", token("rider", "USER")))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/auth/users/{id}", riderId)
                        .header("Authorization", token("admin", "ADMIN")))
                .andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertFalse(users.existsById(riderId));

        User admin = new User();
        admin.username = "admin";
        admin.password = "hashed-password";
        admin.role = "ADMIN";
        admin = users.saveAndFlush(admin);
        Long adminId = admin.id;

        mvc.perform(delete("/auth/users/{id}", adminId)
                        .header("Authorization", token("admin", "ADMIN")))
                .andExpect(status().isConflict());
        org.junit.jupiter.api.Assertions.assertTrue(users.existsById(adminId));

        mvc.perform(delete("/auth/users/{id}", Long.MAX_VALUE)
                        .header("Authorization", token("admin", "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminsCanChangeRolesAndTheUpdatedRoleIsIssuedOnLogin() throws Exception {
        registerUser("rider");
        Long userId = users.findByUsername("rider").orElseThrow().id;

        mvc.perform(patch("/auth/users/{id}/role", userId)
                        .header("Authorization", token("rider", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "role": "DISPATCHER"
                                }
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/auth/users/{id}/role", userId)
                        .header("Authorization", token("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "role": "DISPATCHER"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("rider"))
                .andExpect(jsonPath("$.role").value("DISPATCHER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        mvc.perform(post("/auth/login")
                        .servletPath("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "rider",
                                  "password": "Password@123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DISPATCHER"));

        mvc.perform(patch("/auth/users/{id}/role", userId)
                        .header("Authorization", token("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "role": "CUSTOMER"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    private void registerUser(String username) throws Exception {
        mvc.perform(post("/auth/register")
                        .servletPath("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "Password@123"
                                }
                                """.formatted(username)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));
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
