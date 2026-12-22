package com.annadhara.service;

import com.annadhara.dto.CreateDonationRequest;
import com.annadhara.model.Donation;
import com.annadhara.model.DonationStatus;
import com.annadhara.model.FoodCategory;
import com.annadhara.model.Organization;
import com.annadhara.model.OrganizationRole;
import com.annadhara.model.StorageCondition;
import com.annadhara.model.UserAccount;
import com.annadhara.model.UserRole;
import com.annadhara.repository.DonationRepository;
import com.annadhara.repository.OrganizationRepository;
import com.annadhara.repository.UserAccountRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final OrganizationRepository organizationRepository;
    private final DonationRepository donationRepository;
    private final UserAccountRepository userAccountRepository;
    private final DonationService donationService;
    private final AuthService authService;

    public DataSeeder(
            OrganizationRepository organizationRepository,
            DonationRepository donationRepository,
            UserAccountRepository userAccountRepository,
            DonationService donationService,
            AuthService authService) {
        this.organizationRepository = organizationRepository;
        this.donationRepository = donationRepository;
        this.userAccountRepository = userAccountRepository;
        this.donationService = donationService;
        this.authService = authService;
    }

    @Override
    public void run(String... args) {
        seedOrganizations();
        seedUserAccounts();
        seedDonations();
    }

    private void seedOrganizations() {
        if (organizationRepository.count() > 0) {
            return;
        }

        List<Organization> seedOrgs = List.of(
                // Verified Recipient Ashramas / NGOs in Bengaluru
                new Organization(
                        "Karnataka Mahila & Children Welfare Trust",
                        OrganizationRole.NGO,
                        "2nd Stage, Nagarbhavi, Bengaluru 560072",
                        12.9592,
                        77.5110,
                        250,
                        "NGO-KA-BLR-2018-0412",
                        true,
                        "Lakshmi Devi R",
                        "+91 98450 21401",
                        "care@karnatakamahila.org"),
                new Organization(
                        "Ramakrishna Sharadha Shakthi Kendra",
                        OrganizationRole.NGO,
                        "Annapurneshwari Nagar, Bengaluru 560091",
                        12.9765,
                        77.5038,
                        180,
                        "NGO-KA-BLR-2016-0198",
                        true,
                        "Swami Vivekananda Seva Team",
                        "+91 98452 33018",
                        "seva@sharadhakendra.org"),
                new Organization(
                        "Punarjanma Ashraya Dhama",
                        OrganizationRole.NGO,
                        "Anjana Nagar, Magadi Main Rd, Bengaluru 560091",
                        12.9818,
                        77.4865,
                        140,
                        "NGO-KA-BLR-2020-0731",
                        true,
                        "Manjunath Gowda",
                        "+91 99001 44512",
                        "ashraya@punarjanma.org"),
                new Organization(
                        "Vijayanagar Annapoorna Community Kitchen",
                        OrganizationRole.NGO,
                        "4th Main, Vijayanagar, Bengaluru 560040",
                        12.9708,
                        77.5332,
                        320,
                        "NGO-KA-BLR-2019-0554",
                        true,
                        "Suma Kulkarni",
                        "+91 97411 68290",
                        "kitchen@annapoornavijayanagar.org"),

                // Verified Food Donors in Bengaluru
                new Organization(
                        "EWIT Campus Central Mess",
                        OrganizationRole.DONOR,
                        "BEL Layout, Anjana Nagar / Vishwaneedam, Bengaluru 560091",
                        12.9845,
                        77.4838,
                        0,
                        "FSSAI-1122334400101",
                        true,
                        "Ramesh Shetty",
                        "+91 98801 51002",
                        "ewit@annadhara.org"),
                new Organization(
                        "Kalyana Mantapa Banquet Hall",
                        OrganizationRole.DONOR,
                        "Nagarbhavi 2nd Stage, Outer Ring Rd, Bengaluru 560072",
                        12.9614,
                        77.5142,
                        0,
                        "FSSAI-1122334400208",
                        true,
                        "Prakash Rao",
                        "+91 98455 77109",
                        "kalyana@annadhara.org"),
                new Organization(
                        "Crust & Crumb Artisan Bakery",
                        OrganizationRole.DONOR,
                        "Chord Rd, Vijayanagar, Bengaluru 560040",
                        12.9695,
                        77.5356,
                        0,
                        "FSSAI-1122334400315",
                        true,
                        "Ananya Nair",
                        "+91 96112 88420",
                        "bakery@annadhara.org"),
                new Organization(
                        "Nagarbhavi Darshini Tiffins",
                        OrganizationRole.DONOR,
                        "Nagarbhavi Circle, Bengaluru 560072",
                        12.9568,
                        77.5094,
                        0,
                        "FSSAI-1122334400422",
                        true,
                        "Venkatesh Murthy",
                        "+91 99804 12934",
                        "darshini@annadhara.org"),
                new Organization(
                        "Annapurneshwari Spice Kitchen",
                        OrganizationRole.DONOR,
                        "Annapurneshwari Nagar Main Rd, Bengaluru 560091",
                        12.9742,
                        77.5061,
                        0,
                        "FSSAI-1122334400539",
                        true,
                        "Kavitha Hegde",
                        "+91 97390 45123",
                        "spice@annadhara.org")
        );

        organizationRepository.saveAll(seedOrgs);
        log.info("Seeded {} organizations & Ashramas into annadhara_db.", seedOrgs.size());
    }

    private void seedUserAccounts() {
        if (userAccountRepository.count() > 0) {
            return;
        }

        userAccountRepository.save(new UserAccount(
                "dispatch@annadhara.org",
                authService.hashPassword("dispatch123"),
                "Dispatch Control Coordinator",
                UserRole.DISPATCH_MANAGER,
                null,
                "AnnaDhara Dispatch Control"));

        organizationRepository.findByRoleOrderByNameAsc(OrganizationRole.DONOR).forEach(donor -> {
            String loginEmail = (donor.getEmail() != null && !donor.getEmail().isBlank())
                    ? donor.getEmail()
                    : donor.getName().toLowerCase().replaceAll("[^a-z0-9]", "") + "@annadhara.org";
            userAccountRepository.save(new UserAccount(
                    loginEmail,
                    authService.hashPassword("donor123"),
                    donor.getContactPerson() != null && !donor.getContactPerson().isBlank()
                            ? donor.getContactPerson()
                            : donor.getName(),
                    UserRole.DONOR,
                    donor.getId(),
                    donor.getName()));
        });

        log.info("Seeded Dispatch Manager and Donor user accounts.");
    }

    private void seedDonations() {
        if (donationRepository.count() > 0) {
            return;
        }

        // 1. CRITICAL available batch
        createSeedBatch(
                "Kalyana Mantapa Banquet Hall",
                "Bisi Bele Bath, Curd Rice & Kosambari",
                FoodCategory.COOKED_MEAL,
                StorageCondition.ROOM_TEMP,
                140,
                185,
                12.9614,
                77.5142,
                "Nagarbhavi 2nd Stage, Outer Ring Rd, Bengaluru");

        // 2. HIGH urgency hot-held campus mess batch
        createSeedBatch(
                "EWIT Campus Central Mess",
                "Steamed Rice, Dal Tadka & Cabbage Palya",
                FoodCategory.COOKED_MEAL,
                StorageCondition.HOT_HELD,
                110,
                210,
                12.9845,
                77.4838,
                "Anjana Nagar / Vishwaneedam, Bengaluru");

        // 3. CLAIMED batch awaiting 4-digit PIN handover
        Donation claimedBatch = createSeedBatch(
                "Nagarbhavi Darshini Tiffins",
                "Idli, Medu Vada & Sambar Trays",
                FoodCategory.COOKED_MEAL,
                StorageCondition.ROOM_TEMP,
                65,
                160,
                12.9568,
                77.5094,
                "Nagarbhavi Circle, Bengaluru");
        claimedBatch.setStatus(DonationStatus.CLAIMED);
        claimedBatch.setClaimedByNgo("Karnataka Mahila & Children Welfare Trust");
        claimedBatch.setPickupOtp("4829");
        claimedBatch.setClaimedAt(Instant.now().minusSeconds(420));
        donationRepository.save(claimedBatch);

        // 4. STANDARD/HIGH bakery batch
        createSeedBatch(
                "Crust & Crumb Artisan Bakery",
                "Multigrain Loaves, Vegetable Puffs & Buns",
                FoodCategory.BAKERY,
                StorageCondition.ROOM_TEMP,
                85,
                120,
                12.9695,
                77.5356,
                "Chord Rd, Vijayanagar, Bengaluru");

        // 5. STANDARD refrigerated produce batch
        createSeedBatch(
                "Annapurneshwari Spice Kitchen",
                "Pre-cut Seasonal Fruit & Sprout Bowls",
                FoodCategory.PRODUCE,
                StorageCondition.REFRIGERATED,
                50,
                90,
                12.9742,
                77.5061,
                "Annapurneshwari Nagar Main Rd, Bengaluru");

        // 6. Additional AVAILABLE batch (no fake pre-collected rescue totals on startup)
        createSeedBatch(
                "EWIT Campus Central Mess",
                "Chapati, Paneer Masala & Jeera Rice",
                FoodCategory.COOKED_MEAL,
                StorageCondition.HOT_HELD,
                160,
                60,
                12.9845,
                77.4838,
                "Anjana Nagar / Vishwaneedam, Bengaluru");

        log.info("Seeded sample West Bengaluru surplus food rescue batches.");
    }

    private Donation createSeedBatch(
            String donorName,
            String description,
            FoodCategory category,
            StorageCondition storage,
            int servings,
            int preparedMinutesAgo,
            double lat,
            double lon,
            String address) {
        CreateDonationRequest req = new CreateDonationRequest();
        req.setDonorName(donorName);
        req.setFoodDescription(description);
        req.setFoodCategory(category);
        req.setStorageCondition(storage);
        req.setQuantityServings(servings);
        req.setPreparedMinutesAgo(preparedMinutesAgo);
        req.setDonorLatitude(lat);
        req.setDonorLongitude(lon);
        req.setDonorAddress(address);
        return donationService.createDonation(req);
    }
}
