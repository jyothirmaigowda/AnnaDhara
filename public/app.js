const AUTH_STORAGE_KEY = "annadhara_auth_token";
const LIVE_SYNC_INTERVAL_MS = 4000;

const VIEW_LABELS = {
    overview: "Overview",
    approvals: "Approvals",
    donations: "Rescue Queue",
    network: "Partners",
    "donor-post": "Donate Food",
    "donor-batches": "My Donations",
    "donor-profile": "Kitchen Profile",
};

const state = {
    session: null,
    loginRole: "DISPATCH_MANAGER",
    donations: [],
    ngos: [],
    donors: [],
    allOrganizations: [],
    stats: null,
    activeView: "overview",
    filter: "ALL",
    orgFilter: "ALL",
    contactSearch: "",
    priorityMode: "FCFS",
    viewerNgoId: "",
    pinDonation: null,
    loadingDonation: false,
    loadingOrg: false,
    syncInFlight: false,
    syncTimerId: null,
    donorUploadDefaultsOrgKey: "",
};

document.addEventListener("DOMContentLoaded", async () => {
    bindLandingExperience();
    bindLoginEvents();
    bindNavigation();
    bindEvents();
    await restoreSessionIfPresent();
    await loadAllData({ initial: true });
    startLiveSync();
    window.setInterval(updateCountdowns, 30000);
});

function authHeaders(extra = {}) {
    const headers = { ...extra };
    const token = localStorage.getItem(AUTH_STORAGE_KEY);
    if (token) {
        headers["X-Auth-Token"] = token;
    }
    return headers;
}

async function restoreSessionIfPresent() {
    const token = localStorage.getItem(AUTH_STORAGE_KEY);
    if (!token) return;
    try {
        const res = await fetch("/api/v1/auth/me", { headers: { "X-Auth-Token": token } });
        if (!res.ok) {
            localStorage.removeItem(AUTH_STORAGE_KEY);
            return;
        }
        state.session = await res.json();
    } catch {
        localStorage.removeItem(AUTH_STORAGE_KEY);
    }
}

function startLiveSync() {
    if (state.syncTimerId) {
        window.clearInterval(state.syncTimerId);
    }
    state.syncTimerId = window.setInterval(() => {
        if (state.session && document.visibilityState === "visible") {
            loadAllData({ silent: true });
        }
    }, LIVE_SYNC_INTERVAL_MS);

    window.addEventListener("focus", () => {
        if (state.session) {
            loadAllData({ silent: true });
        }
    });

    document.addEventListener("visibilitychange", () => {
        if (state.session && document.visibilityState === "visible") {
            loadAllData({ silent: true });
        }
    });
}

function bindLandingExperience() {
    document.getElementById("enterWorkspaceBtn")?.addEventListener("click", () => {
        if (state.session?.role === "DISPATCH_MANAGER") {
            enterWorkspace();
        } else {
            openLoginPage("DISPATCH_MANAGER");
        }
    });

    document.getElementById("landingLogBtn")?.addEventListener("click", () => {
        if (state.session?.role === "DONOR") {
            enterWorkspace();
        } else {
            openLoginPage("DONOR");
        }
    });

    ["skipToDashboardBtn", "missionEnterBtn", "qrPortalCardBtn"].forEach((id) => {
        document.getElementById(id)?.addEventListener("click", () => {
            if (state.session) {
                enterWorkspace();
            } else {
                openLoginPage("DISPATCH_MANAGER");
            }
        });
    });

    document.getElementById("section5DispatchBtn")?.addEventListener("click", () => {
        if (state.session?.role === "DISPATCH_MANAGER") enterWorkspace();
        else openLoginPage("DISPATCH_MANAGER");
    });

    document.getElementById("section5DonorBtn")?.addEventListener("click", () => {
        if (state.session?.role === "DONOR") enterWorkspace();
        else openLoginPage("DONOR");
    });

    document.getElementById("scrollToMissionBtn")?.addEventListener("click", () => {
        document.getElementById("zMission")?.scrollIntoView({ behavior: "smooth" });
    });

    document.getElementById("backToLandingBtn")?.addEventListener("click", returnToLanding);
    document.getElementById("loginBackToIntroBtn")?.addEventListener("click", returnToLanding);
}

function openLoginPage(role = "DISPATCH_MANAGER") {
    document.getElementById("landingExperience")?.classList.add("is-hidden");
    document.getElementById("appShell")?.classList.add("is-hidden");
    document.getElementById("loginView")?.classList.remove("is-hidden");
    setLoginRole(role);
    window.scrollTo({ top: 0, behavior: "auto" });
}

function returnToLanding() {
    closeMobileNav();
    document.getElementById("appShell")?.classList.add("is-hidden");
    document.getElementById("loginView")?.classList.add("is-hidden");
    document.getElementById("landingExperience")?.classList.remove("is-hidden");
    window.scrollTo({ top: 0, behavior: "smooth" });
}

function setLoginRole(role) {
    state.loginRole = role;
    const isDispatch = role === "DISPATCH_MANAGER";

    document.getElementById("tabDispatchLogin")?.classList.toggle("active", isDispatch);
    document.getElementById("tabDonorLogin")?.classList.toggle("active", !isDispatch);

    document.getElementById("loginForm")?.classList.remove("hidden");
    document.getElementById("donorRegisterForm")?.classList.add("hidden");
    document.getElementById("loginError").hidden = true;
    document.getElementById("donorRegisterError").hidden = true;

    const userInput = document.getElementById("loginUsernameInput");
    const credsPreview = document.getElementById("demoCredsPreview");
    const submitBtn = document.getElementById("loginSubmitBtn");
    const regSwitch = document.getElementById("donorRegisterSwitch");

    if (isDispatch) {
        if (userInput) userInput.placeholder = "dispatch@annadhara.org";
        if (credsPreview) credsPreview.textContent = "dispatch@annadhara.org / dispatch123";
        if (submitBtn) submitBtn.textContent = "Sign In to Dispatch Portal →";
        if (regSwitch) regSwitch.hidden = true;
    } else {
        if (userInput) userInput.placeholder = "kalyana@annadhara.org";
        if (credsPreview) credsPreview.textContent = "kalyana@annadhara.org / donor123";
        if (submitBtn) submitBtn.textContent = "Sign In to Donor Portal →";
        if (regSwitch) regSwitch.hidden = false;
    }
}

function bindLoginEvents() {
    document.getElementById("tabDispatchLogin")?.addEventListener("click", () => setLoginRole("DISPATCH_MANAGER"));
    document.getElementById("tabDonorLogin")?.addEventListener("click", () => setLoginRole("DONOR"));

    document.getElementById("fillDemoCredsBtn")?.addEventListener("click", () => {
        if (state.loginRole === "DISPATCH_MANAGER") {
            document.getElementById("loginUsernameInput").value = "dispatch@annadhara.org";
            document.getElementById("loginPasswordInput").value = "dispatch123";
        } else {
            document.getElementById("loginUsernameInput").value = "kalyana@annadhara.org";
            document.getElementById("loginPasswordInput").value = "donor123";
        }
        document.getElementById("loginError").hidden = true;
    });

    document.getElementById("toggleDonorRegisterBtn")?.addEventListener("click", () => {
        document.getElementById("loginForm").classList.add("hidden");
        document.getElementById("donorRegisterSwitch").hidden = true;
        document.getElementById("donorRegisterForm").classList.remove("hidden");
    });

    document.getElementById("cancelDonorRegisterBtn")?.addEventListener("click", () => {
        setLoginRole("DONOR");
    });

    document.getElementById("regDonorAreaSelect")?.addEventListener("change", (event) => {
        const val = event.target.value;
        const customRow = document.getElementById("regCustomCoordsRow");
        if (val === "custom") {
            customRow?.classList.remove("hidden");
        } else {
            customRow?.classList.add("hidden");
            const [lat, lon] = val.split(",").map(Number);
            if (Number.isFinite(lat) && Number.isFinite(lon)) {
                document.getElementById("regDonorLatInput").value = lat;
                document.getElementById("regDonorLonInput").value = lon;
            }
        }
    });

    document.getElementById("loginForm")?.addEventListener("submit", handleLoginSubmit);
    document.getElementById("donorRegisterForm")?.addEventListener("submit", handleDonorRegisterSubmit);
    document.getElementById("topbarLogoutBtn")?.addEventListener("click", handleLogout);
}

async function handleLoginSubmit(event) {
    event.preventDefault();
    const errEl = document.getElementById("loginError");
    errEl.hidden = true;
    const btn = document.getElementById("loginSubmitBtn");
    btn.disabled = true;

    try {
        const res = await fetch("/api/v1/auth/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                username: document.getElementById("loginUsernameInput").value.trim(),
                password: document.getElementById("loginPasswordInput").value,
                expectedRole: state.loginRole,
            }),
        });
        const session = await readJsonResponse(res);
        state.session = session;
        state.donorUploadDefaultsOrgKey = "";
        localStorage.setItem(AUTH_STORAGE_KEY, session.token);
        await loadAllData({ initial: true });
        enterWorkspace();
        showToast(`Signed in as ${session.fullName}`, "success");
    } catch (error) {
        errEl.textContent = error.message;
        errEl.hidden = false;
    } finally {
        btn.disabled = false;
    }
}

