package com.annadhara.service;

import com.annadhara.dto.AiAnalyzeRequest;
import com.annadhara.dto.AiAnalyzeResponse;
import com.annadhara.dto.RecommendedNgoDto;
import com.annadhara.model.FoodCategory;
import com.annadhara.model.Organization;
import com.annadhara.model.StorageCondition;
import com.annadhara.model.UrgencyLevel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class TriageClientService {

    private static final Logger log = LoggerFactory.getLogger(TriageClientService.class);
    private static final double KG_FOOD_PER_SERVING = 0.45;
    private static final double KG_CO2E_PER_KG_FOOD = 2.5;
    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final long OFFLINE_COOLDOWN_MS = 10_000L;

    private final RestClient restClient;
    private final RestClient healthClient;
    private final AtomicLong lastOfflineAtMs = new AtomicLong(0L);

    public TriageClientService(
            @Value("${annadhara.ai.base-url:http://localhost:8000}") String aiBaseUrl,
            @Value("${annadhara.ai.timeout-ms:2500}") int timeoutMs) {

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);

        this.restClient = RestClient.builder()
                .baseUrl(aiBaseUrl)
                .requestFactory(factory)
                .build();

        SimpleClientHttpRequestFactory healthFactory = new SimpleClientHttpRequestFactory();
        healthFactory.setConnectTimeout(800);
        healthFactory.setReadTimeout(800);

        this.healthClient = RestClient.builder()
                .baseUrl(aiBaseUrl)
                .requestFactory(healthFactory)
                .build();
    }

    public boolean isAiServiceOnline() {
        try {
            String body = healthClient.get()
                    .uri("/health")
                    .retrieve()
                    .body(String.class);
            boolean up = body != null && body.contains("UP");
            if (up) {
                lastOfflineAtMs.set(0L);
            }
            return up;
        } catch (Exception ex) {
            lastOfflineAtMs.set(System.currentTimeMillis());
            return false;
        }
    }

    public AiAnalyzeResponse analyzeDonation(
            FoodCategory foodCategory,
            StorageCondition storageCondition,
            int quantityServings,
            double donorLat,
            double donorLon,
            int preparedMinutesAgo,
            List<Organization> verifiedNgos) {

        long offlineSince = lastOfflineAtMs.get();
        if (offlineSince > 0L && (System.currentTimeMillis() - offlineSince) < OFFLINE_COOLDOWN_MS) {
            return analyzeFallback(
                    foodCategory,
                    storageCondition,
                    quantityServings,
                    donorLat,
                    donorLon,
                    preparedMinutesAgo,
                    verifiedNgos);
        }

        AiAnalyzeRequest request = new AiAnalyzeRequest();
        request.setFoodCategory(foodCategory.name());
        request.setStorageCondition(storageCondition.name());
        request.setQuantityServings(quantityServings);
        request.setDonorLat(donorLat);
        request.setDonorLon(donorLon);
        request.setPreparedMinutesAgo(preparedMinutesAgo);
        request.setVerifiedNgos(verifiedNgos.stream()
                .map(ngo -> new AiAnalyzeRequest.VerifiedNgoItem(
                        ngo.getId(),
                        ngo.getName(),
                        ngo.getLatitude(),
                        ngo.getLongitude(),
                        ngo.getMaxCapacity()))
                .toList());

        try {
            AiAnalyzeResponse response = restClient.post()
                    .uri("/api/v1/analyze-donation")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(AiAnalyzeResponse.class);

            if (response != null && response.getUrgencyScore() != null) {
                lastOfflineAtMs.set(0L);
                response.setSource("PYTHON_AI");
                return response;
            }
        } catch (Exception ex) {
            lastOfflineAtMs.set(System.currentTimeMillis());
            log.warn("Python AI triage microservice unavailable ({}). Using deterministic Java fallback.", ex.getMessage());
        }

        return analyzeFallback(
                foodCategory,
                storageCondition,
                quantityServings,
                donorLat,
                donorLon,
                preparedMinutesAgo,
                verifiedNgos);
    }

    public AiAnalyzeResponse analyzeFallback(
            FoodCategory foodCategory,
            StorageCondition storageCondition,
            int quantityServings,
            double donorLat,
            double donorLon,
            int preparedMinutesAgo,
            List<Organization> verifiedNgos) {

        int baseShelfLifeMinutes = getBaseShelfLifeMinutes(foodCategory, storageCondition);
        int remainingSafeMinutes = Math.max(0, baseShelfLifeMinutes - preparedMinutesAgo);

        double baseScore;
        if (remainingSafeMinutes <= 0) {
            baseScore = 100.0;
        } else if (remainingSafeMinutes <= 60) {
            baseScore = 88.0 + ((60.0 - remainingSafeMinutes) / 60.0) * 12.0;
        } else if (remainingSafeMinutes <= 180) {
            baseScore = 65.0 + ((180.0 - remainingSafeMinutes) / 120.0) * 23.0;
        } else if (remainingSafeMinutes <= 480) {
            baseScore = 40.0 + ((480.0 - remainingSafeMinutes) / 300.0) * 25.0;
        } else {
            double decay = Math.min(25.0, (remainingSafeMinutes - 480.0) / 120.0);
            baseScore = Math.max(15.0, 40.0 - decay);
        }

        double perishabilityBonus = 0.0;
        if (foodCategory == FoodCategory.COOKED_MEAL && storageCondition == StorageCondition.ROOM_TEMP) {
            perishabilityBonus = 5.0;
        } else if (foodCategory == FoodCategory.COOKED_MEAL) {
            perishabilityBonus = 3.0;
        }

        double volumeBonus = Math.min(5.0, quantityServings / 40.0);
        int urgencyScore = (int) Math.round(Math.min(100.0, Math.max(0.0, baseScore + perishabilityBonus + volumeBonus)));

        UrgencyLevel urgencyLevel;
        if (urgencyScore >= 75) {
            urgencyLevel = UrgencyLevel.CRITICAL;
        } else if (urgencyScore >= 45) {
            urgencyLevel = UrgencyLevel.HIGH;
        } else {
            urgencyLevel = UrgencyLevel.STANDARD;
        }

        double co2SavedKg = Math.round(quantityServings * KG_FOOD_PER_SERVING * KG_CO2E_PER_KG_FOOD * 100.0) / 100.0;
        Instant expiresAt = Instant.now().plusSeconds(remainingSafeMinutes * 60L);

        List<RecommendedNgoDto> ranked = new ArrayList<>();
        for (Organization ngo : verifiedNgos) {
            double distanceKm = haversineKm(donorLat, donorLon, ngo.getLatitude(), ngo.getLongitude());
            double fitRatio = ngo.getMaxCapacity() >= quantityServings
                    ? 1.0
                    : ((double) ngo.getMaxCapacity() / quantityServings);
            double proximityComponent = Math.exp(-distanceKm / 5.0);
            double matchScore = Math.round(((60.0 * fitRatio) + (40.0 * proximityComponent)) * 10.0) / 10.0;

            RecommendedNgoDto dto = new RecommendedNgoDto();
            dto.setId(ngo.getId());
            dto.setName(ngo.getName());
            dto.setLatitude(ngo.getLatitude());
            dto.setLongitude(ngo.getLongitude());
            dto.setMaxCapacity(ngo.getMaxCapacity());
            dto.setDistanceKm(Math.round(distanceKm * 100.0) / 100.0);
            dto.setCapacityFitRatio(Math.round(fitRatio * 100.0) / 100.0);
            dto.setMatchScore(matchScore);
            dto.setFitLabel(ngo.getMaxCapacity() >= quantityServings
                    ? "Full Capacity Fit (" + ngo.getMaxCapacity() + " max)"
                    : "Partial Fit (" + ngo.getMaxCapacity() + "/" + quantityServings + " servings)");
            ranked.add(dto);
        }

        ranked.sort(Comparator
                .comparing((RecommendedNgoDto dto) -> dto.getCapacityFitRatio() >= 1.0 ? 0 : 1)
                .thenComparing(RecommendedNgoDto::getDistanceKm));
        List<RecommendedNgoDto> topThree = ranked.size() > 3 ? ranked.subList(0, 3) : ranked;

        AiAnalyzeResponse response = new AiAnalyzeResponse();
        response.setRemainingSafeMinutes(remainingSafeMinutes);
        response.setUrgencyScore(urgencyScore);
        response.setUrgencyLevel(urgencyLevel.name());
        response.setExpiresAtIso(expiresAt.toString());
        response.setCo2SavedKg(co2SavedKg);
        response.setRecommendedNgos(topThree);
        response.setSource("JAVA_FALLBACK");
        response.setTriageSummary(urgencyLevel.name() + " (" + urgencyScore + "/100) · "
                + remainingSafeMinutes + " min safe window · " + co2SavedKg + " kg CO2e prevented");
        return response;
    }

    private int getBaseShelfLifeMinutes(FoodCategory category, StorageCondition storage) {
        return switch (category) {
            case COOKED_MEAL -> switch (storage) {
                case ROOM_TEMP -> 240;
                case HOT_HELD -> 360;
                case REFRIGERATED -> 1440;
            };
            case BAKERY -> switch (storage) {
                case ROOM_TEMP -> 720;
                case HOT_HELD -> 360;
                case REFRIGERATED -> 2160;
            };
            case PRODUCE -> switch (storage) {
                case ROOM_TEMP -> 960;
                case HOT_HELD -> 240;
                case REFRIGERATED -> 2880;
            };
            case PACKAGED -> switch (storage) {
                case ROOM_TEMP -> 2880;
                case HOT_HELD -> 480;
                case REFRIGERATED -> 4320;
            };
        };
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dPhi = Math.toRadians(lat2 - lat1);
        double dLambda = Math.toRadians(lon2 - lon1);

        double a = Math.pow(Math.sin(dPhi / 2.0), 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.pow(Math.sin(dLambda / 2.0), 2);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_KM * c;
    }
}
