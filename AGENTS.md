# Project Rules for AI Agents (CateringBox)

## 1. Tech Stack & Runtime Environment
- **Backend:** Java 17, Spring Boot 3.3.5, Spring Data JPA, MySQL 8 (`cateringbox_db`), port `8080`.
  - Build/run via Gradle wrapper in `cateringbox-order/backend/` (`.\gradlew.bat` on Windows, `./gradlew` on macOS).
  - On Windows where default `java` may not be JDK 17, set `JAVA_HOME="C:\Program Files\Java\jdk-17"` and prepend `$env:JAVA_HOME\bin` to `PATH` before invoking `.\gradlew.bat`.
- **Frontend:** React 18, Vite 5, plain CSS (no extra UI/chart/state libraries), port `5173`.
  - Vite proxies `/api` requests to `http://localhost:8080`.
- **System date:** `TODAY` is configured via `CATERINGBOX_TODAY` in `cateringbox-order/.env` (`2026-12-16`).

## 2. Immutable Files & Repository Safety
- **DO NOT MODIFY:**
  - `sample-agent.diff`
  - `cateringbox-order/database/init.sql`
  - `CATERINGBOX_TODAY=2026-12-16` in `cateringbox-order/.env` and `.env.example`
- **NEVER COMMIT:**
  - `cateringbox-order/.env` (or any `.env` file containing secrets)
  - `backend/build/`, `backend/.gradle/`
  - `frontend/node_modules/`, `frontend/dist/`
- Before every commit, check `git status --short` and `git diff --cached --name-only`.

## 3. Code & Architecture Conventions
- **Language:** All new files, classes, methods, fields, API paths, JSON properties, database tables, and columns must use clear, meaningful **English** names.
- **Package layout (Backend):** Follow the existing Spring Boot package structure under `com.cateringbox`:
  - `controller/` — REST controllers (thin layer, HTTP mapping only)
  - `service/` — business logic and `@Transactional` boundaries
  - `repository/` — Spring Data JPA repositories
  - `model/` — JPA entities and enums
  - `dto/` — request/response DTOs
  - `exception/` — `ApiException` and `GlobalExceptionHandler`
- **Database schema evolution:** Do NOT edit `database/init.sql`. Define any new table (e.g., `quantity_increase_histories`) as a JPA entity so Hibernate `spring.jpa.hibernate.ddl-auto=update` creates it automatically after `init.sql` resets the DB.
- **Entity immutability during queries:** Never mutate managed JPA entity fields (such as `menuItem.setDailyLimit(...)`) just to compute temporary values like remaining boxes.
- **No hardcoded sample data:** Business logic must never depend on hardcoded IDs, menu names, company names, dates, or sample amounts from `init.sql`. Grading runs against a different dataset with the same schema.

## 4. API & Data Integrity Contract
- **Error response format:** Every error must return JSON `{ "error": "<message>" }` with the proper HTTP status:
  - `400 Bad Request`: missing, malformed, or out-of-range input (invalid date format/calendar date, non-integer/float numeric fields, invalid status filter, `quantity < 5`, `newQuantity <= currentQuantity`, `addedQuantity > 30`, `lateMinutes < 0`).
  - `404 Not Found`: referenced menu item or order ID does not exist.
  - `409 Conflict`: business rule or state-transition violation (insufficient remaining daily boxes, invalid status transition, past delivery date on confirm, delivery date on/before cutoff for quantity increase, exceeding max 2 increases, delivering non-`CONFIRMED` or non-`TODAY` order).
- **Strict integer deserialization:** Configure `spring.jackson.deserialization.accept-float-as-int=false` so decimal values like `10.5` for integer fields return `400`.
- **Monetary precision (VND):** All money values are exact integers (`int`/`long`). Never use floating-point (`double`/`float`) arithmetic for rounding fees, VAT, or fill rates; use exact integer arithmetic with explicit rounding rules documented in `docs/SPEC.md`.
- **Frontend:** Keep UI changes minimal inside `frontend/src/` using the existing CSS design system. Do not install extra npm packages. All UI actions must persist to MySQL and survive a full page reload with zero red console errors.

## 5. Verification Gate Before Every Commit
Every feature step must pass these checks before committing:
1. Backend compiles and passes all unit tests: `.\gradlew.bat test` (with JDK 17) passes with 0 failures.
2. Frontend production build succeeds: `npm run build` in `cateringbox-order/frontend/` exits `0` with no errors.
3. Scope check: `git diff --stat` confirms only files required for the current task were modified.
4. Integration check (final gate): run against a freshly loaded `init.sql` MySQL database, verify live `curl.exe` calls and React UI flows in a browser, and record **only real captured outputs** in `submission.md`.
