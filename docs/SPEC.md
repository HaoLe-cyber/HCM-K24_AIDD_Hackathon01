# CateringBox Order Management — Specification (Exam 05)

## 1. Domain Baseline Rules
- **System date (`TODAY`):** Read from `CATERINGBOX_TODAY` in `cateringbox-order/.env` (`2026-12-16`). Do not change this value.
- **Holding statuses:** Orders in `PENDING`, `CONFIRMED`, or `DELIVERED` reserve boxes against a menu item's `dailyLimit` for their `deliveryDate`. Orders in `CANCELLED` do **not** reserve boxes.
- **Remaining boxes:** For a given `(menuItemId, deliveryDate)`:
  $$\text{remainingBoxes} = \max\Big(0,\; \text{dailyLimit} - \sum_{\text{status} \in \{\text{PENDING},\,\text{CONFIRMED},\,\text{DELIVERED}\}} \text{quantity}\Big)$$
  Never mutate `menuItem.dailyLimit` when computing this value.
- **Kitchen cutoff:** The kitchen locks quantities for delivery date `D` at 15:00 on day `D - 1`. Because the system stores dates only (no times), any order with `deliveryDate == TODAY + 1` is treated as **past kitchen cutoff**. Cutoff only affects quantity increases (see Section 5); creating and confirming orders follow Section 2.
- **Currency & rounding:** All VND amounts are exact integers (`int`/`long`).
- **Errors:** Always `{ "error": "..." }` with HTTP `400`, `404`, or `409`.
- **Non-integer JSON numbers:** `spring.jackson.deserialization.accept-float-as-int=false` rejects floats (e.g., `12.5`) with `400`.

---

## 2. Section 4.1 — Create Order Capacity Fix, Date Filter & Confirm Order

### 2.1 `POST /api/orders` (Fix daily capacity bug)
Existing validations preserved:
- `companyName` blank/missing → `400`
- `menuItemId` missing → `400`; menu item not found → `404`
- `deliveryDate` missing/invalid format/invalid calendar date → `400`
- `deliveryDate <= TODAY` → `400`
- `quantity` missing / `< 5` / non-integer → `400`

**New capacity check:**
- If `quantity > remainingBoxes(menuItem, deliveryDate)` → `409 Conflict`
- If `quantity == remainingBoxes(menuItem, deliveryDate)` → allowed (`201 Created`)
- `CANCELLED` orders do not consume remaining boxes.
- Saves `unitPrice = menuItem.unitPrice`, `baseAmount = quantity * unitPrice`, `status = PENDING`.

### 2.2 `GET /api/orders?status=<STATUS>&date=<YYYY-MM-DD>`
- Both `status` and `date` are optional and can be used alone or **together**.
- Always sorted ascending by `id`.
- Invalid `status` value → `400`.
- Invalid `date` format or calendar date (e.g., `2026-13-01`, `2026-02-30`, `18-12-2026`) → `400`.
- Example: `date=2026-12-18` returns `#5, #6, #7, #8`; `date=2026-12-18&status=PENDING` returns `#5, #7`.

### 2.3 `POST /api/orders/{id}/confirm`
- Order not found → `404`.
- Status != `PENDING` (`CONFIRMED`, `DELIVERED`, `CANCELLED`) → `409`.
- `deliveryDate < TODAY` → `409`.
- `deliveryDate == TODAY` → **allowed** (`200 OK`).
- Transitions `status` to `CONFIRMED`, saves, returns `{ "order": <MealOrder> }`.

**Edge cases:**
- Non-numeric `{id}` → `400`.
- Confirming the same order twice → second call returns `409`.
- Confirming an order on `TODAY` (e.g., `#2` on `2026-12-16`) succeeds.

---

## 3. Section 4.2 — Quantity Increase with Tiered Fee & MySQL History

### 3.1 New MySQL Table: `quantity_increase_histories`
Created automatically via JPA entity `QuantityIncreaseHistory` (`ddl-auto=update`), leaving `database/init.sql` untouched:

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | History entry ID |
| `order_id` | `BIGINT` | `NOT NULL` | Target order ID (`meal_orders.id`) |
| `old_quantity` | `INT` | `NOT NULL` | Quantity before increase |
| `new_quantity` | `INT` | `NOT NULL` | Quantity after increase |
| `added_quantity` | `INT` | `NOT NULL` | `new_quantity - old_quantity` |
| `fee` | `INT` | `NOT NULL` | Fee charged for this increase (VND) |
| `changed_date` | `DATE` | `NOT NULL` | System date (`TODAY`) when applied |

