package com.annadhara.dto;

public record DashboardStatsDto(
        long totalMealsRescued,
        double totalCo2PreventedKg,
        long availableBatches,
        long claimedBatches,
        long collectedBatches,
        boolean aiServiceOnline) {
}
