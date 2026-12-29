# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 05
- **Họ và tên:** Lê Hữu Nhật Hào
- **Lớp:** HCM-K24
- **Link repository GitHub:** https://github.com/HaoLe-cyber/HCM-K24_AIDD_Hackathon01
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** Java 17 (JDK 17 toolchain), Node.js v22.18.0

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp tăng suất sau giờ chốt bếp (mục 4.3):

```text
- Quy ước dự án cho agent: AGENTS.md
  (Stack, quy ước đặt tên tiếng Anh, tệp bất biến không được sửa/commit, chuẩn lỗi 400/404/409,
  tính tiền số nguyên VND chính xác, cổng kiểm chứng trước mỗi commit.)
- Tài liệu đặc tả nghiệp vụ: docs/SPEC.md
  (Đầy đủ API contract, schema bảng quantity_increase_histories, toàn bộ trường hợp biên,
  Mục 6: Phạm vi không làm.)
- Quy tắc tự quyết về tăng suất sau giờ chốt bếp (mục 4.3):
  Tệp docs/SPEC.md — Mục 5: "Quy tắc tự quyết (Mục 4.3) — Tăng suất cho đơn giao ngày mai sau giờ chốt bếp"
  Quyết định: Chặn tăng suất hoàn toàn (HTTP 409 Conflict) khi deliveryDate <= TODAY + 1
  (chỉ cho tăng khi deliveryDate >= TODAY + 2). Có ghi rõ câu hỏi, quyết định, lý do và ca kiểm (đơn #3).
- Kế hoạch triển khai từng bước: docs/PLAN.md
  (Chia từ bước 0 đến bước 6, liệt kê rõ tệp sửa, lệnh kiểm chứng và tiêu chí hoàn thành từng bước.)
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Sửa lỗi tạo đơn, lọc theo ngày giao, xác nhận đơn)

Chạy trên CSDL `cateringbox_db` vừa nạp lại từ `cateringbox-order/database/init.sql` gốc (`TODAY = 2026-12-16`), Backend chạy bằng `.\gradlew.bat bootRun` (JDK 17). Toàn bộ request JSON được gửi bằng `curl.exe` qua script kiểm thử `verify_api.ps1` (dùng `--data-binary` tránh lỗi tách dấu ngoặc của PowerShell).

```shell
# Health check
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET http://localhost:8080/api/health

# 1. Tạo đơn vượt số suất còn lại (món 4 có 30/ngày, #4 giữ 25, còn 5; đặt 10) -> 409
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d '{"menuItemId":4,"companyName":"Cong ty Vuot Suat","deliveryDate":"2026-12-19","quantity":10}'

# 2. Tạo đơn bằng đúng số suất còn lại (5 suất) -> 201
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d '{"menuItemId":4,"companyName":"Cong ty Du Suat","deliveryDate":"2026-12-19","quantity":5}'

# 3. Chức năng có sẵn: tạo đơn dưới 5 suất -> 400
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" -d '{"menuItemId":1,"companyName":"Cong ty It Suat","deliveryDate":"2026-12-25","quantity":4}'

# 4. Lọc theo ngày giao 2026-12-18 -> trả #5, #6, #7, #8
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/orders?date=2026-12-18"

# 5. Lọc kết hợp ngày 2026-12-18 + status=PENDING -> trả #5, #7
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/orders?date=2026-12-18&status=PENDING"

# 6. Lọc ngày sai (2026-13-01) -> 400
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/orders?date=2026-13-01"

# 7. Xác nhận đơn #2 (PENDING, giao đúng TODAY = 2026-12-16) -> 200 CONFIRMED
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/2/confirm

# 8. Xác nhận đơn #1 (đã CONFIRMED) -> 409; đơn #11 (đã DELIVERED) -> 409
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/1/confirm
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/11/confirm

# 9. Xác nhận đơn không tồn tại #999 -> 404
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/999/confirm
```

```text
=== HEALTH ===
{"today":"2026-12-16","ok":true}
HTTP_STATUS:200

=== 4.1_CREATE_OVER_LIMIT_409 ===
{"error":"Requested quantity exceeds remaining daily limit for this menu item"}
HTTP_STATUS:409