async function handleDonorRegisterSubmit(event) {
    event.preventDefault();
    const errEl = document.getElementById("donorRegisterError");
    errEl.hidden = true;
    const btn = document.getElementById("submitDonorRegisterBtn");
    btn.disabled = true;

    const areaVal = document.getElementById("regDonorAreaSelect")?.value || "12.9592,77.5110";
    let lat = Number(document.getElementById("regDonorLatInput")?.value || 12.9592);
    let lon = Number(document.getElementById("regDonorLonInput")?.value || 77.5110);
    if (areaVal !== "custom") {
        const parts = areaVal.split(",").map(Number);
        if (Number.isFinite(parts[0]) && Number.isFinite(parts[1])) {
            lat = parts[0];
            lon = parts[1];
        }
    }

    try {
        const res = await fetch("/api/v1/auth/register-donor", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                organizationName: document.getElementById("regDonorOrgInput").value.trim(),
                licenseNumber: document.getElementById("regDonorLicenseInput").value.trim(),
                fullName: document.getElementById("regDonorPersonInput").value.trim(),
                contactPhone: document.getElementById("regDonorPhoneInput").value.trim(),
                address: document.getElementById("regDonorAddressInput").value.trim(),
                username: document.getElementById("regDonorEmailInput").value.trim(),
                password: document.getElementById("regDonorPasswordInput").value,
                latitude: lat,
                longitude: lon,
            }),
        });
        const session = await readJsonResponse(res);
        state.session = session;
        state.donorUploadDefaultsOrgKey = "";
        localStorage.setItem(AUTH_STORAGE_KEY, session.token);
        document.getElementById("donorRegisterForm").reset();
        await loadAllData({ initial: true });
        enterWorkspace();
        showToast("Donor account created! Waiting for Dispatch Manager approval.", "info");
    } catch (error) {
        errEl.textContent = error.message;
        errEl.hidden = false;
    } finally {
        btn.disabled = false;
    }
}

async function handleLogout() {
    const token = localStorage.getItem(AUTH_STORAGE_KEY);
    if (token) {
        fetch("/api/v1/auth/logout", {
            method: "POST",
            headers: { "X-Auth-Token": token },
        }).catch(() => {});
    }
    localStorage.removeItem(AUTH_STORAGE_KEY);
    state.session = null;
    state.donorUploadDefaultsOrgKey = "";
    closeMobileNav();
    openLoginPage("DISPATCH_MANAGER");
    showToast("Signed out cleanly.", "info");
}

function enterWorkspace() {
    if (!state.session) {
        openLoginPage("DISPATCH_MANAGER");
        return;
    }

    document.getElementById("landingExperience")?.classList.add("is-hidden");
    document.getElementById("loginView")?.classList.add("is-hidden");
    document.getElementById("appShell")?.classList.remove("is-hidden");

    applyRoleShell();
    const defaultView = state.session.role === "DONOR" ? "donor-post" : "overview";
    switchView(defaultView);
    window.scrollTo({ top: 0, behavior: "auto" });
}

function applyRoleShell() {
    const isDonor = state.session?.role === "DONOR";

    document.querySelectorAll(".dispatch-only").forEach((el) => {
        el.classList.toggle("hidden", isDonor);
    });
    document.querySelectorAll(".donor-only").forEach((el) => {
        el.classList.toggle("hidden", !isDonor);
    });

    document.getElementById("sidebarUserName").textContent = state.session?.fullName || "AnnaDhara";
    document.getElementById("sidebarUserOrg").textContent = state.session?.organizationName || "Operations";
    document.getElementById("sidebarAvatar").textContent = isDonor ? "FD" : "DM";

    syncDonorUploadDefaults(true);
    populateDonorProfileForm();
    renderDonorPortalState();
}

function bindNavigation() {
    document.querySelectorAll(".z-nav-pill[data-view]").forEach((trigger) => {
        trigger.addEventListener("click", (event) => {
            event.preventDefault();
            switchView(trigger.dataset.view);
            closeMobileNav();
        });
    });

    document.getElementById("brandHomeBtn")?.addEventListener("click", () => {
        switchView(state.session?.role === "DONOR" ? "donor-post" : "overview");
    });
    document.getElementById("goToQueueBtn")?.addEventListener("click", () => switchView("donations"));
    document.getElementById("heroSeeApprovalsBtn")?.addEventListener("click", () => switchView("approvals"));
    document.getElementById("overviewSeeAllBtn")?.addEventListener("click", () => switchView("donations"));
    document.getElementById("overviewSeeApprovalsBtn")?.addEventListener("click", () => switchView("approvals"));
    document.getElementById("pendingApprovalsCardBtn")?.addEventListener("click", () => switchView("approvals"));
    document.getElementById("pendingApprovalsCardBtn")?.addEventListener("keydown", (event) => {
        if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            switchView("approvals");
        }
    });
    document.getElementById("donorGoToBatchesBtn")?.addEventListener("click", () => switchView("donor-batches"));
    document.getElementById("donorGoToUploadBtn")?.addEventListener("click", () => switchView("donor-post"));
}

function switchView(viewName) {
    if (!VIEW_LABELS[viewName]) return;
    state.activeView = viewName;

    document.querySelectorAll(".z-nav-pill[data-view]").forEach((item) => {
        item.classList.toggle("active", item.dataset.view === viewName);
    });

    document.querySelectorAll(".view-panel[data-view-panel]").forEach((panel) => {
        const active = panel.dataset.viewPanel === viewName;
        panel.hidden = !active;
        panel.classList.toggle("active", active);
    });

    if (viewName === "donor-profile") {
        populateDonorProfileForm();
    } else if (viewName === "donor-post") {
        syncDonorUploadDefaults(false);
    }

    window.scrollTo({ top: 0, behavior: "auto" });
}

function bindEvents() {
    document.getElementById("refreshBtn")?.addEventListener("click", () => loadAllData());
    document.getElementById("approvalsRefreshBtn")?.addEventListener("click", () => loadAllData());

    document.querySelectorAll(".filter-tab").forEach((tab) => {
        tab.addEventListener("click", () => setFilter(tab.dataset.filter));
    });

    document.querySelectorAll(".account-filter-tab").forEach((tab) => {
        tab.addEventListener("click", () => {
            state.orgFilter = tab.dataset.orgFilter;
            document.querySelectorAll(".account-filter-tab").forEach((btn) => {
                btn.classList.toggle("active", btn === tab);
            });
            renderAccounts();
        });
    });

    document.getElementById("contactSearchInput")?.addEventListener("input", (event) => {
        state.contactSearch = event.target.value.trim().toLowerCase();
        renderAccounts();
    });

    document.getElementById("priorityModeSelect")?.addEventListener("change", (event) => {
        state.priorityMode = event.target.value;
        renderFeed();
    });

    document.getElementById("viewerNgoSelect")?.addEventListener("change", (event) => {
        state.viewerNgoId = event.target.value;
        if (state.viewerNgoId) {
            state.priorityMode = "LOCATION";
            document.getElementById("priorityModeSelect").value = "LOCATION";
        }
        renderFeed();
    });

    document.querySelectorAll(".z-chip-btn[data-quick-food]").forEach((btn) => {
        btn.addEventListener("click", () => {
            document.getElementById("donorPortalFoodInput").value = btn.dataset.quickFood || "";
            if (btn.dataset.quickCat) {
                document.getElementById("donorPortalCategorySelect").value = btn.dataset.quickCat;
            }
            document.getElementById("donorPortalFoodInput")?.focus();
        });
    });

    const logBackdrop = document.getElementById("logModalBackdrop");
    document.getElementById("openLogModalBtn")?.addEventListener("click", openLogModal);
    document.getElementById("topbarLogBtn")?.addEventListener("click", openLogModal);
    document.getElementById("closeLogModalBtn")?.addEventListener("click", closeLogModal);
    document.getElementById("cancelLogModalBtn")?.addEventListener("click", closeLogModal);
    document.getElementById("doneLogModalBtn")?.addEventListener("click", closeLogModal);
    logBackdrop?.addEventListener("click", (event) => {
        if (event.target === logBackdrop) closeLogModal();
    });

    document.getElementById("donorPresetSelect")?.addEventListener("change", (event) => {
        const selectedId = Number(event.target.value);
        const donor = state.donors.find((item) => item.id === selectedId);
        if (donor) {
            document.getElementById("donorNameInput").value = donor.name;
            document.getElementById("donorAddressInput").value = donor.address;
            document.getElementById("donorLatInput").value = donor.latitude;
            document.getElementById("donorLonInput").value = donor.longitude;
        }
    });

    document.getElementById("logDonationForm")?.addEventListener("submit", handleCreateDonation);
    document.getElementById("donorUploadForm")?.addEventListener("submit", handleDonorPortalUpload);
    document.getElementById("donorProfileForm")?.addEventListener("submit", handleDonorProfileSave);

    const regBackdrop = document.getElementById("registerOrgBackdrop");
    document.getElementById("openRegisterOrgBtn")?.addEventListener("click", () => openOrgModal(null));
    document.getElementById("closeRegisterOrgBtn")?.addEventListener("click", closeRegisterModal);
    document.getElementById("cancelRegisterOrgBtn")?.addEventListener("click", closeRegisterModal);
    regBackdrop?.addEventListener("click", (event) => {
        if (event.target === regBackdrop) closeRegisterModal();
    });
    document.getElementById("registerOrgForm")?.addEventListener("submit", handleSaveOrganization);

    const pinBackdrop = document.getElementById("pinModalBackdrop");
    document.getElementById("closePinModalBtn")?.addEventListener("click", closePinModal);
    document.getElementById("cancelPinBtn")?.addEventListener("click", closePinModal);
    pinBackdrop?.addEventListener("click", (event) => {
        if (event.target === pinBackdrop) closePinModal();
    });
    document.getElementById("pinVerifyForm")?.addEventListener("submit", handleCollect);
    bindPinInputs();

    const rejectBackdrop = document.getElementById("rejectModalBackdrop");
    document.getElementById("closeRejectModalBtn")?.addEventListener("click", closeRejectModal);
    document.getElementById("cancelRejectBtn")?.addEventListener("click", closeRejectModal);
    rejectBackdrop?.addEventListener("click", (event) => {
        if (event.target === rejectBackdrop) closeRejectModal();
    });
    document.getElementById("rejectOrgForm")?.addEventListener("submit", handleRejectSubmit);

    document.getElementById("mobileMenuBtn")?.addEventListener("click", toggleMobileNav);

    document.addEventListener("keydown", (event) => {
        if (event.key !== "Escape") return;
        if (!document.getElementById("pinModalBackdrop").classList.contains("hidden")) {
            closePinModal();
        } else if (!document.getElementById("rejectModalBackdrop").classList.contains("hidden")) {
            closeRejectModal();
        } else if (!document.getElementById("logModalBackdrop").classList.contains("hidden")) {
            closeLogModal();
        } else if (!document.getElementById("registerOrgBackdrop").classList.contains("hidden")) {
            closeRegisterModal();
        } else {
            closeMobileNav();
        }
    });
}

