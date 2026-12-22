package com.annadhara;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class DonationWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void seededOrganizationsAndDonationsAreAvailableSortedByUrgency() throws Exception {
        mockMvc.perform(get("/api/v1/organizations").param("role", "NGO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(4))));

        mockMvc.perform(get("/api/v1/organizations").param("role", "DONOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(5))));

        mockMvc.perform(get("/api/v1/donations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(6))))
                .andExpect(jsonPath("$[0].urgencyLevel", is("CRITICAL")));
    }

    @Test
    void createClaimAndCollectDonationLifecycleWithFallback() throws Exception {
        String createPayload = """
                {
                  "donorName": "Kalyana Mantapa Banquet Hall",
                  "foodDescription": "Puliyogare & Curd Rice Trays",
                  "foodCategory": "COOKED_MEAL",
                  "storageCondition": "ROOM_TEMP",
                  "quantityServings": 90,
                  "preparedMinutesAgo": 190,
                  "donorLatitude": 12.9614,
                  "donorLongitude": 77.5142
                }
                """;

        MvcResult createResult = mockMvc.perform(post("/api/v1/donations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("AVAILABLE")))
                .andExpect(jsonPath("$.urgencyLevel", is("CRITICAL")))
                .andExpect(jsonPath("$.analysisSource", is("JAVA_FALLBACK")))
                .andExpect(jsonPath("$.co2SavedKg", is(101.25)))
                .andExpect(jsonPath("$.recommendedNgoName", is("Karnataka Mahila & Children Welfare Trust")))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long donationId = created.get("id").asLong();

        // Unverified / unregistered donor must be rejected with 403 Forbidden
        String unverifiedDonorPayload = """
                {
                  "donorName": "Unregistered Kitchen",
                  "foodDescription": "Rice & Dal",
                  "foodCategory": "COOKED_MEAL",
                  "storageCondition": "ROOM_TEMP",
                  "quantityServings": 40,
                  "preparedMinutesAgo": 30,
                  "donorLatitude": 12.9614,
                  "donorLongitude": 77.5142
                }
                """;
        mockMvc.perform(post("/api/v1/donations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unverifiedDonorPayload))
                .andExpect(status().isForbidden());

        // Unverified NGO must be rejected on claim with 403 Forbidden
        mockMvc.perform(post("/api/v1/donations/" + donationId + "/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ngoName\":\"Unverified NGO\"}"))
                .andExpect(status().isForbidden());

        // Claim the donation with verified NGO
        String claimPayload = """
                {
                  "ngoName": "Karnataka Mahila & Children Welfare Trust"
                }
                """;
        MvcResult claimResult = mockMvc.perform(post("/api/v1/donations/" + donationId + "/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(claimPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CLAIMED")))
                .andExpect(jsonPath("$.pickupOtp", matchesPattern("\\d{4}")))
                .andReturn();

        String otp = objectMapper.readTree(claimResult.getResponse().getContentAsString())
                .get("pickupOtp").asText();

        // Duplicate claim must return 409 Conflict
        mockMvc.perform(post("/api/v1/donations/" + donationId + "/claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(claimPayload))
                .andExpect(status().isConflict());

        // Wrong OTP must return 400 Bad Request
        mockMvc.perform(post("/api/v1/donations/" + donationId + "/collect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"0000\"}"))
                .andExpect(status().isBadRequest());

        // Correct OTP transitions CLAIMED -> COLLECTED
        mockMvc.perform(post("/api/v1/donations/" + donationId + "/collect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("COLLECTED")));
    }

    @Test
    void dispatchManagerAndDonorRolePermissionsAreEnforced() throws Exception {
        // Dispatch manager login
        MvcResult dispatchLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dispatch@annadhara.org\",\"password\":\"dispatch123\",\"expectedRole\":\"DISPATCH_MANAGER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("DISPATCH_MANAGER")))
                .andReturn();
        String dispatchToken = objectMapper.readTree(dispatchLogin.getResponse().getContentAsString())
                .get("token").asText();

        // Donor login
        MvcResult donorLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"kalyana@annadhara.org\",\"password\":\"donor123\",\"expectedRole\":\"DONOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("DONOR")))
                .andReturn();
        String donorToken = objectMapper.readTree(donorLogin.getResponse().getContentAsString())
                .get("token").asText();

        // Donor cannot add/manage Ashrama contacts
        mockMvc.perform(post("/api/v1/organizations")
                        .header("X-Auth-Token", donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Test Ashrama",
                                  "role": "NGO",
                                  "address": "Nagarbhavi, Bengaluru",
                                  "latitude": 12.96,
                                  "longitude": 77.51,
                                  "maxCapacity": 100,
                                  "licenseNumber": "NGO-TEST-01",
                                  "contactPerson": "Sita",
                                  "contactPhone": "+91 90000 00001"
                                }
                                """))
                .andExpect(status().isForbidden());

        // Dispatch Manager CAN add an Ashrama contact
        mockMvc.perform(post("/api/v1/organizations")
                        .header("X-Auth-Token", dispatchToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Sri Sharadha Ashrama",
                                  "role": "NGO",
                                  "address": "Nagarbhavi, Bengaluru",
                                  "latitude": 12.96,
                                  "longitude": 77.51,
                                  "maxCapacity": 120,
                                  "licenseNumber": "NGO-TEST-02",
                                  "contactPerson": "Anand",
                                  "contactPhone": "+91 90000 00002",
                                  "verified": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contactPerson", is("Anand")))
                .andExpect(jsonPath("$.verified", is(true)));
    }

    @Test
    void donorRegistrationApprovalProfileUpdateAndFoodSyncWorkflow() throws Exception {
        // 1. Register new donor account -> starts PENDING
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register-donor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "newkitchen@annadhara.org",
                                  "password": "pass123",
                                  "fullName": "Suresh Kumar",
                                  "organizationName": "Annapoorna Hostel Mess",
                                  "address": "Nagarbhavi, Bengaluru",
                                  "licenseNumber": "FSSAI-998877",
                                  "contactPhone": "+91 98450 99887",
                                  "latitude": 12.9592,
                                  "longitude": 77.5110
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.organizationVerified", is(false)))
                .andExpect(jsonPath("$.verificationStatus", is("PENDING")))
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String donorToken = regJson.get("token").asText();
        long orgId = regJson.get("organizationId").asLong();

        // 2. Unapproved donor cannot upload food yet
        mockMvc.perform(post("/api/v1/donations")
                        .header("X-Auth-Token", donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "donorName": "Annapoorna Hostel Mess",
                                  "foodDescription": "Rice & Sambar",
                                  "foodCategory": "COOKED_MEAL",
                                  "storageCondition": "HOT_HELD",
                                  "quantityServings": 50,
                                  "preparedMinutesAgo": 20,
                                  "donorLatitude": 12.9592,
                                  "donorLongitude": 77.5110
                                }
                                """))
                .andExpect(status().isForbidden());

        // 3. Dispatch Manager signs in and declines with a reason
        MvcResult dispatchLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dispatch@annadhara.org\",\"password\":\"dispatch123\",\"expectedRole\":\"DISPATCH_MANAGER\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String dispatchToken = objectMapper.readTree(dispatchLogin.getResponse().getContentAsString())
                .get("token").asText();

        mockMvc.perform(post("/api/v1/organizations/" + orgId + "/reject")
                        .header("X-Auth-Token", dispatchToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Upload full 14-digit FSSAI ID\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified", is(false)))
                .andExpect(jsonPath("$.verificationStatus", is("REJECTED")))
                .andExpect(jsonPath("$.rejectionReason", is("Upload full 14-digit FSSAI ID")));

        // 4. Donor updates profile & resubmits -> back to PENDING and synced to Manager
        mockMvc.perform(put("/api/v1/auth/donor-profile")
                        .header("X-Auth-Token", donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Suresh Kumar B",
                                  "organizationName": "Sri Annapoorna Hostel Mess",
                                  "address": "2nd Stage, Nagarbhavi, Bengaluru",
                                  "licenseNumber": "FSSAI-11223344556677",
                                  "contactPhone": "+91 98450 11223",
                                  "latitude": 12.9592,
                                  "longitude": 77.5110,
                                  "resubmitForApproval": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus", is("PENDING")))
                .andExpect(jsonPath("$.organizationName", is("Sri Annapoorna Hostel Mess")));

        // 5. Manager approves donor
        mockMvc.perform(post("/api/v1/organizations/" + orgId + "/verify")
                        .header("X-Auth-Token", dispatchToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified", is(true)))
                .andExpect(jsonPath("$.verificationStatus", is("VERIFIED")));

        // 6. Donor uploads food with phone & pickup notes -> visible in Manager donations feed
        mockMvc.perform(post("/api/v1/donations")
                        .header("X-Auth-Token", donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "donorName": "Sri Annapoorna Hostel Mess",
                                  "foodDescription": "Veg Pulao & Raita",
                                  "foodCategory": "COOKED_MEAL",
                                  "storageCondition": "HOT_HELD",
                                  "quantityServings": 75,
                                  "preparedMinutesAgo": 15,
                                  "donorLatitude": 12.9592,
                                  "donorLongitude": 77.5110,
                                  "donorAddress": "Gate 2, Nagarbhavi",
                                  "contactPhone": "+91 98450 11223",
                                  "pickupNotes": "Packed in 3 steel vessels"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.donorName", is("Sri Annapoorna Hostel Mess")))
                .andExpect(jsonPath("$.donorAddress", is("Gate 2, Nagarbhavi")))
                .andExpect(jsonPath("$.contactPhone", is("+91 98450 11223")))
                .andExpect(jsonPath("$.pickupNotes", is("Packed in 3 steel vessels")));
    }
}
