package com.logifleet.trip;

import java.util.*;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TripRepository extends JpaRepository<Trip, Long> {

    List<Trip> findByVehicleId(Long vehicleId);

    List<Trip> findByRequestedBy(String requestedBy);

    List<Trip> findByRequestedByAndVehicleId(String requestedBy, Long vehicleId);
}