function toggleMobileNav() {
    const drawer = document.getElementById("mobileNavDrawer");
    if (!drawer) return;
    const isHidden = drawer.hidden;
    drawer.hidden = !isHidden;
    document.getElementById("mobileMenuBtn")?.setAttribute("aria-expanded", String(isHidden));
}

function closeMobileNav() {
    const drawer = document.getElementById("mobileNavDrawer");
    if (drawer) drawer.hidden = true;
    document.getElementById("mobileMenuBtn")?.setAttribute("aria-expanded", "false");
}

function setFilter(filter) {
    state.filter = filter;
    document.querySelectorAll(".filter-tab").forEach((tab) => {
        const active = tab.dataset.filter === filter;
        tab.classList.toggle("active", active);
        tab.setAttribute("aria-pressed", String(active));
    });
    renderFeed();
}

function getOrgStatus(org) {
    if (!org) return "PENDING";
    if (org.verified) return "VERIFIED";
    if (String(org.verificationStatus || "").toUpperCase() === "REJECTED") return "REJECTED";
    return "PENDING";
}

async function loadAllData({ silent = false, initial = false } = {}) {
    if (state.syncInFlight) return;
    state.syncInFlight = true;

    const prevPendingCount = state.allOrganizations.filter((o) => getOrgStatus(o) === "PENDING").length;
    const prevAvailableCount = state.donations.filter((d) => d.status === "AVAILABLE").length;
    const prevSessionStatus = state.session?.verificationStatus || (state.session?.organizationVerified ? "VERIFIED" : "PENDING");

    try {
        const responses = await Promise.all([
            fetch("/api/v1/donations"),
            fetch("/api/v1/organizations?role=NGO&verifiedOnly=true"),
            fetch("/api/v1/organizations?role=DONOR&verifiedOnly=true"),
            fetch("/api/v1/organizations"),
            fetch("/api/v1/stats"),
        ]);
        const [donations, ngos, donors, allOrgs, stats] = await Promise.all(responses.map(readJsonResponse));

        state.donations = donations;
        state.ngos = ngos;
        state.donors = donors;
        state.allOrganizations = allOrgs;
        state.stats = stats;

        if (state.session?.organizationId) {
            const matchedOrg = allOrgs.find((o) => o.id === state.session.organizationId);
            if (matchedOrg) {
                const newStatus = getOrgStatus(matchedOrg);
                state.session.organizationVerified = matchedOrg.verified;
                state.session.verificationStatus = newStatus;
                state.session.rejectionReason = matchedOrg.rejectionReason || "";
                state.session.organizationName = matchedOrg.name;
                state.session.contactPhone = matchedOrg.contactPhone || "";
                state.session.address = matchedOrg.address || "";
                state.session.licenseNumber = matchedOrg.licenseNumber || "";
                state.session.latitude = matchedOrg.latitude;
                state.session.longitude = matchedOrg.longitude;
                if (matchedOrg.contactPerson) {
                    state.session.fullName = matchedOrg.contactPerson;
                }
                document.getElementById("sidebarUserName").textContent = state.session.fullName || "AnnaDhara";
                document.getElementById("sidebarUserOrg").textContent = state.session.organizationName || "Operations";

                if (!initial && state.session.role === "DONOR" && prevSessionStatus !== newStatus) {
                    if (newStatus === "VERIFIED") {
                        showToast("✓ Your kitchen account was approved by Dispatch Manager!", "success");
                    } else if (newStatus === "REJECTED") {
                        showToast("Your approval status changed to Declined. Check Kitchen Profile.", "error");
                    } else {
                        showToast("Your account verification status updated to Pending.", "info");
                    }
                }
            }
        }

        if (!initial && state.session?.role === "DISPATCH_MANAGER") {
            const newPendingCount = allOrgs.filter((o) => getOrgStatus(o) === "PENDING").length;
            const newAvailableCount = donations.filter((d) => d.status === "AVAILABLE").length;
            if (newPendingCount > prevPendingCount) {
                showToast("New donor registration waiting in Approvals!", "info");
            } else if (newAvailableCount > prevAvailableCount) {
                showToast("New surplus food batch posted to Rescue Queue!", "success");
            }
        }

        populateDonorSelect();
        populateViewerNgoSelect();
        renderHeaderStats(stats);
        renderFilterCounts();
        renderApprovals();
        renderOverviewQueue();
        renderFeed();
        renderAccounts();
        renderDonorPortalState();
        syncDonorUploadDefaults(false);
    } catch (error) {
        if (!silent) {
            showToast(`Could not load AnnaDhara data: ${error.message}`, "error");
        }
    } finally {
        state.syncInFlight = false;
    }
}

async function readJsonResponse(response) {
    let data;
    try {
        data = await response.json();
    } catch {
        throw new Error(`Server returned an unreadable response (${response.status}).`);
    }
    if (!response.ok) {
        throw new Error(data.error || data.message || `Request failed (${response.status}).`);
    }
    return data;
}

function populateDonorSelect() {
    const select = document.getElementById("donorPresetSelect");
    if (!select) return;
    const current = select.value;
    select.innerHTML = '<option value="">Choose a verified donor account</option>';
    state.donors.forEach((donor) => {
        select.appendChild(new Option(`✓ ${donor.name} (${String(donor.address || "").split(",")[0]})`, donor.id));
    });
    if (current) select.value = current;
}

function populateViewerNgoSelect() {
    const select = document.getElementById("viewerNgoSelect");
    if (!select) return;
    const current = state.viewerNgoId;
    select.innerHTML = '<option value="">All locations</option>';
    state.ngos.forEach((ngo) => {
        select.appendChild(new Option(`${ngo.name}`, String(ngo.id)));
    });
    select.value = current;
}

function renderHeaderStats(stats) {
    const activeDonations = Number(stats.availableBatches || 0) + Number(stats.claimedBatches || 0);
    const verifiedCount = state.allOrganizations.filter((org) => org.verified).length;
    const pendingCount = state.allOrganizations.filter((org) => getOrgStatus(org) === "PENDING").length;

    animateCount(document.getElementById("totalMealsRescued"), Number(stats.totalMealsRescued || 0));
    animateCount(document.getElementById("totalCo2Prevented"), Number(stats.totalCo2PreventedKg || 0), 1);
    animateCount(document.getElementById("activeDonations"), activeDonations);
    animateCount(document.getElementById("pendingApprovalsMetric"), pendingCount);

    const summaryEl = document.getElementById("overviewVerifiedSummary");
    if (summaryEl) {
        summaryEl.textContent = `${verifiedCount} Verified Partners · ${pendingCount} Pending`;
    }

    const statusPill = document.getElementById("aiStatusPill");
    const statusText = document.getElementById("aiStatusText");
    const settingsStatus = document.getElementById("settingsAiStatus");
    const settingsBadge = document.getElementById("settingsAiBadge");
    statusPill?.classList.remove("fallback");

    if (stats.aiServiceOnline) {
        if (statusText) statusText.textContent = "Live · AI Online";
        if (settingsStatus) settingsStatus.textContent = "FastAPI spoilage & distance service connected";
        if (settingsBadge) {
            settingsBadge.textContent = "AI CONNECTED";
            settingsBadge.classList.remove("setting-ai");
        }
    } else {
        statusPill?.classList.add("fallback");
        if (statusText) statusText.textContent = "Live · Auto Sync";
        if (settingsStatus) settingsStatus.textContent = "Built-in Java shelf-life & distance engine active";
        if (settingsBadge) {
            settingsBadge.textContent = "LIVE ENGINE";
            settingsBadge.classList.add("setting-ai");
        }
    }

    document.getElementById("navDonationCount").textContent = state.donations.length.toLocaleString();
    document.getElementById("navVerifiedCount").textContent = state.allOrganizations.length.toLocaleString();

    ["navPendingCount", "mobilePendingCount"].forEach((id) => {
        const badge = document.getElementById(id);
        if (!badge) return;
        badge.textContent = pendingCount.toLocaleString();
        badge.classList.toggle("has-items", pendingCount > 0);
    });
}

