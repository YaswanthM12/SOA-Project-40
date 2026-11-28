package com.logifleet.trip;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trips")
@PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER', 'USER', 'CUSTOMER')")
public class TripController {

    final TripRepository r;
    final VehicleClient vehicles;
    final MaintenanceClient maintenance;

    TripController(TripRepository r, VehicleClient v, MaintenanceClient m) {
        this.r = r;
        vehicles = v;
        maintenance = m;
    }

    @GetMapping
    public List<Trip> all(
            @RequestParam(name = "vehicleId", required = false) Long vehicleId,
            Authentication authentication
    ) {
        if (hasUserAccess(authentication)) {
            return vehicleId == null
                    ? r.findByRequestedBy(authentication.getName())
                    : r.findByRequestedByAndVehicleId(authentication.getName(), vehicleId);
        }
        return vehicleId == null ? r.findAll() : r.findByVehicleId(vehicleId);
    }

    @GetMapping("/{id}")
    public Trip one(@PathVariable("id") Long id, Authentication authentication) {
        Trip trip = findOne(id);
        if (hasUserAccess(authentication)
                && !authentication.getName().equals(trip.requestedBy)) {
            throw new AccessDeniedException("Customers can only view their own trip requests");
        }
        return trip;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public ResponseEntity<?> assign(@RequestBody Trip t) {
        if (t.vehicleId == null || t.driverId == null) {
            return ResponseEntity.badRequest().body("vehicleId and driverId are required");
        }

        Map<String, Object> vehicle = vehicles.get(t.vehicleId);
        if (!"AVAILABLE".equalsIgnoreCase(String.valueOf(vehicle.get("status")))) {
            return ResponseEntity.status(409).body("Vehicle is not available");
        }

        if (!Boolean.TRUE.equals(maintenance.clear(t.vehicleId).get("clear"))) {
            return ResponseEntity.status(409).body("Vehicle has open maintenance work orders");
        }

        t.id = null;
        t.requestedBy = null;
        t.tripStatus = "ASSIGNED";
        t.assignedAt = LocalDateTime.now();

        Trip saved = r.save(t);
        vehicles.status(t.vehicleId, "ON_TRIP");

        return ResponseEntity.status(201).body(saved);
    }

    @PostMapping("/request")
    @PreAuthorize("hasAnyRole('USER', 'CUSTOMER')")
    public ResponseEntity<?> request(
            @RequestBody TripDtos.CreateRequest request,
            Authentication authentication
    ) {
        if (request.vehicleId() == null
                || request.origin() == null || request.origin().isBlank()
                || request.destination() == null || request.destination().isBlank()) {
            return ResponseEntity.badRequest().body("vehicleId, origin and destination are required");
        }

        Map<String, Object> vehicle = vehicles.get(request.vehicleId());
        if (!"AVAILABLE".equalsIgnoreCase(String.valueOf(vehicle.get("status")))) {
            return ResponseEntity.status(409).body("Vehicle is not available");
        }
        if (!Boolean.TRUE.equals(maintenance.clear(request.vehicleId()).get("clear"))) {
            return ResponseEntity.status(409).body("Vehicle has open maintenance work orders");
        }

        Trip trip = new Trip();
        trip.vehicleId = request.vehicleId();
        trip.origin = request.origin().trim();
        trip.destination = request.destination().trim();
        trip.tripStatus = "REQUESTED";
        trip.requestedBy = authentication.getName();

        return ResponseEntity.status(201).body(r.save(trip));
    }

    @PatchMapping("/{id}/accept")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public ResponseEntity<?> accept(
            @PathVariable("id") Long id,
            @RequestBody TripDtos.AcceptRequest request
    ) {
        if (request.driverId() == null || request.driverId().isBlank()) {
            return ResponseEntity.badRequest().body("driverId is required");
        }

        Trip trip = findOne(id);
        if (!"REQUESTED".equals(trip.tripStatus)) {
            return ResponseEntity.status(409).body("Only requested trips can be accepted");
        }

        Map<String, Object> vehicle = vehicles.get(trip.vehicleId);
        if (!"AVAILABLE".equalsIgnoreCase(String.valueOf(vehicle.get("status")))) {
            return ResponseEntity.status(409).body("Vehicle is no longer available");
        }
        if (!Boolean.TRUE.equals(maintenance.clear(trip.vehicleId).get("clear"))) {
            return ResponseEntity.status(409).body("Vehicle has open maintenance work orders");
        }

        trip.driverId = request.driverId().trim();
        trip.tripStatus = "ASSIGNED";
        trip.assignedAt = LocalDateTime.now();

        Trip accepted = r.save(trip);
        vehicles.status(trip.vehicleId, "ON_TRIP");
        return ResponseEntity.ok(accepted);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'DISPATCHER')")
    public Trip status(@PathVariable("id") Long id, @RequestParam("status") String status) {
        Trip t = findOne(id);
        String current = t.tripStatus;
        String next = status.toUpperCase();

        if (!Set.of("IN_PROGRESS", "COMPLETED", "CANCELLED").contains(next)) {
            throw new IllegalArgumentException("status must be IN_PROGRESS, COMPLETED or CANCELLED");
        }

        if ("IN_PROGRESS".equals(next) && !"ASSIGNED".equals(t.tripStatus)) {
            throw new IllegalStateException("Only assigned trips can start");
        }

        if ("COMPLETED".equals(next) && !"IN_PROGRESS".equals(t.tripStatus)) {
            throw new IllegalStateException("Only in-progress trips can complete");
        }

        t.tripStatus = next;

        if ("IN_PROGRESS".equals(next)) {
            t.startedAt = LocalDateTime.now();
        }

        if (("COMPLETED".equals(next) || "CANCELLED".equals(next))
                && !"REQUESTED".equals(current)) {
            t.completedAt = LocalDateTime.now();
            vehicles.status(t.vehicleId, "AVAILABLE");
        }

        return r.save(t);
    }

    private Trip findOne(Long id) {
        return r.findById(id).orElseThrow(() -> new NoSuchElementException("Trip not found"));
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }

    private boolean hasUserAccess(Authentication authentication) {
        return hasRole(authentication, "USER") || hasRole(authentication, "CUSTOMER");
    }
}
