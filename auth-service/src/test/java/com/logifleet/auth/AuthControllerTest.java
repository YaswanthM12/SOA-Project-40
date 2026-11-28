package com.logifleet.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.mock.web.MockHttpServletRequest;

class AuthControllerTest {

    @Test
    void jwtFilter_shouldAllowPublicAuthEndpointsWithoutToken() throws Exception {
        SecurityConfig.JwtFilter filter = new SecurityConfig.JwtFilter("logifleet-jwt-secret-key-1234567890");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServletPath("/auth/register");

        assertTrue(filter.shouldNotFilter(request));
    }

    @Test
    void register_shouldCreateUserAndHashPassword() {
        UserRepository users = mock(UserRepository.class);
        when(users.findByUsername("dispatcher")).thenReturn(Optional.empty());

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        JwtService jwtService = new JwtService("logifleet-jwt-secret-key-1234567890");
        AuthController controller = controller(users, encoder, jwtService);

        ResponseEntity<?> response = controller.register(
                new AuthDtos.Credentials("dispatcher", "Dispatch@123", null));

        assertEquals(201, response.getStatusCode().value());
        AuthDtos.TokenResponse body = (AuthDtos.TokenResponse) response.getBody();
        assertNotNull(body);
        assertEquals("dispatcher", body.username());
        assertEquals("USER", body.role());
        assertTrue(body.token().length() > 20);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).save(captor.capture());
        User saved = captor.getValue();
        assertTrue(encoder.matches("Dispatch@123", saved.password));
        assertEquals("USER", saved.role);
    }

    @Test
    void register_shouldRejectAdminRoleEscalation() {
        UserRepository users = mock(UserRepository.class);
        AuthController controller = controller(users, new BCryptPasswordEncoder(),
                new JwtService("logifleet-jwt-secret-key-1234567890"));

        ResponseEntity<?> response = controller.register(
                new AuthDtos.Credentials("attacker", "Password@123", "ADMIN"));

        assertEquals(400, response.getStatusCode().value());
        verify(users, org.mockito.Mockito.never()).save(any(User.class));
    }

    @Test
    void register_shouldRejectDispatcherRoleEscalation() {
        UserRepository users = mock(UserRepository.class);
        AuthController controller = controller(users, new BCryptPasswordEncoder(),
                new JwtService("logifleet-jwt-secret-key-1234567890"));

        ResponseEntity<?> response = controller.register(
                new AuthDtos.Credentials("dispatcher", "Password@123", "DISPATCHER"));

        assertEquals(400, response.getStatusCode().value());
        verify(users, org.mockito.Mockito.never()).save(any(User.class));
    }

    @Test
    void login_shouldAcceptValidCredentials() {
        UserRepository users = mock(UserRepository.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        User stored = new User();
        stored.username = "admin";
        stored.password = encoder.encode("Admin@123");
        stored.role = "ADMIN";
        when(users.findByUsername("admin")).thenReturn(Optional.of(stored));

        AuthController controller = controller(users, encoder, new JwtService("logifleet-jwt-secret-key-1234567890"));

        ResponseEntity<?> response = controller.login(
                new AuthDtos.Credentials("admin", "Admin@123", "ADMIN"));

        assertEquals(200, response.getStatusCode().value());
        AuthDtos.TokenResponse body = (AuthDtos.TokenResponse) response.getBody();
        assertNotNull(body);
        assertEquals("ADMIN", body.role());
    }

    private AuthController controller(UserRepository users, BCryptPasswordEncoder encoder, JwtService jwtService) {
        return new AuthController(users, encoder, jwtService);
    }
}
