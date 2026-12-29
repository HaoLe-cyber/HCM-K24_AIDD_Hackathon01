# Implementation & Verification Plan — CateringBox (Exam 05)

## Step 0 — Baseline Repository (Commit 1)
- Initialize Git repository at `starter-kit/` on branch `main`.
- Confirm `.env` and build directories are ignored via `.gitignore`.
- Commit the unmodified starter-kit.
- **Verify:** `git status --short` is clean; `git ls-files` contains no `.env`, `build/`, `.gradle/`, `node_modules/`, or `dist/`.

## Step 1 — Preparation Documents (Commit 2)
- Create `AGENTS.md`, `docs/SPEC.md` (including edge cases, out-of-scope, and the Section 4.3 self-decided cutoff rule), and `docs/PLAN.md`.
- **Verify:** Review all three files against exam rubric Sections 4.3 and 4.5 before coding begins.

## Step 2 — Section 4.1: Capacity Check, Date Filter & Confirm Order (Commit 3)
- **Backend files:**
  - `application.properties`: disable `accept-float-as-int`
  - `GlobalExceptionHandler.java`: handle `MethodArgumentTypeMismatchException` and `MissingServletRequestParameterException` as `400`
  - `MealOrderRepository.java`: add query methods for `deliveryDate`, `status`, combined `deliveryDate + status`, and `holdingStatuses`
  - `MealOrderService.java`: implement `calculateRemainingBoxes` (non-mutating), enforce capacity in `createOrder`, combine `status` + `date` filters in `listOrders`, add `confirmOrder`
  - `MealOrderController.java`: add `date` query param on `GET /api/orders` and `POST /api/orders/{id}/confirm`
- **Frontend files:**
  - `src/api/ordersApi.js`: add `date` filter param and `confirmOrder`
  - `src/App.jsx`, `src/styles.css`: add delivery date filter, clear button, and "Xác nhận" action button
- **Verify:**
  - JDK 17 `.\gradlew.bat compileJava` succeeds.
  - `npm run build` in `frontend/` succeeds.
  - `git diff --stat` scoped strictly to Step 2 files.

## Step 3 — Section 4.2: Quantity Increase & MySQL History (Commit 4)
- **Backend files:**
  - `QuantityIncreaseHistory.java` (new JPA entity for table `quantity_increase_histories`)
  - `QuantityIncreaseHistoryRepository.java` (new repository)
  - `IncreaseQuantityRequest.java` (new DTO)
  - `MealOrderService.java`: add `calculateIncreaseFee` (exact integer math), `increaseQuantity` (`@Transactional`, including the `TODAY + 1` kitchen cutoff rule), and `getQuantityHistory`
  - `MealOrderController.java`: add `POST /api/orders/{id}/quantity` and `GET /api/orders/{id}/history`
- **Frontend files:**
  - `src/api/ordersApi.js`: add `increaseOrderQuantity` and `fetchOrderHistory`
  - `src/App.jsx`, `src/styles.css`: display `modifyCount`, add "Tăng suất" inline panel and "Lịch sử" panel reading from MySQL
- **Verify:**
  - JDK 17 `.\gradlew.bat compileJava` succeeds.
  - `npm run build` in `frontend/` succeeds.
  - `git diff --stat` scoped strictly to Step 3 files.

## Step 4 — Section 4.3: Delivery Billing, Daily Report & Unit Tests (Commit 5)
- **Backend files:**
  - `DeliverOrderRequest.java` (new DTO)
  - `DailyReportResponse.java` (new DTO)
  - `MealOrderService.java`: add `calculateServiceFee`, `calculateVatAmount`, `calculateFillRatePercent` (exact integer math), `deliverOrder`, and `getDailyReport`
  - `MealOrderController.java`: add `POST /api/orders/{id}/deliver`
  - `ReportController.java` (new controller): add `GET /api/reports/daily?date=...`
  - `src/test/java/com/cateringbox/service/MealOrderServiceTest.java` (new JUnit 5 suite covering 4.1–4.3, boundary rounding, cap `150,000`, late `29/30` min, cutoff `TODAY + 1`, non-mutating `dailyLimit`)
- **Frontend files:**
  - `src/api/ordersApi.js`: add `deliverOrder` and `fetchDailyReport`
  - `src/App.jsx`, `src/styles.css`: display total billing columns, add "Giao đơn" inline panel with `lateMinutes`, add Daily Report card
- **Verify:**
  - JDK 17 `.\gradlew.bat test` passes 100%.
  - `npm run build` in `frontend/` succeeds.

## Step 5 — Live Integration Verification (MySQL + API + Browser UI)
- Load unmodified `database/init.sql` into MySQL `cateringbox_db`.
- Start Spring Boot backend via `.\gradlew.bat bootRun` (JDK 17) and confirm `GET /api/health` returns `"today":"2026-12-16"`.
- Run real `curl.exe` test cases for Sections 4.1, 4.2, and 4.3 (success + error cases) and capture raw outputs for `submission.md`.
- Reset `init.sql`, restart backend, start Vite frontend (`npm run dev`), and verify full end-to-end UI workflows in Chrome including page reload persistence for history and zero console errors.
- Stop background processes cleanly.

## Step 6 — Code Review (`sample-agent.diff`), `submission.md` & GitHub Push (Commit 6+)
- Document the 3 business-rule bugs in `sample-agent.diff` in Section 5 of `submission.md` (with code excerpt, real consequence/example, and exact fix).
- Record real verification outputs in Sections 2–4 and exact `git log --oneline`, `git diff --stat <initial> HEAD`, `git status`, and `npm run build` output in Section 6.
- Confirm `sample-agent.diff` and `database/init.sql` are untouched, `.env` and build folders are untracked, and `git status` is clean.
- Create public GitHub repo `HCM-K24_AIDD_Hackathon01` and push `main`.
