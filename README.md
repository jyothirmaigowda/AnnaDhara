# AnnaDhara (अन्नधारा — Continuous Nourishment Flow)

**AnnaDhara** is a full-stack surplus food rescue platform connecting restaurants, campus messes, banquet halls, and event organizers in **West Bengaluru** with verified recipient NGOs using:

1. **Python FastAPI Microservice (`ai-service/`, port `8000`)** — Spoilage triage engine computing remaining safe shelf life, urgency score (`0–100`), urgency level (`CRITICAL`, `HIGH`, `STANDARD`), ISO expiry timestamps, $\text{CO}_2\text{e}$ savings (`0.45 kg food/meal × 2.5 kg CO2e/kg`), and top-3 Haversine distance + capacity-fit NGO recommendations.
2. **Java 21 + Spring Boot + MySQL Core (`backend/`, port `8080`)** — Transactional donation lifecycle (`AVAILABLE → CLAIMED → COLLECTED`), pessimistic claim locking, 4-digit pickup PIN verification, automatic West Bengaluru seed dataset, and deterministic Java fallback if the Python service is offline.
3. **Interactive Web UI (`http://localhost:8080`)** — Branded header with `AD` monogram, live Total Meals Rescued & Total CO₂ Prevented counters, AI engine status pill, urgency-sorted donation queue, PIN handover verification, `+ Log Surplus Food` modal, and live West Bengaluru Leaflet map.

---

## Project Structure
```text
AnnaDhara/
├── ai-service/
│   ├── main.py              # FastAPI spoilage & Haversine NGO ranking service
│   ├── test_main.py         # Pytest unit tests
│   └── requirements.txt     # Python dependencies
├── backend/
│   ├── pom.xml              # Maven project (Java 21, Spring Boot 3.4.1, MySQL, H2)
│   └── src/
│       ├── main/
│       │   ├── java/com/annadhara/
│       │   │   ├── AnnadharaApplication.java
│       │   │   ├── controller/   # REST APIs & exception handling
│       │   │   ├── dto/          # Request/response contracts
│       │   │   ├── model/        # JPA entities & enums
│       │   │   ├── repository/   # Spring Data JPA + pessimistic claim lock
│       │   │   └── service/      # TriageClientService (with fallback), DonationService, DataSeeder
│       │   └── resources/
│       │       ├── application.properties      # MySQL annadhara_db config
│       │       ├── application-h2.properties   # Optional H2 in-memory demo profile
│       │       └── static/                     # Web UI (index.html, styles.css, app.js)
│       └── test/
│           ├── java/com/annadhara/DonationWorkflowIntegrationTest.java
│           └── resources/application.properties
└── README.md
```

---

## Prerequisites

- **Java 21** (JDK 21+)
- **Apache Maven 3.9+**
- **MySQL 8.0+** running on `localhost:3306` (database `annadhara_db` is auto-created via `createDatabaseIfNotExist=true`)
- **Python 3.10+** with `pip`

---

## Setup & Startup Instructions

### 1. Start the Python FastAPI Microservice (Port `8000`)

```powershell
cd ai-service
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
```

Optional: run the Python unit tests:

```powershell
pytest -v
```

Verify health: `http://localhost:8000/health`

---

### 2. Configure MySQL & Start the Java Spring Boot Backend (Port `8080`)

Ensure MySQL is running on `localhost:3306`. Default credentials in `backend/src/main/resources/application.properties` are `root` / `root` (override via environment variables if your local MySQL uses different credentials):

```powershell
$env:DB_USERNAME="root"
$env:DB_PASSWORD="your_mysql_password"

cd backend
mvn spring-boot:run
```

> **Quick Demo Without Local MySQL:** You can also run with the bundled in-memory H2 profile:
> ```powershell
> mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
> ```

Optional: run Spring Boot integration tests:

```powershell
cd backend
mvn test
```

---

### 3. Open the Web UI

Open your browser to:

**`http://localhost:8080`**

On first startup against an empty database, `DataSeeder` automatically populates:
- **Verified NGOs:** Karnataka Mahila & Children Welfare Trust (Nagarbhavi), Ramakrishna Sharadha Shakthi Kendra (Annapurneshwari Nagar), Punarjanma Ashraya Dhama (Anjana Nagar), Vijayanagar Annapoorna Community Kitchen (Vijayanagar)
- **Verified Donors:** EWIT Campus Central Mess, Kalyana Mantapa Banquet Hall, Crust & Crumb Artisan Bakery, Nagarbhavi Darshini Tiffins, Annapurneshwari Spice Kitchen
- **Sample Batches:** Across `AVAILABLE`, `CLAIMED` (ready for 4-digit PIN verification), and `COLLECTED` states.

---

## API Reference

### Python FastAPI (`http://localhost:8000`)
- `GET /health` — Service health check
- `POST /api/v1/analyze-donation` — Computes remaining safe minutes, urgency score (`0–100`), urgency level (`CRITICAL` | `HIGH` | `STANDARD`), `expires_at_iso`, `co2_saved_kg`, and top 3 `recommended_ngos` ranked by capacity fit and Haversine distance.

### Java Spring Boot (`http://localhost:8080`)
- `GET /api/v1/donations` — Lists all batches ordered by `urgencyScore` desc, then `id` desc
- `GET /api/v1/organizations?role=DONOR|NGO` — Lists verified donors or NGOs
- `POST /api/v1/donations` — Creates a batch enriched by Python AI triage (with deterministic Java fallback if Python is offline)
- `POST /api/v1/donations/{id}/claim` — Body: `{"ngoName": "..."}` — Pessimistic lock `AVAILABLE → CLAIMED`, assigns 4-digit `pickupOtp`
- `POST /api/v1/donations/{id}/collect` — Body: `{"otp": "1234"}` — Verifies 4-digit PIN and transitions `CLAIMED → COLLECTED`
- `GET /api/v1/stats` — Live rescue totals (`totalMealsRescued`, `totalCo2PreventedKg`, batch counts, `aiServiceOnline`)