### 3.2 `POST /api/orders/{id}/quantity`
Request body: `{ "newQuantity": <integer> }`

Validation order & HTTP codes:
1. `newQuantity` missing / `null` / non-integer (e.g., float/string) → `400`.
2. Order not found → `404`.
3. Status not in `{PENDING, CONFIRMED}` (`DELIVERED` or `CANCELLED`) → `409`.
4. `newQuantity <= currentQuantity` → `400`.
5. `addedQuantity = newQuantity - currentQuantity`; if `addedQuantity > 30` → `400`.
6. `deliveryDate <= TODAY` → `409`.
7. **Kitchen cutoff rule (see Section 5):** `deliveryDate == TODAY + 1` → `409`.
8. `modifyCount >= 2` → `409`.
9. `addedQuantity > remainingBoxes(menuItem, deliveryDate)` → `409` (order remains unchanged; `addedQuantity == remainingBoxes` is allowed).

**Tiered fee (calculated per request using the order's frozen `unitPrice`):**
- Added boxes `1..10`: `100%` of `unitPrice`.
- Added boxes `11+`: `90%` of `unitPrice` (rounded half-up to integer VND).
- Exact integer formula:
  ```text
  fullPriceBoxes  = min(addedQuantity, 10)
  discountedBoxes = max(addedQuantity - 10, 0)
  fee = fullPriceBoxes * unitPrice + ((discountedBoxes * unitPrice * 90 + 50) / 100)
  ```
- Example: adding `15` boxes at `45,000`: `10 * 45,000 + 5 * 40,500 = 652,500`.

**Atomic update (`@Transactional`):**
- `order.quantity = newQuantity`
- `order.modifyCount = order.modifyCount + 1`
- `order.addedAmount = order.addedAmount + fee`
- Insert row into `quantity_increase_histories` with `changedDate = TODAY`.
- Response `200 OK`: `{ "order": <MealOrder>, "fee": <int>, "history": [<QuantityIncreaseHistory>, ...] }` (ordered by `id ASC`).

### 3.3 `GET /api/orders/{id}/history`
- Order not found → `404`.
- Returns `200 OK`: `{ "order": <MealOrder>, "history": [<QuantityIncreaseHistory>, ...] }` ordered by `id ASC`.
- Persists across backend restart and frontend page reload.

**Edge cases:**
- Adding exactly `30` boxes → allowed (if within remaining daily limit). Adding `31` → `400`.
- Adding equal to remaining capacity (e.g., `#5` on `2026-12-18`: 60 limit − 55 used = 5 left; adding 5 → `200`). Adding 6 → `409` with order untouched.
- `CANCELLED` order does not block capacity for another order on the same item/date.
- Order `#9` already has `modifyCount = 2` → attempting increase returns `409`.
- `menuItem.dailyLimit` is never modified in memory or in the database.

---

## 4. Section 4.3 — Order Delivery, Billing & Daily Report

### 4.1 `POST /api/orders/{id}/deliver`
Optional request body: `{ "lateMinutes": <integer >= 0> }` (if body or field omitted/null → `0`).

Validations:
- `lateMinutes < 0` or non-integer/float → `400`.
- Order not found → `404`.
- Status != `CONFIRMED` → `409`.
- `deliveryDate != TODAY` (either past or future) → `409`.

**Billing calculation (exact integer math, VND):**
- `subtotal = baseAmount + addedAmount`
- **Service fee:** `5%` of `subtotal`, **rounded UP to nearest 1,000**, **capped at 150,000**. If `lateMinutes >= 30`, service fee is `0` (`lateMinutes == 29` is still charged).
  ```text
  serviceFee = (lateMinutes >= 30) ? 0 : min(150_000, ((subtotal * 5 + 99_999) / 100_000) * 1_000)
  ```
- **VAT:** `8%` of `(subtotal + serviceFee)`, **rounded to nearest 1,000** (`>= 500` rounds UP, `< 500` rounds DOWN).
  ```text
  vatAmount = (((subtotal + serviceFee) * 8 + 50_000) / 100_000) * 1_000
  ```
- **Total:** `totalAmount = subtotal + serviceFee + vatAmount`.

Reference checks:
- `subtotal = 1,350,000`, `late = 0`: 5% = `67,500` → `68,000`; VAT = 8% × `1,418,000` = `113,440` → `113,000`; total = `1,531,000`.
- `subtotal = 1,224,000`, `late = 0`: 5% = `61,200` → `62,000` (ceiling, NOT 61,000).
- `subtotal = 3,200,000`, `late = 0`: 5% = `160,000` → `150,000` (cap).
- `late = 29`: fee still charged; `late = 30`: fee = `0`.

Updates:
- Sets `lateMinutes`, `serviceFee`, `vatAmount`, `totalAmount`, `status = DELIVERED`, `deliveredDate = TODAY`.
- Returns `200 OK`: `{ "order": <MealOrder> }`.
- After `DELIVERED`, calling confirm, increase quantity, or deliver again returns `409`.

### 4.2 `GET /api/reports/daily?date=<YYYY-MM-DD>`
- Missing or invalid `date` → `400`.
- Aggregates orders with `status == DELIVERED` AND `deliveryDate == date`:
  - `date`: requested `YYYY-MM-DD`
  - `deliveredOrderCount`: count of matching orders
  - `deliveredQuantity`: sum of `quantity`
  - `totalDailyLimit`: sum of `dailyLimit` across all menu items in `menu_items`
  - `fillRatePercent`: `deliveredQuantity * 100 / totalDailyLimit`, rounded half-up to integer (`0.5` rounds UP). `0` if `totalDailyLimit <= 0`.
    ```text
    fillRatePercent = (deliveredQuantity * 200 + totalDailyLimit) / (2 * totalDailyLimit)
    ```
  - `totalRevenue`: sum of `totalAmount`
- Reference checks:
  - `2026-12-15` in `init.sql`: 4 orders, 100 boxes, `totalDailyLimit = 250` → `fillRatePercent = 40`, `totalRevenue = 5,338,000`.
  - Hypothetical `90 / 240`: `37.5%` → `38`.
  - Date with no delivered orders: counts/quantity/fillRate/revenue all `0`, `totalDailyLimit` still equals sum of menu item limits.

---

## 5. Quy tắc tự quyết (Mục 4.3) — Tăng suất cho đơn giao ngày mai sau giờ chốt bếp

- **Câu hỏi:** Hệ thống có cho phép tăng số suất đối với đơn có ngày giao là ngày mai (`deliveryDate == TODAY + 1`, tức đã qua giờ chốt bếp 15:00 ngày trước đó) hay không?
- **Quyết định:** **Chặn tăng suất hoàn toàn (trả về HTTP `409 Conflict`)** khi `deliveryDate <= TODAY + 1`. Chỉ cho phép tăng suất khi `deliveryDate >= TODAY + 2` (từ ngày kia trở đi).
- **Lý do:** Bếp ăn công nghiệp đã chốt số lượng nguyên liệu cho ngày giao `D` lúc `15:00` ngày `D - 1`. Vì hệ thống chỉ lưu ngày (không lưu giờ), mọi đơn có `deliveryDate == TODAY + 1` đều được coi là đã qua giờ chốt bếp. Chặn tăng suất sau giờ chốt giúp tránh thiếu hụt nguyên liệu đột xuất, giảm rủi ro giao trễ hàng loạt và đảm bảo quy tắc vận hành đơn giản, nhất quán. (Việc tạo đơn mới và xác nhận đơn vẫn tuân thủ mục 4.1 theo đúng đề bài.)
- **Ca kiểm (Test Case):**
  - **Đầu vào:** Đơn `#3` (`Cong ty Sao Viet`, món `3` — Bún bò Huế, `deliveryDate = 2026-12-17 = TODAY + 1`, `quantity = 25`, `CONFIRMED`, còn `15` suất trống). Gọi `POST /api/orders/3/quantity` với body `{ "newQuantity": 30 }`.
  - **Kỳ vọng:** HTTP `409 Conflict` kèm `{ "error": "Cannot increase quantity past kitchen cutoff (delivery date must be at least 2 days from today)" }`; đơn `#3` giữ nguyên `quantity = 25`, `modifyCount = 0`, `addedAmount = 0`, và `GET /api/orders/3/history` trả mảng `history` rỗng `[]`.

---

## 6. Phạm vi không làm (Out of Scope)
- Không xây dựng đăng nhập, phân quyền hay quản lý tài khoản người dùng.
- Không thêm API huỷ đơn (`CANCELLED`), xoá đơn hoặc giảm số suất.
- Không làm CRUD thực đơn (`menu_items`).
- Không chỉnh sửa `cateringbox-order/database/init.sql`, `sample-agent.diff`, hoặc `CATERINGBOX_TODAY=2026-12-16`.
- Không cài đặt thêm thư viện UI/CSS/icon/state management cho Frontend (chỉ dùng React 18 + CSS sẵn có).
- Không thay đổi các đường dẫn hoặc hành vi nền sẵn có (`GET /api/health`, `GET /api/menu-items`, lọc theo `status`, chặn tạo đơn dưới `5` suất).