function animateCount(element, target, decimals = 0) {
    if (!element) return;
    const start = Number(element.dataset.count || 0);
    if (Math.abs(start - target) < 0.001) {
        element.textContent = target.toLocaleString(undefined, {
            minimumFractionDigits: decimals,
            maximumFractionDigits: decimals,
        });
        return;
    }
    const duration = 450;
    const startedAt = performance.now();
    element.dataset.count = String(target);

    function tick(now) {
        const progress = Math.min(1, (now - startedAt) / duration);
        const eased = 1 - Math.pow(1 - progress, 3);
        const value = start + (target - start) * eased;
        element.textContent = value.toLocaleString(undefined, {
            minimumFractionDigits: decimals,
            maximumFractionDigits: decimals,
        });
        if (progress < 1) window.requestAnimationFrame(tick);
    }
    window.requestAnimationFrame(tick);
}

function renderFilterCounts() {
    document.getElementById("countAll").textContent = state.donations.length;
    document.getElementById("countAvailable").textContent =
        state.donations.filter((d) => d.status === "AVAILABLE").length;
    document.getElementById("countClaimed").textContent =
        state.donations.filter((d) => d.status === "CLAIMED").length;
    document.getElementById("countCollected").textContent =
        state.donations.filter((d) => d.status === "COLLECTED").length;
}

function renderApprovals() {
    const pendingOrgs = state.allOrganizations.filter((org) => getOrgStatus(org) === "PENDING");
    const reviewedOrgs = state.allOrganizations.filter((org) => getOrgStatus(org) !== "PENDING");

    const countEl = document.getElementById("approvalsPendingTitleCount");
    if (countEl) countEl.textContent = pendingOrgs.length.toLocaleString();

    const overviewList = document.getElementById("overviewApprovalsList");
    if (overviewList) {
        if (!pendingOrgs.length) {
            overviewList.innerHTML = '<div class="z-overview-row"><div class="z-overview-main"><span class="verified-badge">✓ All caught up</span><div><strong>No pending approvals right now</strong><small>New donor or Ashrama registrations appear here automatically.</small></div></div></div>';
        } else {
            overviewList.innerHTML = "";
            pendingOrgs.forEach((org) => {
                const row = document.createElement("div");
                row.className = "z-overview-row";
                row.innerHTML = `
                    <div class="z-overview-main">
                        <span class="pending-badge">PENDING</span>
                        <div>
                            <strong>${escapeHtml(org.name)} (${org.role === "DONOR" ? "Food Donor" : "Ashrama"})</strong>
                            <small>${escapeHtml(org.contactPerson || "Contact")} · ${escapeHtml(org.contactPhone || "No phone")} · ${escapeHtml(org.licenseNumber)} · ${escapeHtml(org.address)}</small>
                        </div>
                    </div>
                    <div class="z-overview-meta">
                        <button class="z-btn-green approve-quick-btn" type="button">✓ Approve</button>
                        <button class="z-btn-danger decline-quick-btn" type="button">Decline</button>
                    </div>
                `;
                row.querySelector(".approve-quick-btn")?.addEventListener("click", () => handleToggleVerify(org, true));
                row.querySelector(".decline-quick-btn")?.addEventListener("click", () => openRejectModal(org));
                overviewList.appendChild(row);
            });
        }
    }

    const pendingGrid = document.getElementById("pendingApprovalsGrid");
    if (pendingGrid) {
        if (!pendingOrgs.length) {
            pendingGrid.innerHTML = '<div class="empty-state">All registered accounts have been reviewed.</div>';
        } else {
            pendingGrid.innerHTML = "";
            pendingOrgs.forEach((org) => pendingGrid.appendChild(buildPartnerCard(org, true)));
        }
    }

    const reviewedGrid = document.getElementById("reviewedApprovalsGrid");
    if (reviewedGrid) {
        reviewedGrid.innerHTML = "";
        reviewedOrgs.forEach((org) => reviewedGrid.appendChild(buildPartnerCard(org, true)));
    }
}

function renderOverviewQueue() {
    const container = document.getElementById("overviewQueueList");
    if (!container) return;

    const available = state.donations.filter((d) => d.status === "AVAILABLE").slice(0, 4);
    if (!available.length) {
        container.innerHTML = '<div class="empty-state">No food batches waiting in queue right now.</div>';
        return;
    }

    container.innerHTML = available.map((d, index) => `
        <div class="z-overview-row">
            <div class="z-overview-main">
                <span class="z-fcfs-badge">#${index + 1}</span>
                <div>
                    <strong>${escapeHtml(d.foodDescription)}</strong>
                    <small>${escapeHtml(d.donorName)} · ${Number(d.quantityServings).toLocaleString()} servings${d.contactPhone ? ` · ${escapeHtml(d.contactPhone)}` : ""}</small>
                </div>
            </div>
            <div class="z-overview-meta">
                <span>Nearest: <strong>${escapeHtml(d.recommendedNgoName || "Verified Ashrama")}</strong> (${d.recommendedNgoDistanceKm != null ? `${Number(d.recommendedNgoDistanceKm).toFixed(1)} km` : "—"})</span>
                <span class="badge badge-${escapeHtml(d.urgencyLevel)}">${escapeHtml(formatSafeUntil(d.expiresAt))}</span>
            </div>
        </div>
    `).join("");
}

function getSortedDonations() {
    const filtered = state.filter === "ALL"
        ? [...state.donations]
        : state.donations.filter((d) => d.status === state.filter);

    const viewerNgo = state.ngos.find((n) => String(n.id) === String(state.viewerNgoId));

    const enriched = filtered.map((d, idx) => {
        const viewerDistanceKm = viewerNgo
            ? haversineKm(viewerNgo.latitude, viewerNgo.longitude, d.donorLatitude, d.donorLongitude)
            : (d.recommendedNgoDistanceKm ?? 999);
        return { donation: d, fcfsIndex: idx + 1, viewerDistanceKm };
    });

    if (state.priorityMode === "LOCATION") {
        const statusOrder = { AVAILABLE: 0, CLAIMED: 1, COLLECTED: 2 };
        enriched.sort((a, b) => {
            const sa = statusOrder[a.donation.status] ?? 2;
            const sb = statusOrder[b.donation.status] ?? 2;
            if (sa !== sb) return sa - sb;
            if (Math.abs(a.viewerDistanceKm - b.viewerDistanceKm) > 0.01) {
                return a.viewerDistanceKm - b.viewerDistanceKm;
            }
            return a.donation.id - b.donation.id;
        });
    }

    return enriched;
}

function renderFeed() {
    const container = document.getElementById("donationFeed");
    if (!container) return;
    const items = getSortedDonations();

    if (!items.length) {
        const label = state.filter === "ALL"
            ? "No donations logged yet."
            : `No donations in the ${state.filter.toLowerCase()} state.`;
        container.innerHTML = `<div class="empty-state">${escapeHtml(label)}</div>`;
        return;
    }

    container.innerHTML = "";
    items.forEach((item) => {
        container.appendChild(buildDonationCard(item));
    });
}

