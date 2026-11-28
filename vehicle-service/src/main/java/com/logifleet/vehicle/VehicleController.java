package com.logifleet.vehicle;

import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/vehicles")
@PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER', 'USER', 'CUSTOMER')")
public class VehicleController {

    final VehicleRepository r;

    VehicleController(VehicleRepository r) {
        this.r = r;
    }

    @GetMapping
    public List<Vehicle> all(
            @RequestParam(name = "status", required = false) String status,
            Authentication authentication
    ) {
        String filterStatus = hasUserAccess(authentication) ? "AVAILABLE" : status;
        return filterStatus == null
                ? r.findAll()
                : r.findAll()
                        .stream()
                        .filter(v -> filterStatus.equalsIgnoreCase(v.status))
                        .toList();
    }

    @GetMapping("/{id}")
    public Vehicle one(@PathVariable("id") Long id, Authentication authentication) {
        Vehicle vehicle = findOne(id);
        if (hasUserAccess(authentication) && !"AVAILABLE".equalsIgnoreCase(vehicle.status)) {
            throw new AccessDeniedException("Customers can only view available vehicles");
        }
        return vehicle;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Vehicle> create(@RequestBody Vehicle v) {
        v.id = null;

        if (v.status == null) {
            v.status = "AVAILABLE";
        }

        return ResponseEntity.status(201).body(r.save(v));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Vehicle update(@PathVariable("id") Long id, @RequestBody Vehicle x) {
        Vehicle v = findOne(id);

        v.registrationNumber = x.registrationNumber;
        v.type = x.type;
        v.status = x.status;
        v.location = x.location;

        return r.save(v);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Vehicle status(@PathVariable("id") Long id, @RequestParam("status") String status) {
        Vehicle v = findOne(id);
        v.status = status.toUpperCase();
        return r.save(v);
    }

    @PatchMapping("/{id}/location")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Vehicle location(@PathVariable("id") Long id, @RequestParam("location") String location) {
        Vehicle v = findOne(id);
        v.location = location;
        return r.save(v);
    }

    private Vehicle findOne(Long id) {
        return r.findById(id).orElseThrow(() -> new NoSuchElementException("Vehicle not found"));
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }

    private boolean hasUserAccess(Authentication authentication) {
        return hasRole(authentication, "USER") || hasRole(authentication, "CUSTOMER");
    }
}
