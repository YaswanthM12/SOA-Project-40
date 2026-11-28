package com.logifleet.trip;

public final class TripDtos {
    private TripDtos() {
    }

    public record CreateRequest(Long vehicleId, String origin, String destination) {
    }

    public record AcceptRequest(String driverId) {
    }
}