function buildDonationCard({ donation, fcfsIndex, viewerDistanceKm }) {
    const card = document.createElement("article");
    card.className = `donation-card urgency-${donation.urgencyLevel} status-${donation.status}`;
    card.dataset.id = donation.id;

    const viewerNgo = state.ngos.find((n) => String(n.id) === String(state.viewerNgoId));
    const minutes = getMinutesRemaining(donation.expiresAt);
    const urgentTime = minutes <= 90 && donation.status !== "COLLECTED";
    const quantity = Number(donation.quantityServings || 0);
    const createdText = donation.createdAt
        ? new Date(donation.createdAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
        : "";

    const donorOrg = state.allOrganizations.find((o) =>
        (donation.donorOrganizationId && o.id === donation.donorOrganizationId) || o.name === donation.donorName
    );
    const phone = donation.contactPhone || donorOrg?.contactPhone || "";
    const contactPerson = donorOrg?.contactPerson || "";
    const contactSummary = [contactPerson, phone].filter(Boolean).join(" · ");

    const distanceLabel = viewerNgo
        ? `${viewerDistanceKm.toFixed(1)} km from ${viewerNgo.name}`
        : (donation.recommendedNgoDistanceKm != null
            ? `${Number(donation.recommendedNgoDistanceKm).toFixed(1)} km to ${donation.recommendedNgoName}`
            : "Location matched");

    const notesHtml = donation.pickupNotes
        ? `<div class="card-notes-pill"><strong>Pickup Note:</strong> ${escapeHtml(donation.pickupNotes)}</div>`
        : "";

    card.innerHTML = `
        <div class="card-top">
            <div>
                <div class="card-title">${escapeHtml(donation.foodDescription)}</div>
                <div class="card-donor">
                    <span class="verified-badge">✓ Verified Donor</span>
                    <strong>${escapeHtml(donation.donorName)}</strong> · ${escapeHtml(donation.donorAddress || "Bengaluru")}
                    ${contactSummary ? ` · ${escapeHtml(contactSummary)}` : ""}
                </div>
            </div>
            <div class="badges-right">
                <span class="badge badge-STANDARD">#${fcfsIndex} FCFS${createdText ? ` · ${createdText}` : ""}</span>
                <span class="badge badge-status-${escapeHtml(donation.status)}">${escapeHtml(donation.status)}</span>
            </div>
        </div>

        <div class="meta-grid">
            <span class="meta-item"><strong>${quantity.toLocaleString()}</strong> servings</span>
            <span class="meta-item"><strong>${escapeHtml(formatEnum(donation.foodCategory))}</strong> (${escapeHtml(formatEnum(donation.storageCondition))})</span>
            <span class="meta-item"><strong>${escapeHtml(distanceLabel)}</strong></span>
        </div>

        ${notesHtml}

        <div class="safe-until-bar">
            <span>Safe window: <strong class="safe-until-text ${urgentTime ? "safe-time-urgent" : ""}" data-expires="${escapeHtml(donation.expiresAt)}">${escapeHtml(formatSafeUntil(donation.expiresAt))}</strong></span>
            <span class="safe-engine">${escapeHtml(donation.urgencyLevel)}</span>
        </div>

        <div class="card-actions"></div>`;

    renderCardActions(card.querySelector(".card-actions"), donation, viewerNgo);
    return card;
}

function renderCardActions(container, donation, viewerNgo) {
    if (donation.status === "AVAILABLE") {
        const select = document.createElement("select");
        select.className = "ngo-select";
        select.setAttribute("aria-label", "Select verified Ashrama or NGO");

        if (!state.ngos.length) {
            select.add(new Option("No verified Ashramas available", ""));
            select.disabled = true;
        }
        state.ngos.forEach((ngo) => {
            const dist = haversineKm(ngo.latitude, ngo.longitude, donation.donorLatitude, donation.donorLongitude);
            const option = new Option(`✓ ${ngo.name} (${dist.toFixed(1)} km · cap ${ngo.maxCapacity})`, ngo.name);
            if (viewerNgo && ngo.id === viewerNgo.id) {
                option.selected = true;
            } else if (!viewerNgo && ngo.name === donation.recommendedNgoName) {
                option.selected = true;
            }
            select.appendChild(option);
        });

        const claimButton = document.createElement("button");
        claimButton.type = "button";
        claimButton.className = "z-btn-primary z-btn-sm";
        claimButton.textContent = "Assign & Approve Pickup";
        claimButton.disabled = state.ngos.length === 0;
        claimButton.addEventListener("click", () => handleClaim(donation.id, select.value));
        container.append(select, claimButton);
    } else if (donation.status === "CLAIMED") {
        const claimedOrg = state.allOrganizations.find((o) => o.name === donation.claimedByNgo);
        const contactHint = claimedOrg?.contactPhone ? ` (${claimedOrg.contactPerson || "Coordinator"} · ${claimedOrg.contactPhone})` : "";

        const info = document.createElement("div");
        info.className = "claimed-info";
        info.textContent = `Assigned to ✓ ${donation.claimedByNgo || "Verified Ashrama"}${contactHint}`;

        const pinBadge = document.createElement("span");
        pinBadge.className = "pin-display-pill";
        pinBadge.textContent = `PIN · ${donation.pickupOtp || "—"}`;

        const verifyButton = document.createElement("button");
        verifyButton.type = "button";
        verifyButton.className = "z-btn-green";
        verifyButton.textContent = "Verify Pickup PIN";
        verifyButton.addEventListener("click", () => openPinModal(donation));
        container.append(info, pinBadge, verifyButton);
    } else {
        const banner = document.createElement("div");
        banner.className = "collected-banner";
        const collectedTime = donation.collectedAt
            ? new Date(donation.collectedAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
            : "Verified";
        banner.textContent = `✓ Collected & PIN Verified by ${donation.claimedByNgo || "Verified Ashrama"} · ${collectedTime}`;
        container.appendChild(banner);
    }
}

function syncDonorUploadDefaults(force = false) {
    if (state.session?.role !== "DONOR") return;
    const myOrg = state.allOrganizations.find((o) => o.id === state.session.organizationId);
    const addr = myOrg?.address || state.session.address || "";
    const phone = myOrg?.contactPhone || state.session.contactPhone || "";
    const orgKey = `${state.session.organizationId}:${addr}:${phone}`;

    const addrEl = document.getElementById("donorPortalAddressInput");
    const phoneEl = document.getElementById("donorPortalPhoneInput");
    if (!addrEl || !phoneEl) return;

    const isActivelyEditing = document.activeElement === addrEl || document.activeElement === phoneEl;
    if (force || (!isActivelyEditing && (state.donorUploadDefaultsOrgKey !== orgKey || !addrEl.value || !phoneEl.value))) {
        if (force || state.donorUploadDefaultsOrgKey !== orgKey || !addrEl.value) {
            addrEl.value = addr;
        }
        if (force || state.donorUploadDefaultsOrgKey !== orgKey || !phoneEl.value) {
            phoneEl.value = phone;
        }
        state.donorUploadDefaultsOrgKey = orgKey;
    }
}

function populateDonorProfileForm() {
    if (state.session?.role !== "DONOR") return;
    const myOrg = state.allOrganizations.find((o) => o.id === state.session.organizationId);

    const orgInput = document.getElementById("profileOrgInput");
    if (!orgInput) return;

    orgInput.value = myOrg?.name || state.session.organizationName || "";
    document.getElementById("profileLicenseInput").value = myOrg?.licenseNumber || state.session.licenseNumber || "";
    document.getElementById("profilePersonInput").value = myOrg?.contactPerson || state.session.fullName || "";
    document.getElementById("profilePhoneInput").value = myOrg?.contactPhone || state.session.contactPhone || "";
    document.getElementById("profileAddressInput").value = myOrg?.address || state.session.address || "";
    document.getElementById("profileLatInput").value = myOrg?.latitude ?? state.session.latitude ?? 12.9592;
    document.getElementById("profileLonInput").value = myOrg?.longitude ?? state.session.longitude ?? 77.5110;
}

function buildDonorStatusHtml(myOrg) {
    const status = myOrg ? getOrgStatus(myOrg) : (state.session.verificationStatus || (state.session.organizationVerified ? "VERIFIED" : "PENDING"));
    const orgName = myOrg?.name || state.session.organizationName || "";
    const metaLine = [myOrg?.address || state.session.address, myOrg?.licenseNumber || state.session.licenseNumber, myOrg?.contactPhone || state.session.contactPhone]
        .filter(Boolean)
        .join(" · ");

    if (status === "VERIFIED") {
        return {
            cssClass: "is-verified",
            html: `
                <div>
                    <span class="verified-badge">✓ Approved &amp; Verified Kitchen</span>
                    <strong style="display:block;margin-top:6px;font-size:16px;color:#0f172a;">${escapeHtml(orgName)}</strong>
                    <small style="color:#475569;">${escapeHtml(metaLine)}</small>
                </div>
                <span style="color:#15803d;font-size:13px;font-weight:800;">Ready to donate surplus food</span>
            `,
        };
    }

    if (status === "REJECTED") {
        const reason = myOrg?.rejectionReason || state.session.rejectionReason || "Please review your FSSAI ID and kitchen details, then resubmit.";
        return {
            cssClass: "is-rejected",
            html: `
                <div>
                    <span class="rejected-badge">✕ Approval Declined</span>
                    <strong style="display:block;margin-top:6px;font-size:16px;color:#0f172a;">${escapeHtml(orgName)}</strong>
                    <small style="color:#be123c;font-weight:600;">Manager note: ${escapeHtml(reason)}</small>
                </div>
                <button class="z-btn-primary z-btn-sm" id="bannerEditProfileBtn" type="button">Edit &amp; Resubmit →</button>
            `,
        };
    }

    return {
        cssClass: "is-pending",
        html: `
            <div>
                <span class="pending-badge">⏳ Pending Dispatch Manager Approval</span>
                <strong style="display:block;margin-top:6px;font-size:16px;color:#0f172a;">${escapeHtml(orgName)}</strong>
                <small style="color:#475569;">${escapeHtml(metaLine)} — Your account details are live on the Manager’s Approval queue. Uploading unlocks automatically once approved.</small>
            </div>
        `,
    };
}

function renderDonorPortalState() {
    if (state.session?.role !== "DONOR") return;

    const myOrg = state.allOrganizations.find((o) => o.id === state.session.organizationId);
    const status = myOrg ? getOrgStatus(myOrg) : (state.session.organizationVerified ? "VERIFIED" : "PENDING");
    const verified = status === "VERIFIED";

    const statusObj = buildDonorStatusHtml(myOrg);
    ["donorVerificationBanner", "donorProfileBanner"].forEach((id) => {
        const el = document.getElementById(id);
        if (!el) return;
        el.className = `z-status-banner ${statusObj.cssClass}`;
        el.innerHTML = statusObj.html;
        el.querySelector("#bannerEditProfileBtn")?.addEventListener("click", () => switchView("donor-profile"));
    });

    const uploadBtn = document.getElementById("donorPortalSubmitBtn");
    if (uploadBtn) uploadBtn.disabled = !verified;

    const saveProfileBtn = document.getElementById("saveDonorProfileBtn");
    if (saveProfileBtn) {
        saveProfileBtn.textContent = status === "REJECTED"
            ? "Save & Resubmit for Approval →"
            : "Save Changes to Manager →";
    }

    const myBatches = state.donations.filter((d) =>
        (d.donorOrganizationId && d.donorOrganizationId === state.session.organizationId)
        || d.donorName.toLowerCase() === (state.session.organizationName || "").toLowerCase()
    );
    document.getElementById("navDonorBatchCount").textContent = myBatches.length.toLocaleString();

    const feed = document.getElementById("donorBatchesFeed");
    if (!feed) return;
    if (!myBatches.length) {
        feed.innerHTML = '<div class="empty-state">You have not donated any food batches yet.</div>';
        return;
    }

    feed.innerHTML = myBatches.map((d) => {
        const ashrama = state.allOrganizations.find((o) => o.name === d.claimedByNgo);
        const ashramaContact = ashrama?.contactPhone
            ? `${ashrama.contactPerson || "Coordinator"} · ${ashrama.contactPhone}`
            : "";

        const step1 = "done";
        const step2 = d.status === "AVAILABLE" ? "current" : "done";
        const step3 = d.status === "COLLECTED" ? "done" : (d.status === "CLAIMED" ? "current" : "");

        let statusFooter = `<span style="color:#475569;font-size:13px;">Sent to Manager Queue · Nearest Ashrama: <strong>${escapeHtml(d.recommendedNgoName || "Matching...")}</strong></span>`;
        if (d.status === "CLAIMED") {
            statusFooter = `
                <div class="claimed-info">Approved &amp; assigned to <strong>${escapeHtml(d.claimedByNgo)}</strong>${ashramaContact ? ` (${escapeHtml(ashramaContact)})` : ""}</div>
                <span class="pin-display-pill">Handover PIN · ${escapeHtml(d.pickupOtp)}</span>
            `;
        } else if (d.status === "COLLECTED") {
            statusFooter = `<div class="collected-banner">✓ Collected by ${escapeHtml(d.claimedByNgo)} · Handover PIN verified</div>`;
        }

        return `
            <article class="donation-card urgency-${escapeHtml(d.urgencyLevel)} status-${escapeHtml(d.status)}">
                <div class="card-top">
                    <div>
                        <div class="card-title">${escapeHtml(d.foodDescription)}</div>
                        <div class="card-donor">${Number(d.quantityServings).toLocaleString()} servings · ${escapeHtml(formatEnum(d.foodCategory))} · ${escapeHtml(d.donorAddress || "")}${d.contactPhone ? ` · ${escapeHtml(d.contactPhone)}` : ""}</div>
                    </div>
                    <div class="badges-right">
                        <span class="badge badge-status-${escapeHtml(d.status)}">${escapeHtml(d.status)}</span>
                    </div>
                </div>
                <div class="z-batch-steps">
                    <span class="z-step-pill ${step1}">1. Posted</span>
                    <span class="z-step-pill ${step2}">2. Ashrama Assigned</span>
                    <span class="z-step-pill ${step3}">3. Collected</span>
                </div>
                ${d.pickupNotes ? `<div class="card-notes-pill"><strong>Notes:</strong> ${escapeHtml(d.pickupNotes)}</div>` : ""}
                <div class="safe-until-bar">
                    <span>Safe window: <strong class="safe-until-text" data-expires="${escapeHtml(d.expiresAt)}">${escapeHtml(formatSafeUntil(d.expiresAt))}</strong></span>
                    <span class="safe-engine">${escapeHtml(d.urgencyLevel)}</span>
                </div>
                <div class="card-actions">${statusFooter}</div>
            </article>
        `;
    }).join("");
}

async function handleDonorPortalUpload(event) {
    event.preventDefault();
    if (!state.session || state.session.role !== "DONOR") return;

    const errEl = document.getElementById("donorPortalError");
    const okEl = document.getElementById("donorPortalSuccess");
    const btn = document.getElementById("donorPortalSubmitBtn");
    errEl.hidden = true;
    okEl.classList.add("hidden");
    btn.disabled = true;

    const myOrg = state.allOrganizations.find((o) => o.id === state.session.organizationId);
    const payload = {
        donorName: state.session.organizationName,
        donorAddress: document.getElementById("donorPortalAddressInput").value.trim() || myOrg?.address || "Bengaluru",
        contactPhone: document.getElementById("donorPortalPhoneInput").value.trim() || myOrg?.contactPhone || "",
        pickupNotes: document.getElementById("donorPortalNotesInput").value.trim(),
        donorLatitude: myOrg?.latitude ?? state.session.latitude ?? 12.9710,
        donorLongitude: myOrg?.longitude ?? state.session.longitude ?? 77.5110,
        foodDescription: document.getElementById("donorPortalFoodInput").value.trim(),
        foodCategory: document.getElementById("donorPortalCategorySelect").value,
        storageCondition: document.getElementById("donorPortalStorageSelect").value,
        quantityServings: Number(document.getElementById("donorPortalServingsInput").value),
        preparedMinutesAgo: Number(document.getElementById("donorPortalPreparedInput").value),
    };

    try {
        const res = await fetch("/api/v1/donations", {
            method: "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify(payload),
        });
        const created = await readJsonResponse(res);
        document.getElementById("donorPortalFoodInput").value = "";
        document.getElementById("donorPortalNotesInput").value = "";
        document.getElementById("donorPortalServingsInput").value = 60;
        document.getElementById("donorPortalPreparedInput").value = 45;
        okEl.innerHTML = `
            <div class="result-heading"><span class="result-check">✓</span> Food batch sent to Manager Queue (#${escapeHtml(created.id)})</div>
            <p class="result-note">Nearest verified Ashrama matched: <strong>${escapeHtml(created.recommendedNgoName || "Matching")}</strong> (${created.recommendedNgoDistanceKm ?? "—"} km). Track live approval and Pickup PIN in <strong>My Donations</strong>.</p>
        `;
        okEl.classList.remove("hidden");
        await loadAllData();
        showToast("Surplus food batch synced to Dispatch Manager!", "success");
    } catch (error) {
        errEl.textContent = error.message;
        errEl.hidden = false;
    } finally {
        btn.disabled = !state.session.organizationVerified;
    }
}

async function handleDonorProfileSave(event) {
    event.preventDefault();
    if (!state.session || state.session.role !== "DONOR") return;

    const errEl = document.getElementById("donorProfileError");
    const okEl = document.getElementById("donorProfileSuccess");
    const btn = document.getElementById("saveDonorProfileBtn");
    errEl.hidden = true;
    okEl.classList.add("hidden");
    btn.disabled = true;

    const myOrg = state.allOrganizations.find((o) => o.id === state.session.organizationId);
    const wasRejected = getOrgStatus(myOrg) === "REJECTED";

    const payload = {
        organizationName: document.getElementById("profileOrgInput").value.trim(),
        licenseNumber: document.getElementById("profileLicenseInput").value.trim(),
        fullName: document.getElementById("profilePersonInput").value.trim(),
        contactPhone: document.getElementById("profilePhoneInput").value.trim(),
        address: document.getElementById("profileAddressInput").value.trim(),
        latitude: Number(document.getElementById("profileLatInput").value),
        longitude: Number(document.getElementById("profileLonInput").value),
        resubmitForApproval: wasRejected,
    };

    try {
        const res = await fetch("/api/v1/auth/donor-profile", {
            method: "PUT",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify(payload),
        });
        const updatedSession = await readJsonResponse(res);
        state.session = updatedSession;
        state.donorUploadDefaultsOrgKey = "";
        applyRoleShell();
        await loadAllData();
        okEl.innerHTML = `
            <div class="result-heading"><span class="result-check">✓</span> Profile saved &amp; synced to Dispatch Manager</div>
            <p class="result-note">${wasRejected ? "Your account has been resubmitted for Manager approval." : "All updated contact and address details are now live on the Manager account."}</p>
        `;
        okEl.classList.remove("hidden");
        showToast("Kitchen profile updated on Manager account!", "success");
    } catch (error) {
        errEl.textContent = error.message;
        errEl.hidden = false;
    } finally {
        btn.disabled = false;
    }
}

function renderAccounts() {
    const container = document.getElementById("accountsGrid");
    if (!container) return;

    const list = state.allOrganizations.filter((org) => {
        const status = getOrgStatus(org);
        if (state.orgFilter === "PENDING" && status !== "PENDING") return false;
        if (state.orgFilter === "REJECTED" && status !== "REJECTED") return false;
        if ((state.orgFilter === "NGO" || state.orgFilter === "DONOR") && org.role !== state.orgFilter) return false;
        if (state.contactSearch) {
            const haystack = `${org.name} ${org.address} ${org.contactPerson || ""} ${org.contactPhone || ""} ${org.licenseNumber}`.toLowerCase();
            if (!haystack.includes(state.contactSearch)) return false;
        }
        return true;
    });

    if (!list.length) {
        container.innerHTML = '<div class="empty-state">No partners match your filter.</div>';
        return;
    }

    container.innerHTML = "";
    list.forEach((org) => container.appendChild(buildPartnerCard(org, false)));
}

function buildPartnerCard(org, isApprovalView = false) {
    const status = getOrgStatus(org);
    const card = document.createElement("article");
    card.className = `account-card ${status === "PENDING" ? "is-pending" : ""} ${status === "REJECTED" ? "is-rejected" : ""}`;

    let badgeHtml = '<span class="verified-badge">✓ Verified</span>';
    if (status === "PENDING") badgeHtml = '<span class="pending-badge">Pending Approval</span>';
    if (status === "REJECTED") badgeHtml = '<span class="rejected-badge">Declined</span>';

    const roleLabel = org.role === "NGO" ? "ASHRAMA / NGO" : "FOOD DONOR";

    let actionButtonsHtml = `<button class="z-btn-outline z-btn-sm edit-org-btn" type="button">Edit</button>`;
    if (status === "PENDING") {
        actionButtonsHtml = `
            <button class="z-btn-green verify-org-btn" type="button">✓ Approve</button>
            <button class="z-btn-danger reject-org-btn" type="button">Decline</button>
            ${isApprovalView ? "" : '<button class="z-btn-outline z-btn-sm edit-org-btn" type="button">Edit</button>'}
        `;
    } else if (status === "REJECTED") {
        actionButtonsHtml = `
            <button class="z-btn-green verify-org-btn" type="button">✓ Approve Anyway</button>
            <button class="z-btn-outline z-btn-sm edit-org-btn" type="button">Edit</button>
        `;
    } else {
        actionButtonsHtml = `
            <button class="z-btn-outline z-btn-sm edit-org-btn" type="button">Edit</button>
            <button class="z-btn-danger revoke-org-btn" type="button">Revoke</button>
        `;
    }

    card.innerHTML = `
        <div class="account-card-top">
            <div>
                <div class="account-card-role">${roleLabel}</div>
                <div class="account-card-title">${escapeHtml(org.name)}</div>
            </div>
            ${badgeHtml}
        </div>
        <div class="account-card-meta">
            <span>Contact: <strong>${escapeHtml(org.contactPerson || "Not set")}</strong> · <strong>${escapeHtml(org.contactPhone || "No phone")}</strong></span>
            <span>Email: ${escapeHtml(org.email || "—")}</span>
            <span>Reg / FSSAI: <strong>${escapeHtml(org.licenseNumber)}</strong></span>
            <span>Address: ${escapeHtml(org.address)}</span>
            ${org.role === "NGO" ? `<span>Meal capacity: <strong>${Number(org.maxCapacity).toLocaleString()} servings</strong></span>` : ""}
            ${status === "REJECTED" && org.rejectionReason ? `<span style="color:#be123c;">Decline reason: <strong>${escapeHtml(org.rejectionReason)}</strong></span>` : ""}
        </div>
        <div class="account-card-footer">
            <div class="account-card-actions">${actionButtonsHtml}</div>
        </div>
    `;

    card.querySelector(".edit-org-btn")?.addEventListener("click", () => openOrgModal(org));
    card.querySelector(".verify-org-btn")?.addEventListener("click", () => handleToggleVerify(org, true));
    card.querySelector(".revoke-org-btn")?.addEventListener("click", () => handleToggleVerify(org, false));
    card.querySelector(".reject-org-btn")?.addEventListener("click", () => openRejectModal(org));
    return card;
}

async function handleToggleVerify(org, shouldVerify) {
    const action = shouldVerify ? "verify" : "revoke";
    try {
        const response = await fetch(`/api/v1/organizations/${encodeURIComponent(org.id)}/${action}`, {
            method: "POST",
            headers: authHeaders(),
        });
        await readJsonResponse(response);
        showToast(shouldVerify ? `✓ Approved & verified ${org.name}` : `Moved ${org.name} back to Pending`, "success");
        await loadAllData();
    } catch (error) {
        showToast(error.message, "error");
    }
}

function openRejectModal(org) {
    document.getElementById("rejectOrgIdInput").value = String(org.id);
    document.getElementById("rejectReasonInput").value = "";
    document.getElementById("rejectModalDesc").textContent =
        `Decline ${org.name}? The donor will see your note and can edit and resubmit.`;
    document.getElementById("rejectModalBackdrop").classList.remove("hidden");
    document.getElementById("rejectReasonInput")?.focus();
}

function closeRejectModal() {
    document.getElementById("rejectModalBackdrop").classList.add("hidden");
    document.getElementById("rejectOrgForm").reset();
}

async function handleRejectSubmit(event) {
    event.preventDefault();
    const orgId = document.getElementById("rejectOrgIdInput").value;
    const reason = document.getElementById("rejectReasonInput").value.trim();
    if (!orgId) return;

    try {
        const response = await fetch(`/api/v1/organizations/${encodeURIComponent(orgId)}/reject`, {
            method: "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify({ reason }),
        });
        const saved = await readJsonResponse(response);
        closeRejectModal();
        showToast(`Declined ${saved.name}`, "info");
        await loadAllData();
    } catch (error) {
        showToast(error.message, "error");
    }
}

function openOrgModal(org = null) {
    document.getElementById("registerOrgError").hidden = true;
    const isEdit = Boolean(org);
    document.getElementById("registerOrgTitle").textContent = isEdit
        ? `Edit Partner: ${org.name}`
        : "Add Ashrama or Donor Contact";
    document.getElementById("orgEditIdInput").value = isEdit ? String(org.id) : "";
    document.getElementById("orgRoleSelect").value = isEdit ? org.role : "NGO";
    document.getElementById("orgLicenseInput").value = isEdit ? (org.licenseNumber || "") : "";
    document.getElementById("orgNameInput").value = isEdit ? (org.name || "") : "";
    document.getElementById("orgContactPersonInput").value = isEdit ? (org.contactPerson || "") : "";
    document.getElementById("orgContactPhoneInput").value = isEdit ? (org.contactPhone || "") : "";
    document.getElementById("orgEmailInput").value = isEdit ? (org.email || "") : "";
    document.getElementById("orgAddressInput").value = isEdit ? (org.address || "") : "";
    document.getElementById("orgCapacityInput").value = isEdit ? String(org.maxCapacity ?? 0) : "150";
    document.getElementById("orgLatInput").value = isEdit ? String(org.latitude) : "12.9710";
    document.getElementById("orgLonInput").value = isEdit ? String(org.longitude) : "77.5110";
    document.getElementById("orgVerifiedCheck").checked = isEdit ? Boolean(org.verified) : true;

    document.getElementById("registerOrgBackdrop").classList.remove("hidden");
    document.getElementById("orgNameInput").focus();
}

function closeRegisterModal() {
    if (state.loadingOrg) return;
    document.getElementById("registerOrgBackdrop").classList.add("hidden");
    document.getElementById("registerOrgForm").reset();
    document.getElementById("orgEditIdInput").value = "";
}

async function handleSaveOrganization(event) {
    event.preventDefault();
    if (state.loadingOrg) return;
    const errorPanel = document.getElementById("registerOrgError");
    errorPanel.hidden = true;
    state.loadingOrg = true;

    const editId = document.getElementById("orgEditIdInput").value.trim();
    const payload = {
        role: document.getElementById("orgRoleSelect").value,
        licenseNumber: document.getElementById("orgLicenseInput").value.trim(),
        name: document.getElementById("orgNameInput").value.trim(),
        contactPerson: document.getElementById("orgContactPersonInput").value.trim(),
        contactPhone: document.getElementById("orgContactPhoneInput").value.trim(),
        email: document.getElementById("orgEmailInput").value.trim(),
        address: document.getElementById("orgAddressInput").value.trim(),
        maxCapacity: Number(document.getElementById("orgCapacityInput").value || 0),
        latitude: Number(document.getElementById("orgLatInput").value),
        longitude: Number(document.getElementById("orgLonInput").value),
        verified: document.getElementById("orgVerifiedCheck").checked,
    };

    try {
        const url = editId
            ? `/api/v1/organizations/${encodeURIComponent(editId)}`
            : "/api/v1/organizations";
        const response = await fetch(url, {
            method: editId ? "PUT" : "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify(payload),
        });
        const saved = await readJsonResponse(response);
        closeRegisterModal();
        showToast(editId ? `Updated partner: ${saved.name}` : `Added ${saved.name}`, "success");
        await loadAllData();
    } catch (error) {
        errorPanel.textContent = error.message;
        errorPanel.hidden = false;
    } finally {
        state.loadingOrg = false;
    }
}

async function handleCreateDonation(event) {
    event.preventDefault();
    if (state.loadingDonation) return;
    const form = document.getElementById("logDonationForm");
    if (!form.reportValidity()) return;

    state.loadingDonation = true;
    const submitButton = document.getElementById("submitLogBtn");
    const progress = document.getElementById("triageProgress");
    const errorPanel = document.getElementById("formError");
    errorPanel.hidden = true;
    progress.hidden = false;
    submitButton.disabled = true;

    const payload = {
        donorName: document.getElementById("donorNameInput").value.trim(),
        donorAddress: document.getElementById("donorAddressInput").value.trim(),
        foodDescription: document.getElementById("foodDescInput").value.trim(),
        foodCategory: document.getElementById("foodCategorySelect").value,
        storageCondition: document.getElementById("storageSelect").value,
        quantityServings: Number(document.getElementById("servingsInput").value),
        preparedMinutesAgo: Number(document.getElementById("preparedAgoInput").value),
        donorLatitude: Number(document.getElementById("donorLatInput").value),
        donorLongitude: Number(document.getElementById("donorLonInput").value),
    };

    try {
        const response = await fetch("/api/v1/donations", {
            method: "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify(payload),
        });
        const donation = await readJsonResponse(response);
        renderTriageResult(donation);
        form.querySelectorAll(".z-field, .z-field-grid-2, .location-details").forEach((el) => {
            el.hidden = true;
        });
        document.getElementById("modalActions").classList.add("hidden");
        document.getElementById("triageResult").classList.remove("hidden");
        document.getElementById("resultActions").classList.remove("hidden");
        await loadAllData();
    } catch (error) {
        errorPanel.textContent = error.message;
        errorPanel.hidden = false;
    } finally {
        state.loadingDonation = false;
        progress.hidden = true;
        submitButton.disabled = false;
    }
}

function renderTriageResult(donation) {
    const result = document.getElementById("triageResult");
    const safeMinutes = Number(donation.remainingSafeMinutes || 0);
    const safeWindow = safeMinutes < 60
        ? `${safeMinutes} min`
        : `${Math.floor(safeMinutes / 60)}h ${safeMinutes % 60}m`;
    result.innerHTML = `
        <div class="result-heading"><span class="result-check">✓</span> Batch posted to FCFS queue (#${escapeHtml(donation.id)})</div>
        <div class="result-grid">
            <div class="result-item"><span>Safe window</span><strong>${escapeHtml(safeWindow)}</strong></div>
            <div class="result-item"><span>Nearest Ashrama</span><strong>${escapeHtml(donation.recommendedNgoDistanceKm != null ? `${donation.recommendedNgoDistanceKm} km` : "—")}</strong></div>
            <div class="result-item"><span>CO₂e potential</span><strong>${Number(donation.co2SavedKg || 0).toFixed(1)} kg</strong></div>
        </div>
        <p class="result-note">Nearest verified Ashrama: ${escapeHtml(donation.recommendedNgoName || "Pending match")}</p>`;
}

function openLogModal() {
    document.getElementById("logModalBackdrop").classList.remove("hidden");
    document.getElementById("donorPresetSelect")?.focus();
}

function closeLogModal() {
    if (state.loadingDonation) return;
    document.getElementById("logModalBackdrop").classList.add("hidden");
    const form = document.getElementById("logDonationForm");
    form.reset();
    form.querySelectorAll(".z-field, .z-field-grid-2, .location-details").forEach((el) => {
        el.hidden = false;
    });
    document.getElementById("servingsInput").value = 80;
    document.getElementById("preparedAgoInput").value = 60;
    document.getElementById("donorLatInput").value = 12.9614;
    document.getElementById("donorLonInput").value = 77.5142;
    document.getElementById("formError").hidden = true;
    document.getElementById("triageProgress").hidden = true;
    document.getElementById("triageResult").classList.add("hidden");
    document.getElementById("modalActions").classList.remove("hidden");
    document.getElementById("resultActions").classList.add("hidden");
}

async function handleClaim(donationId, ngoName) {
    if (!ngoName) {
        showToast("Choose a verified Ashrama before assigning.", "error");
        return;
    }
    try {
        const response = await fetch(`/api/v1/donations/${encodeURIComponent(donationId)}/claim`, {
            method: "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify({ ngoName }),
        });
        const donation = await readJsonResponse(response);
        showToast(`Donation #${donationId} assigned to ${ngoName}. Pickup PIN: ${donation.pickupOtp}`, "success");
        await loadAllData();
    } catch (error) {
        showToast(error.message, "error");
    }
}

function openPinModal(donation) {
    state.pinDonation = donation;
    document.getElementById("cancelPinBtn").onclick = null;
    document.getElementById("pinFoodSummary").textContent =
        `${donation.foodDescription} · ${Number(donation.quantityServings).toLocaleString()} servings · ${donation.claimedByNgo || "Verified Ashrama"}`;
    document.getElementById("pinError").hidden = true;
    document.getElementById("pinSuccess").classList.add("hidden");
    document.getElementById("verifyPinBtn").classList.remove("hidden");
    document.getElementById("verifyPinBtn").disabled = false;
    document.getElementById("verifyPinBtn").textContent = "Verify & Collect →";
    document.getElementById("cancelPinBtn").textContent = "Not yet";
    document.querySelectorAll(".pin-digit").forEach((input) => {
        input.value = "";
        input.disabled = false;
    });
    document.getElementById("pinModalBackdrop").classList.remove("hidden");
    document.querySelector(".pin-digit").focus();
}

function closePinModal() {
    document.getElementById("pinModalBackdrop").classList.add("hidden");
    document.getElementById("cancelPinBtn").onclick = null;
    state.pinDonation = null;
}

function bindPinInputs() {
    const inputs = Array.from(document.querySelectorAll(".pin-digit"));
    inputs.forEach((input, index) => {
        input.addEventListener("input", () => {
            input.value = input.value.replace(/\D/g, "").slice(-1);
            if (input.value && inputs[index + 1]) inputs[index + 1].focus();
            if (inputs.every((digit) => digit.value)) document.getElementById("pinError").hidden = true;
        });
        input.addEventListener("keydown", (event) => {
            if (event.key === "Backspace" && !input.value && inputs[index - 1]) {
                inputs[index - 1].focus();
                inputs[index - 1].value = "";
            }
        });
        input.addEventListener("paste", (event) => {
            const pasted = event.clipboardData.getData("text").replace(/\D/g, "").slice(0, 4);
            if (!pasted) return;
            event.preventDefault();
            pasted.split("").forEach((digit, i) => { inputs[i].value = digit; });
            inputs[Math.min(pasted.length, inputs.length - 1)].focus();
        });
    });
}

async function handleCollect(event) {
    event.preventDefault();
    if (!state.pinDonation) return;
    const otp = Array.from(document.querySelectorAll(".pin-digit")).map((input) => input.value).join("");
    const errorPanel = document.getElementById("pinError");
    if (!/^\d{4}$/.test(otp)) {
        errorPanel.textContent = "Enter all four digits of the pickup PIN.";
        errorPanel.hidden = false;
        return;
    }

    const submit = document.getElementById("verifyPinBtn");
    submit.disabled = true;
    submit.textContent = "Verifying…";
    errorPanel.hidden = true;

    try {
        const donationId = state.pinDonation.id;
        const response = await fetch(`/api/v1/donations/${encodeURIComponent(donationId)}/collect`, {
            method: "POST",
            headers: authHeaders({ "Content-Type": "application/json" }),
            body: JSON.stringify({ otp }),
        });
        const donation = await readJsonResponse(response);
        document.querySelectorAll(".pin-digit").forEach((input) => { input.disabled = true; });
        document.getElementById("pinSuccess").classList.remove("hidden");
        submit.classList.add("hidden");
        document.getElementById("cancelPinBtn").textContent = "Done";
        document.getElementById("cancelPinBtn").onclick = async () => {
            closePinModal();
            await loadAllData();
            showToast(`Donation #${donationId} collected · ${Number(donation.quantityServings).toLocaleString()} meals rescued.`, "success");
        };
    } catch (error) {
        errorPanel.textContent = error.message;
        errorPanel.hidden = false;
        document.querySelectorAll(".pin-digit").forEach((input) => { input.value = ""; });
        document.querySelector(".pin-digit").focus();
        submit.disabled = false;
        submit.textContent = "Verify & Collect →";
    }
}

function haversineKm(lat1, lon1, lat2, lon2) {
    const toRad = (deg) => (deg * Math.PI) / 180;
    const dLat = toRad(lat2 - lat1);
    const dLon = toRad(lon2 - lon1);
    const a = Math.sin(dLat / 2) ** 2
        + Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
    return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0, 1 - a)));
}