=== 4.1_CREATE_EXACT_LIMIT_201 ===
{"order":{"id":23,"menuItem":{"id":4,"name":"Com chay thap cam","unitPrice":40000,"dailyLimit":30},"companyName":"Cong ty Du Suat","deliveryDate":"2026-12-19","quantity":5,"unitPrice":40000,"baseAmount":200000,"status":"PENDING","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null}}
HTTP_STATUS:201

=== 4.1_CREATE_UNDER_MIN_400 ===
{"error":"quantity must be a whole number >= 5"}
HTTP_STATUS:400

=== 4.1_FILTER_DATE_2026_12_18 ===
{"orders":[{"id":5,"menuItem":{"id":1,"name":"Com ga xoi mo","unitPrice":45000,"dailyLimit":60},"companyName":"Cong ty Tan Tien","deliveryDate":"2026-12-18","quantity":40,"unitPrice":45000,"baseAmount":1800000,"status":"PENDING","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null},{"id":6,"menuItem":{"id":1,"name":"Com ga xoi mo","unitPrice":45000,"dailyLimit":60},"companyName":"Cong ty Dai Duong","deliveryDate":"2026-12-18","quantity":15,"unitPrice":45000,"baseAmount":675000,"status":"CONFIRMED","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null},{"id":7,"menuItem":{"id":5,"name":"Mi Quang tom thit","unitPrice":48000,"dailyLimit":40},"companyName":"Cong ty Nam Son","deliveryDate":"2026-12-18","quantity":20,"unitPrice":48000,"baseAmount":960000,"status":"PENDING","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null},{"id":8,"menuItem":{"id":2,"name":"Com suon nuong","unitPrice":50000,"dailyLimit":50},"companyName":"Cong ty Bac Ha","deliveryDate":"2026-12-18","quantity":12,"unitPrice":50000,"baseAmount":600000,"status":"CANCELLED","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null}]}
HTTP_STATUS:200

=== 4.1_FILTER_DATE_AND_STATUS ===
{"orders":[{"id":5,"menuItem":{"id":1,"name":"Com ga xoi mo","unitPrice":45000,"dailyLimit":60},"companyName":"Cong ty Tan Tien","deliveryDate":"2026-12-18","quantity":40,"unitPrice":45000,"baseAmount":1800000,"status":"PENDING","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null},{"id":7,"menuItem":{"id":5,"name":"Mi Quang tom thit","unitPrice":48000,"dailyLimit":40},"companyName":"Cong ty Nam Son","deliveryDate":"2026-12-18","quantity":20,"unitPrice":48000,"baseAmount":960000,"status":"PENDING","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null}]}
HTTP_STATUS:200

=== 4.1_FILTER_INVALID_DATE_400 ===
{"error":"date is not a valid calendar date"}
HTTP_STATUS:400

=== 4.1_CONFIRM_ORDER_2_TODAY_200 ===
{"order":{"id":2,"menuItem":{"id":2,"name":"Com suon nuong","unitPrice":50000,"dailyLimit":50},"companyName":"Cong ty Minh Long","deliveryDate":"2026-12-16","quantity":20,"unitPrice":50000,"baseAmount":1000000,"status":"CONFIRMED","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null}}
HTTP_STATUS:200

=== 4.1_CONFIRM_ORDER_1_ALREADY_409 ===
{"error":"Only PENDING orders can be confirmed"}
HTTP_STATUS:409

=== 4.1_CONFIRM_ORDER_11_DELIVERED_409 ===
{"error":"Only PENDING orders can be confirmed"}
HTTP_STATUS:409

=== 4.1_CONFIRM_ORDER_999_404 ===
{"error":"Order not found"}
HTTP_STATUS:404
```

*Ghi chú minh bạch:* Trong `init.sql` gốc không có đơn `PENDING` nào có ngày giao `< 2026-12-16` (các đơn quá khứ đều là `DELIVERED` hoặc `CANCELLED`). Trường hợp đơn `PENDING` có `deliveryDate < TODAY` trả `409 Conflict` đã được kiểm chứng bằng unit test JUnit 5 `MealOrderServiceTest.confirmOrder_allowsToday_rejectsPastNonPendingAndMissing` (`PASSED`).

---

## 3. Bằng chứng chạy thật – mục 4.2 (Tăng suất và lịch sử)

```shell
# 1. Thêm 1-10 suất và bằng đúng số suất còn lại: đơn #5 (món 1, 2026-12-18, còn 5 suất) 40 -> 45 (+5) -> 200, phí 225.000
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/5/quantity -H "Content-Type: application/json" -d '{"newQuantity":45}'

# 2. Thêm vượt số suất còn lại (còn 0 suất): đơn #5 lên 46 -> 409, giữ nguyên 45
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/5/quantity -H "Content-Type: application/json" -d '{"newQuantity":46}'

# 3. Thêm từ 11 suất trở lên: đơn #10 (món 3, đơn giá 55.000) 20 -> 35 (+15: 10*55000 + 5*49500 = 797500) -> 200
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/10/quantity -H "Content-Type: application/json" -d '{"newQuantity":35}'

# 4. Tăng suất lần 3: đơn #9 (đã modifyCount=2) -> 409
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/9/quantity -H "Content-Type: application/json" -d '{"newQuantity":20}'

# 5. Số suất mới sai: <= số cũ, thêm > 30, thiếu body, số thực 32.5 -> 400
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/17/quantity -H "Content-Type: application/json" -d '{"newQuantity":30}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/17/quantity -H "Content-Type: application/json" -d '{"newQuantity":61}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/17/quantity
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/17/quantity -H "Content-Type: application/json" -d '{"newQuantity":32.5}'

# 6. Đã tới ngày giao (TODAY): đơn #1 (2026-12-16) -> 409
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/1/quantity -H "Content-Type: application/json" -d '{"newQuantity":35}'

# 7. Đơn DELIVERED (#12) -> 409; không tồn tại (#999) -> 404
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/12/quantity -H "Content-Type: application/json" -d '{"newQuantity":40}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/999/quantity -H "Content-Type: application/json" -d '{"newQuantity":20}'

# 8. Xem lịch sử tăng suất lưu trong MySQL: đơn #10
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET http://localhost:8080/api/orders/10/history

# 9. Kiểm tra trực tiếp bảng MySQL sau các lệnh trên
mysql -u root -D cateringbox_db -e "SELECT id, name, daily_limit FROM menu_items ORDER BY id; SELECT * FROM quantity_increase_histories ORDER BY id;"
```

```text
=== 4.2_INCREASE_5_EXACT_REMAINING_200 ===
{"fee":225000,"history":[{"id":1,"orderId":5,"oldQuantity":40,"newQuantity":45,"addedQuantity":5,"fee":225000,"changedDate":"2026-12-16"}],"order":{"id":5,"menuItem":{"id":1,"name":"Com ga xoi mo","unitPrice":45000,"dailyLimit":60},"companyName":"Cong ty Tan Tien","deliveryDate":"2026-12-18","quantity":45,"unitPrice":45000,"baseAmount":1800000,"status":"PENDING","modifyCount":1,"addedAmount":225000,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null}}
HTTP_STATUS:200

=== 4.2_INCREASE_OVER_REMAINING_409 ===
{"error":"Added quantity exceeds remaining daily limit for this menu item"}
HTTP_STATUS:409

=== 4.2_INCREASE_15_TIERED_200 ===
{"fee":797500,"history":[{"id":2,"orderId":10,"oldQuantity":20,"newQuantity":35,"addedQuantity":15,"fee":797500,"changedDate":"2026-12-16"}],"order":{"id":10,"menuItem":{"id":3,"name":"Bun bo Hue","unitPrice":55000,"dailyLimit":40},"companyName":"Cong ty Thanh Cong","deliveryDate":"2026-12-21","quantity":35,"unitPrice":55000,"baseAmount":1100000,"status":"CONFIRMED","modifyCount":1,"addedAmount":797500,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null}}
HTTP_STATUS:200

=== 4.2_INCREASE_3RD_TIME_409 ===
{"error":"Order has reached maximum 2 quantity increases"}
HTTP_STATUS:409

=== 4.2_INCREASE_NOT_GREATER_400 ===
{"error":"newQuantity must be greater than current quantity"}
HTTP_STATUS:400

=== 4.2_INCREASE_OVER_30_400 ===
{"error":"Cannot add more than 30 boxes per request"}
HTTP_STATUS:400

=== 4.2_INCREASE_MISSING_BODY_400 ===
{"error":"newQuantity is required"}
HTTP_STATUS:400

=== 4.2_INCREASE_FLOAT_400 ===
{"error":"Invalid JSON payload"}
HTTP_STATUS:400

=== 4.2_INCREASE_ON_TODAY_409 ===
{"error":"Cannot increase quantity on or after delivery date"}
HTTP_STATUS:409

=== 4.2_INCREASE_DELIVERED_409 ===
{"error":"Only PENDING or CONFIRMED orders can increase quantity"}
HTTP_STATUS:409

=== 4.2_INCREASE_MISSING_404 ===
{"error":"Order not found"}
HTTP_STATUS:404

=== 4.2_GET_HISTORY_10_200 ===
{"order":{"id":10,"menuItem":{"id":3,"name":"Bun bo Hue","unitPrice":55000,"dailyLimit":40},"companyName":"Cong ty Thanh Cong","deliveryDate":"2026-12-21","quantity":35,"unitPrice":55000,"baseAmount":1100000,"status":"CONFIRMED","modifyCount":1,"addedAmount":797500,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null},"history":[{"id":2,"orderId":10,"oldQuantity":20,"newQuantity":35,"addedQuantity":15,"fee":797500,"changedDate":"2026-12-16"}]}
HTTP_STATUS:200

--- MySQL verification ---
id	name	daily_limit
1	Com ga xoi mo	60
2	Com suon nuong	50
3	Bun bo Hue	40
4	Com chay thap cam	30
5	Mi Quang tom thit	40
6	Com ca kho to	30
id	added_quantity	changed_date	fee	new_quantity	old_quantity	order_id
1	5	2026-12-16	225000	45	40	5
2	15	2026-12-16	797500	35	20	10
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Giao đơn và báo cáo)

```shell
# 1. Quy tắc tự quyết (tăng suất đơn giao ngày mai 2026-12-17 = TODAY + 1): đơn #3 -> 409, lịch sử rỗng
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/3/quantity -H "Content-Type: application/json" -d '{"newQuantity":30}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET http://localhost:8080/api/orders/3/history

# 2. Giao đúng giờ (không truyền lateMinutes -> mặc định 0): đơn #1 (1.350.000) -> DV 68.000, VAT 113.000, tổng 1.531.000
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/1/deliver

# 3. Sau khi DELIVERED, xác nhận hoặc tăng suất đơn #1 -> 409
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/1/confirm
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/1/quantity -H "Content-Type: application/json" -d '{"newQuantity":35}'

# 4. Giao trễ 29 phút (vẫn tính phí): đơn #20 (1.100.000) -> DV 55.000, VAT 92.000, tổng 1.247.000
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/20/deliver -H "Content-Type: application/json" -d '{"lateMinutes":29}'

# 5. Giao trễ 30 phút (miễn phí DV): đơn #2 (1.000.000, đã xác nhận ở 4.1) -> DV 0, VAT 80.000, tổng 1.080.000
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/2/deliver -H "Content-Type: application/json" -d '{"lateMinutes":30}'

# 6. Số phút trễ âm -> 400; giao đơn PENDING (#4) -> 409; sai ngày giao (#3) -> 409; không tồn tại (#999) -> 404
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/3/deliver -H "Content-Type: application/json" -d '{"lateMinutes":-1}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/4/deliver -H "Content-Type: application/json" -d '{"lateMinutes":0}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/3/deliver -H "Content-Type: application/json" -d '{"lateMinutes":0}'
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X POST http://localhost:8080/api/orders/999/deliver -H "Content-Type: application/json" -d '{"lateMinutes":0}'

# 7. Báo cáo theo ngày 2026-12-15 (mẫu trong init.sql) và 2026-12-16 (sau khi giao #1, #2, #20)
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/reports/daily?date=2026-12-15"
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/reports/daily?date=2026-12-16"

# 8. Báo cáo sai ngày / thiếu ngày -> 400
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/reports/daily?date=2026-13-01"
curl.exe -s -w "`nHTTP_STATUS:%{http_code}" -X GET "http://localhost:8080/api/reports/daily"

# 9. Kiểm tra ca chạm trần 150.000 & làm tròn lên 62.000 (bằng JUnit 5 vì init.sql không có đơn giao 2026-12-16 >= 3.000.000)
.\gradlew.bat test --no-daemon
```

```text
=== 4.3_CUTOFF_TOMORROW_ORDER_3_409 ===
{"error":"Cannot increase quantity past kitchen cutoff (delivery date must be at least 2 days from today)"}
HTTP_STATUS:409

=== 4.3_CUTOFF_HISTORY_3_EMPTY ===
{"order":{"id":3,"menuItem":{"id":3,"name":"Bun bo Hue","unitPrice":55000,"dailyLimit":40},"companyName":"Cong ty Sao Viet","deliveryDate":"2026-12-17","quantity":25,"unitPrice":55000,"baseAmount":1375000,"status":"CONFIRMED","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":0,"vatAmount":0,"totalAmount":0,"deliveredDate":null},"history":[]}
HTTP_STATUS:200

=== 4.3_DELIVER_ORDER_1_ON_TIME_200 ===
{"order":{"id":1,"menuItem":{"id":1,"name":"Com ga xoi mo","unitPrice":45000,"dailyLimit":60},"companyName":"Cong ty An Phat","deliveryDate":"2026-12-16","quantity":30,"unitPrice":45000,"baseAmount":1350000,"status":"DELIVERED","modifyCount":0,"addedAmount":0,"lateMinutes":0,"serviceFee":68000,"vatAmount":113000,"totalAmount":1531000,"deliveredDate":"2026-12-16"}}
HTTP_STATUS:200

=== 4.3_POST_DELIVER_CONFIRM_1_409 ===
{"error":"Only PENDING orders can be confirmed"}
HTTP_STATUS:409

=== 4.3_POST_DELIVER_INCREASE_1_409 ===
{"error":"Only PENDING or CONFIRMED orders can increase quantity"}
HTTP_STATUS:409

=== 4.3_DELIVER_ORDER_20_LATE_29_200 ===
{"order":{"id":20,"menuItem":{"id":3,"name":"Bun bo Hue","unitPrice":55000,"dailyLimit":40},"companyName":"Cong ty Duc Thanh","deliveryDate":"2026-12-16","quantity":20,"unitPrice":55000,"baseAmount":1100000,"status":"DELIVERED","modifyCount":0,"addedAmount":0,"lateMinutes":29,"serviceFee":55000,"vatAmount":92000,"totalAmount":1247000,"deliveredDate":"2026-12-16"}}
HTTP_STATUS:200

=== 4.3_DELIVER_ORDER_2_LATE_30_200 ===
{"order":{"id":2,"menuItem":{"id":2,"name":"Com suon nuong","unitPrice":50000,"dailyLimit":50},"companyName":"Cong ty Minh Long","deliveryDate":"2026-12-16","quantity":20,"unitPrice":50000,"baseAmount":1000000,"status":"DELIVERED","modifyCount":0,"addedAmount":0,"lateMinutes":30,"serviceFee":0,"vatAmount":80000,"totalAmount":1080000,"deliveredDate":"2026-12-16"}}
HTTP_STATUS:200

=== 4.3_DELIVER_NEGATIVE_LATE_400 ===
{"error":"lateMinutes must be an integer >= 0"}
HTTP_STATUS:400

=== 4.3_DELIVER_PENDING_ORDER_4_409 ===
{"error":"Only CONFIRMED orders can be delivered"}
HTTP_STATUS:409

=== 4.3_DELIVER_WRONG_DATE_ORDER_3_409 ===
{"error":"Order can only be delivered on its scheduled delivery date (today)"}
HTTP_STATUS:409

=== 4.3_DELIVER_MISSING_999_404 ===
{"error":"Order not found"}
HTTP_STATUS:404

=== 4.3_REPORT_2026_12_15_200 ===
{"date":"2026-12-15","deliveredOrderCount":4,"deliveredQuantity":100,"totalDailyLimit":250,"fillRatePercent":40,"totalRevenue":5338000}
HTTP_STATUS:200

=== 4.3_REPORT_2026_12_16_200 ===
{"date":"2026-12-16","deliveredOrderCount":3,"deliveredQuantity":70,"totalDailyLimit":250,"fillRatePercent":28,"totalRevenue":3858000}
HTTP_STATUS:200

=== 4.3_REPORT_INVALID_DATE_400 ===
{"error":"date is not a valid calendar date"}
HTTP_STATUS:400

=== 4.3_REPORT_MISSING_DATE_400 ===
{"error":"date must be a valid YYYY-MM-DD date"}
HTTP_STATUS:400

=== JUnit 5 (TEST-com.cateringbox.service.MealOrderServiceTest.xml) ===
<testsuite name="com.cateringbox.service.MealOrderServiceTest" tests="11" skipped="0" failures="0" errors="0" time="1.462">
- billingCalculations_roundingCapAndLateWaiver() PASSED:
  calculateServiceFee(1_350_000, 0) == 68_000, calculateVatAmount(1_350_000, 68_000) == 113_000
  calculateServiceFee(1_224_000, 0) == 62_000 (làm tròn lên)
  calculateServiceFee(3_200_000, 0) == 150_000 (chạm trần 150.000)
  calculateServiceFee(1_100_000, 29) == 55_000, calculateServiceFee(1_100_000, 30) == 0
  calculateVatAmount(1_006_250, 0) == 81_000 (0.5 làm tròn lên), calculateVatAmount(1_006_237, 0) == 80_000
  calculateFillRatePercent(100, 250) == 40, calculateFillRatePercent(90, 240) == 38 (37.5 -> 38%)
- Toàn bộ 11/11 test case PASSED (0 failures, 0 errors).

=== Kiểm thử giao diện React (http://localhost:5173) ===
- Tải trang: 22 đơn, ngày hệ thống 2026-12-16, báo cáo mặc định 2026-12-15 (4 đơn, 100/250, 40%, 5.338.000 VND).
- Lọc ngày 2026-12-18 (#5,#6,#7,#8), kết hợp Chờ xác nhận (#5,#7), Xoá lọc (22 đơn).
- Xác nhận đơn #2 -> Đã xác nhận; Tăng suất đơn #5 (40 -> 45) -> phí 225.000 VND, lịch sử hiện ngay.
- Reload toàn bộ trang (F5) -> #2 vẫn Đã xác nhận, #5 vẫn 45 (1/2), bấm Lịch sử đơn #5 vẫn đọc được dòng ID 1 từ MySQL.
- Giao đơn #1 (0 phút trễ) -> DV 68.000, VAT 113.000, Tổng 1.531.000, Đã giao; báo cáo 2026-12-16 cập nhật 1 đơn, 30/250, 12%, 1.531.000 VND.
- Console trình duyệt (hard reload): 0 lỗi đỏ (22/22 network requests trả HTTP 200).
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `MealOrderService.listOrders`:<br>`if (date != null) { orders = mealOrderRepository.findByDeliveryDateOrderByIdAsc(date); } else { orders = mealOrderRepository.findAllByOrderByIdAsc(); if (status != null) { ... } }` | Khi truyền đồng thời cả `date` và `status`, nhánh `if (date != null)` bỏ qua hoàn toàn bộ lọc `status`. Ví dụ với `init.sql`: gọi `GET /api/orders?date=2026-12-18&status=PENDING` sẽ trả cả 4 đơn `#5, #6, #7, #8` (bao gồm `#6 CONFIRMED` và `#8 CANCELLED`) thay vì chỉ trả `#5, #7`. | Đưa bước lọc `status` ra khỏi nhánh `else` (áp dụng cả khi `date != null`), hoặc dùng thêm query `findByDeliveryDateAndStatusOrderByIdAsc(date, status)` khi cả hai tham số đều khác `null`. |
| 2 | `MealOrderService.remainingBoxes`:<br>`menuItem.setDailyLimit(menuItem.getDailyLimit() - usedBoxes);`<br>`return menuItem.getDailyLimit();` | `menuItem` là entity đang được Hibernate quản lý (managed entity). Khi gọi trong phương thức `@Transactional changeQuantity`, Hibernate dirty-checking sẽ ghi đè trực tiếp cột `daily_limit` trong bảng `menu_items` của MySQL. Ví dụ với `init.sql`: tăng suất đơn `#5` (món `1` *Com ga xoi mo*, `daily_limit = 60`, ngày `2026-12-18` đã giữ `55` suất) sẽ vĩnh viễn sửa `menu_items.daily_limit` của món `1` từ `60` thành `5`, làm hỏng kiểm tra suất còn lại của mọi ngày khác và làm sai `totalDailyLimit` của báo cáo ngày (`195` thay vì `250`). | Tuyệt đối không gọi `menuItem.setDailyLimit(...)`. Tính vào biến cục bộ và trả về `return Math.max(0, menuItem.getDailyLimit() - usedBoxes);`. |
| 3 | `MealOrderService.changeQuantity`:<br>`if (order.getDeliveryDate().isBefore(today)) { throw new ApiException(HttpStatus.CONFLICT, "The delivery day has come; boxes can no longer be added"); }` | Dùng `isBefore(today)` (`deliveryDate < TODAY`) thay vì `!isAfter(today)` (`deliveryDate <= TODAY`), nên khi `deliveryDate == TODAY` điều kiện trả về `false` và không chặn. Ví dụ với `init.sql` (`TODAY = 2026-12-16`): các đơn giao đúng hôm nay như `#1` (`CONFIRMED`, `2026-12-16`) và `#2` (`PENDING`, `2026-12-16`) vẫn có thể gọi tăng suất thành công dù đã tới ngày giao (vi phạm quy tắc mục 4.2 phải trả `409`). | Đổi điều kiện thành `if (!order.getDeliveryDate().isAfter(today))` (tương đương `deliveryDate <= TODAY`), đồng thời kiểm tra thêm quy tắc giờ chốt bếp `TODAY + 1` theo đặc tả (`docs/SPEC.md` mục 5). |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
=== git log --oneline (trước commit cập nhật submission.md cuối) ===
d4d79dd fix(frontend): add inline SVG favicon to prevent console 404
e28184e feat(4.3): add order delivery billing, cutoff rule, daily report, and unit tests
22e6adc feat(4.2): add quantity increase with tiered fee and MySQL history
3e540db feat(4.1): enforce daily capacity on create, add date filter, and confirm order
b938334 docs: add agent rules, specification, and implementation plan
0641c43 chore: initial unmodified starter-kit

=== git diff --stat 0641c43 HEAD (trước commit cập nhật submission.md cuối) ===
 AGENTS.md                                          |  49 +++
 .../controller/MealOrderController.java            |  34 ++-
 .../cateringbox/controller/ReportController.java   |  23 ++
 .../com/cateringbox/dto/DailyReportResponse.java   |  32 ++
 .../com/cateringbox/dto/DeliverOrderRequest.java   |   8 +
 .../com/cateringbox/dto/IncreaseQuantityRequest.java |  8 +
 .../exception/GlobalExceptionHandler.java          |  14 +
 .../cateringbox/model/QuantityIncreaseHistory.java |  51 ++++
 .../repository/MealOrderRepository.java            |  12 +
 .../QuantityIncreaseHistoryRepository.java         |   9 +
 .../com/cateringbox/service/MealOrderService.java  | 210 ++++++++++++-
 .../src/main/resources/application.properties      |   1 +
 .../cateringbox/service/MealOrderServiceTest.java  | 337 +++++++++++++++++++++
 cateringbox-order/frontend/index.html              |   1 +
 cateringbox-order/frontend/src/App.jsx             | 271 ++++++++++++++++-
 cateringbox-order/frontend/src/api/ordersApi.js    |  46 ++-
 cateringbox-order/frontend/src/styles.css          |  61 +++-
 docs/PLAN.md                                       |  69 +++++
 docs/SPEC.md                                       | 184 +++++++++++
 19 files changed, 1405 insertions(+), 15 deletions(-)

=== git status ===
On branch main
nothing to commit, working tree clean
(Sau khi ghi tệp này sẽ commit riêng submission.md để git status sạch hoàn toàn khi push.)

=== npm run build (trong cateringbox-order/frontend/) ===
> cateringbox-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 32 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.75 kB │ gzip:  0.48 kB
dist/assets/index-BY3BMxG1.css    1.67 kB │ gzip:  0.63 kB
dist/assets/index-DCmqRYoz.js   152.79 kB │ gzip: 48.82 kB
✓ built in 695ms
```

**Nhận xét phạm vi sửa:** Không có tệp nào bị sửa ngoài phạm vi đề bài; toàn bộ thay đổi chỉ nằm trong tài liệu quy trình AI (`AGENTS.md`, `docs/SPEC.md`, `docs/PLAN.md`), phiếu nộp bài (`submission.md`), và các tệp Backend/Frontend phục vụ trực tiếp mục 4.1–4.3 (kèm unit test JUnit 5 và favicon nội tuyến tránh lỗi 404 Console). Hai tệp bất biến `sample-agent.diff` và `cateringbox-order/database/init.sql` hoàn toàn nguyên bản, và không có `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/` hay `frontend/dist/` trong lịch sử Git.
