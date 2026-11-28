package com.logifleet.auth;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {
    final UserRepository users;
    final PasswordEncoder encoder;
    final JwtService jwt;

    AuthController(UserRepository u, PasswordEncoder e, JwtService j) {
        users = u;
        encoder = e;
        jwt = j;
    }

    @PostMapping("/register")
    ResponseEntity<?> register(@RequestBody AuthDtos.Credentials c) {
        if (c.username() == null || c.username().isBlank() || c.password() == null || c.password().isBlank()) {
            return ResponseEntity.badRequest().body("username and password required");
        }
        if (users.findByUsername(c.username()).isPresent()) {
            return ResponseEntity.status(409).body("username already exists");
        }

        String requestedRole = c.role() == null ? "" : c.role().trim();
        if (!requestedRole.isEmpty() && !"USER".equalsIgnoreCase(requestedRole)) {
            return ResponseEntity.badRequest().body("public registration only creates USER accounts");
        }

        User u = new User();
        u.username = c.username();
        u.password = encoder.encode(c.password());
        u.role = "USER";
        users.save(u);
        return ResponseEntity.status(201).body(new AuthDtos.TokenResponse(jwt.create(u), u.username, u.role));
    }

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody AuthDtos.Credentials c) {
        if (c.username() == null || c.username().isBlank() || c.password() == null || c.password().isBlank()) {
            return ResponseEntity.badRequest().body("username and password required");
        }

        return users.findByUsername(c.username())
                .filter(u -> encoder.matches(c.password(), u.password))
                .<ResponseEntity<?>>map(u -> ResponseEntity.ok(new AuthDtos.TokenResponse(jwt.create(u), u.username, u.role)))
                .orElseGet(() -> ResponseEntity.status(401).body("invalid credentials"));
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public List<AuthDtos.UserSummary> listUsers() {
        return users.findAllByOrderByUsernameAsc().stream()
                .map(this::toUserSummary)
                .toList();
    }

    @PatchMapping("/users/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> updateRole(
            @PathVariable("id") Long id,
            @RequestBody AuthDtos.RoleUpdate update
    ) {
        String role = update.role() == null ? "" : update.role().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("USER", "DISPATCHER", "ADMIN").contains(role)) {
            return ResponseEntity.badRequest().body("role must be USER, DISPATCHER or ADMIN");
        }

        User user = users.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.notFound().build();
        }

        user.role = role;
        return ResponseEntity.ok(toUserSummary(users.save(user)));
    }

    @DeleteMapping("/users/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteUser(@PathVariable("id") Long id, Authentication authentication) {
        User user = users.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.notFound().build();
        }
        if (authentication.getName().equals(user.username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body("Administrators cannot delete their own account");
        }

        users.delete(user);
        return ResponseEntity.noContent().build();
    }

    private AuthDtos.UserSummary toUserSummary(User user) {
        return new AuthDtos.UserSummary(user.id, user.username, user.role);
    }
}