function updateCountdowns() {
    document.querySelectorAll(".safe-until-text").forEach((el) => {
        el.textContent = formatSafeUntil(el.dataset.expires);
    });
}

function getMinutesRemaining(expiresIso) {
    const ts = new Date(expiresIso).getTime();
    return Number.isFinite(ts) ? Math.max(0, Math.round((ts - Date.now()) / 60000)) : 0;
}

function formatSafeUntil(expiresIso) {
    const date = new Date(expiresIso);
    if (!Number.isFinite(date.getTime())) return "Time unavailable";
    const time = date.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
    const mins = getMinutesRemaining(expiresIso);
    if (mins <= 0) return `${time} · expired`;
    if (mins < 60) return `${time} · ${mins}m left`;
    return `${time} · ${Math.floor(mins / 60)}h ${mins % 60}m left`;
}

function formatEnum(value) {
    return String(value || "").replace(/_/g, " ").toLowerCase().replace(/\b\w/g, (l) => l.toUpperCase());
}

function showToast(message, type = "info") {
    const container = document.getElementById("toastContainer");
    const toast = document.createElement("div");
    toast.className = `toast ${type}`;
    toast.textContent = message;
    container.appendChild(toast);
    window.setTimeout(() => toast.remove(), 4500);
}

function escapeHtml(value) {
    return String(value ?? "")
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}
