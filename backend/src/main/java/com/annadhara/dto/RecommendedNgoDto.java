package com.annadhara.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public class RecommendedNgoDto {

    private Long id;
    private String name;
    private Double latitude;
    private Double longitude;

    @JsonProperty("max_capacity")
    private Integer maxCapacity;

    @JsonProperty("distance_km")
    private Double distanceKm;

    @JsonProperty("capacity_fit_ratio")
    private Double capacityFitRatio;

    @JsonProperty("match_score")
    private Double matchScore;

    @JsonProperty("fit_label")
    private String fitLabel;

    public RecommendedNgoDto() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public Integer getMaxCapacity() {
        return maxCapacity;
    }

    public void setMaxCapacity(Integer maxCapacity) {
        this.maxCapacity = maxCapacity;
    }

    public Double getDistanceKm() {
        return distanceKm;
    }

    public void setDistanceKm(Double distanceKm) {
        this.distanceKm = distanceKm;
    }

    public Double getCapacityFitRatio() {
        return capacityFitRatio;
    }

    public void setCapacityFitRatio(Double capacityFitRatio) {
        this.capacityFitRatio = capacityFitRatio;
    }

    public Double getMatchScore() {
        return matchScore;
    }

    public void setMatchScore(Double matchScore) {
        this.matchScore = matchScore;
    }

    public String getFitLabel() {
        return fitLabel;
    }

    public void setFitLabel(String fitLabel) {
        this.fitLabel = fitLabel;
    }
}
