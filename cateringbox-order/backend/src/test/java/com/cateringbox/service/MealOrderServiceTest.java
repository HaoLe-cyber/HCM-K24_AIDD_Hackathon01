package com.cateringbox.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.cateringbox.dto.CreateOrderRequest;
import com.cateringbox.dto.DailyReportResponse;
import com.cateringbox.exception.ApiException;
import com.cateringbox.model.MealOrder;
import com.cateringbox.model.MenuItem;
import com.cateringbox.model.OrderStatus;
import com.cateringbox.model.QuantityIncreaseHistory;
import com.cateringbox.repository.MealOrderRepository;
import com.cateringbox.repository.MenuItemRepository;
import com.cateringbox.repository.QuantityIncreaseHistoryRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class MealOrderServiceTest {
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

  @Mock private MealOrderRepository mealOrderRepository;
  @Mock private MenuItemRepository menuItemRepository;
  @Mock private QuantityIncreaseHistoryRepository historyRepository;

  private MealOrderService service;

  @BeforeEach
  void setUp() {
    service = new MealOrderService(mealOrderRepository, menuItemRepository, historyRepository, TODAY.toString());
  }

  private MenuItem menuItem(long id, String name, int price, int limit) {
    MenuItem item = new MenuItem();
    item.setId(id);
    item.setName(name);
    item.setUnitPrice(price);
    item.setDailyLimit(limit);
    return item;
  }

  private MealOrder order(
      long id, MenuItem item, LocalDate date, int qty, OrderStatus status, int modifyCount, int addedAmount) {
    MealOrder o = new MealOrder();
    o.setId(id);
    o.setMenuItem(item);
    o.setCompanyName("Test Co");
    o.setDeliveryDate(date);
    o.setQuantity(qty);
    o.setUnitPrice(item.getUnitPrice());
    o.setBaseAmount(qty * item.getUnitPrice());
    o.setStatus(status);
    o.setModifyCount(modifyCount);
    o.setAddedAmount(addedAmount);
    return o;
  }

  // ---- Section 4.1 ----

  @Test
  void createOrder_exceedingRemainingBoxes_throws409() {
    MenuItem item = menuItem(4L, "Vegetarian", 40_000, 30);
    LocalDate date = LocalDate.of(2026, 12, 19);
    MealOrder existing = order(4L, item, date, 25, OrderStatus.PENDING, 0, 0);

    when(menuItemRepository.findById(4L)).thenReturn(Optional.of(item));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(eq(4L), eq(date), any()))
        .thenReturn(List.of(existing));

    CreateOrderRequest req = new CreateOrderRequest();
    req.setMenuItemId(4L);
    req.setCompanyName("Alpha");
    req.setDeliveryDate("2026-12-19");
    req.setQuantity(10);

    ApiException ex = assertThrows(ApiException.class, () -> service.createOrder(req));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertEquals(30, item.getDailyLimit());
    verify(mealOrderRepository, never()).save(any());
  }

  @Test
  void createOrder_equalToRemainingBoxes_succeedsAndIgnoresCancelled() {
    MenuItem item = menuItem(4L, "Vegetarian", 40_000, 30);
    LocalDate date = LocalDate.of(2026, 12, 19);
    MealOrder existing = order(4L, item, date, 25, OrderStatus.PENDING, 0, 0);

    when(menuItemRepository.findById(4L)).thenReturn(Optional.of(item));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(
            eq(4L),
            eq(date),
            eq(List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.DELIVERED))))
        .thenReturn(List.of(existing));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    CreateOrderRequest req = new CreateOrderRequest();
    req.setMenuItemId(4L);
    req.setCompanyName("Beta");
    req.setDeliveryDate("2026-12-19");
    req.setQuantity(5);

    MealOrder created = service.createOrder(req);
    assertEquals(5, created.getQuantity());
    assertEquals(200_000, created.getBaseAmount());
    assertEquals(OrderStatus.PENDING, created.getStatus());
    assertEquals(30, item.getDailyLimit());
  }

  @Test
  void listOrders_combinesDateAndStatusAndRejectsInvalidDate() {
    LocalDate date = LocalDate.of(2026, 12, 18);
    when(mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(date, OrderStatus.PENDING))
        .thenReturn(List.of());
    when(mealOrderRepository.findByDeliveryDateOrderByIdAsc(date)).thenReturn(List.of());
    when(mealOrderRepository.findByStatusOrderByIdAsc(OrderStatus.CONFIRMED)).thenReturn(List.of());

    service.listOrders("PENDING", "2026-12-18");
    verify(mealOrderRepository).findByDeliveryDateAndStatusOrderByIdAsc(date, OrderStatus.PENDING);

    service.listOrders(null, "2026-12-18");
    verify(mealOrderRepository).findByDeliveryDateOrderByIdAsc(date);

    service.listOrders("CONFIRMED", "");
    verify(mealOrderRepository).findByStatusOrderByIdAsc(OrderStatus.CONFIRMED);

    ApiException ex = assertThrows(ApiException.class, () -> service.listOrders(null, "2026-13-01"));
    assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
  }

  @Test
  void confirmOrder_allowsToday_rejectsPastNonPendingAndMissing() {
    MenuItem item = menuItem(1L, "Chicken", 45_000, 60);
    MealOrder todayPending = order(2L, item, TODAY, 20, OrderStatus.PENDING, 0, 0);
    MealOrder pastPending = order(30L, item, TODAY.minusDays(1), 10, OrderStatus.PENDING, 0, 0);
    MealOrder confirmed = order(1L, item, TODAY, 10, OrderStatus.CONFIRMED, 0, 0);

    when(mealOrderRepository.findById(2L)).thenReturn(Optional.of(todayPending));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    when(mealOrderRepository.findById(30L)).thenReturn(Optional.of(pastPending));
    when(mealOrderRepository.findById(1L)).thenReturn(Optional.of(confirmed));
    when(mealOrderRepository.findById(999L)).thenReturn(Optional.empty());

    assertEquals(OrderStatus.CONFIRMED, service.confirmOrder(2L).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.confirmOrder(30L)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.confirmOrder(1L)).getStatus());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.confirmOrder(999L)).getStatus());
  }

  // ---- Section 4.2 ----

  @Test
  void calculateIncreaseFee_tieredPricingExact() {
    assertEquals(225_000, MealOrderService.calculateIncreaseFee(45_000, 5));
    assertEquals(450_000, MealOrderService.calculateIncreaseFee(45_000, 10));
    assertEquals(652_500, MealOrderService.calculateIncreaseFee(45_000, 15));
    assertEquals(797_500, MealOrderService.calculateIncreaseFee(55_000, 15));
  }

  @Test
  void increaseQuantity_exactRemaining_updatesOrderAndPersistsHistoryWithoutMutatingLimit() {
    MenuItem item = menuItem(1L, "Chicken", 45_000, 60);
    LocalDate date = LocalDate.of(2026, 12, 18);
    MealOrder o5 = order(5L, item, date, 40, OrderStatus.PENDING, 0, 0);
    MealOrder o6 = order(6L, item, date, 15, OrderStatus.CONFIRMED, 0, 0);

    when(mealOrderRepository.findById(5L)).thenReturn(Optional.of(o5));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(eq(1L), eq(date), any()))
        .thenReturn(List.of(o5, o6));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    when(historyRepository.findByOrderIdOrderByIdAsc(5L)).thenReturn(List.of());

    Map<String, Object> result = service.increaseQuantity(5L, 45);
    assertEquals(225_000, result.get("fee"));
    assertEquals(45, o5.getQuantity());
    assertEquals(1, o5.getModifyCount());
    assertEquals(225_000, o5.getAddedAmount());
    assertEquals(60, item.getDailyLimit());

    ArgumentCaptor<QuantityIncreaseHistory> captor = ArgumentCaptor.forClass(QuantityIncreaseHistory.class);
    verify(historyRepository).save(captor.capture());
    assertEquals(5L, captor.getValue().getOrderId());
    assertEquals(40, captor.getValue().getOldQuantity());
    assertEquals(45, captor.getValue().getNewQuantity());
    assertEquals(5, captor.getValue().getAddedQuantity());
    assertEquals(225_000, captor.getValue().getFee());
    assertEquals(TODAY, captor.getValue().getChangedDate());
  }

  @Test
  void increaseQuantity_validations_enforceRules() {
    MenuItem item = menuItem(1L, "Chicken", 45_000, 60);
    MealOrder delivered = order(12L, item, LocalDate.of(2026, 12, 20), 10, OrderStatus.DELIVERED, 0, 0);
    MealOrder todayOrder = order(1L, item, TODAY, 10, OrderStatus.CONFIRMED, 0, 0);
    MealOrder tomorrowOrder = order(3L, item, TODAY.plusDays(1), 25, OrderStatus.CONFIRMED, 0, 0);
    MealOrder maxModified = order(9L, item, LocalDate.of(2026, 12, 20), 18, OrderStatus.PENDING, 2, 416_000);
    MealOrder normal = order(10L, item, LocalDate.of(2026, 12, 20), 10, OrderStatus.PENDING, 0, 0);

    when(mealOrderRepository.findById(999L)).thenReturn(Optional.empty());
    when(mealOrderRepository.findById(12L)).thenReturn(Optional.of(delivered));
    when(mealOrderRepository.findById(1L)).thenReturn(Optional.of(todayOrder));
    when(mealOrderRepository.findById(3L)).thenReturn(Optional.of(tomorrowOrder));
    when(mealOrderRepository.findById(9L)).thenReturn(Optional.of(maxModified));
    when(mealOrderRepository.findById(10L)).thenReturn(Optional.of(normal));

    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.increaseQuantity(10L, null)).getStatus());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.increaseQuantity(999L, 20)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.increaseQuantity(12L, 15)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.increaseQuantity(10L, 10)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.increaseQuantity(10L, 41)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.increaseQuantity(1L, 15)).getStatus());
    // Self-decided cutoff rule (TODAY + 1 blocked)
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.increaseQuantity(3L, 30)).getStatus());
    assertEquals(25, tomorrowOrder.getQuantity());
    assertEquals(0, tomorrowOrder.getModifyCount());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.increaseQuantity(9L, 20)).getStatus());
    verify(historyRepository, never()).save(any());
  }

  @Test
  void increaseQuantity_exceedingRemaining_leavesOrderUnchanged() {
    MenuItem item = menuItem(1L, "Chicken", 45_000, 60);
    LocalDate date = LocalDate.of(2026, 12, 18);
    MealOrder o5 = order(5L, item, date, 40, OrderStatus.PENDING, 0, 0);
    MealOrder o6 = order(6L, item, date, 15, OrderStatus.CONFIRMED, 0, 0);

    when(mealOrderRepository.findById(5L)).thenReturn(Optional.of(o5));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(eq(1L), eq(date), any()))
        .thenReturn(List.of(o5, o6));

    ApiException ex = assertThrows(ApiException.class, () -> service.increaseQuantity(5L, 46));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertEquals(40, o5.getQuantity());
    assertEquals(0, o5.getModifyCount());
    assertEquals(0, o5.getAddedAmount());
    verify(historyRepository, never()).save(any());
  }

  // ---- Section 4.3 ----

  @Test
  void billingCalculations_roundingCapAndLateWaiver() {
    // 1,350,000 on time
    assertEquals(68_000, MealOrderService.calculateServiceFee(1_350_000, 0));
    assertEquals(113_000, MealOrderService.calculateVatAmount(1_350_000, 68_000));
    // Ceiling check: 5% of 1,224,000 = 61,200 -> 62,000
    assertEquals(62_000, MealOrderService.calculateServiceFee(1_224_000, 0));
    // Cap check: 5% of 3,200,000 = 160,000 -> 150,000
    assertEquals(150_000, MealOrderService.calculateServiceFee(3_200_000, 0));
    // Late boundary: 29 min still charged, 30 min waived
    assertEquals(55_000, MealOrderService.calculateServiceFee(1_100_000, 29));
    assertEquals(0, MealOrderService.calculateServiceFee(1_100_000, 30));
    // VAT half-up boundary: 8% * 1,006,250 = 80,500 -> 81,000; 8% * 1,006,237 = 80,498.96 -> 80,000
    assertEquals(81_000, MealOrderService.calculateVatAmount(1_006_250, 0));
    assertEquals(80_000, MealOrderService.calculateVatAmount(1_006_237, 0));
    // Fill rate half-up: 90 / 240 = 37.5% -> 38%
    assertEquals(40, MealOrderService.calculateFillRatePercent(100, 250));
    assertEquals(38, MealOrderService.calculateFillRatePercent(90, 240));
  }

  @Test
  void deliverOrder_andPostDeliveredGuards() {
    MenuItem item = menuItem(1L, "Chicken", 45_000, 60);
    MealOrder todayConfirmed = order(1L, item, TODAY, 30, OrderStatus.CONFIRMED, 0, 0);
    MealOrder todayPending = order(2L, item, TODAY, 20, OrderStatus.PENDING, 0, 0);
    MealOrder futureConfirmed = order(3L, item, TODAY.plusDays(1), 25, OrderStatus.CONFIRMED, 0, 0);

    when(mealOrderRepository.findById(1L)).thenReturn(Optional.of(todayConfirmed));
    when(mealOrderRepository.findById(2L)).thenReturn(Optional.of(todayPending));
    when(mealOrderRepository.findById(3L)).thenReturn(Optional.of(futureConfirmed));
    when(mealOrderRepository.findById(999L)).thenReturn(Optional.empty());
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.deliverOrder(1L, -1)).getStatus());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> service.deliverOrder(999L, 0)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.deliverOrder(2L, 0)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.deliverOrder(3L, 0)).getStatus());

    MealOrder delivered = service.deliverOrder(1L, null);
    assertEquals(OrderStatus.DELIVERED, delivered.getStatus());
    assertEquals(0, delivered.getLateMinutes());
    assertEquals(68_000, delivered.getServiceFee());
    assertEquals(113_000, delivered.getVatAmount());
    assertEquals(1_531_000, delivered.getTotalAmount());
    assertEquals(TODAY, delivered.getDeliveredDate());

    // After DELIVERED, confirm and increase must return 409
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.confirmOrder(1L)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.increaseQuantity(1L, 35)).getStatus());
  }

  @Test
  void getDailyReport_aggregatesSampleDateAndValidatesParam() {
    LocalDate d = LocalDate.of(2026, 12, 15);
    MenuItem m1 = menuItem(1L, "M1", 45_000, 60);
    MenuItem m2 = menuItem(2L, "M2", 50_000, 50);
    MenuItem m3 = menuItem(3L, "M3", 55_000, 40);
    MenuItem m4 = menuItem(4L, "M4", 40_000, 30);
    MenuItem m5 = menuItem(5L, "M5", 48_000, 40);
    MenuItem m6 = menuItem(6L, "M6", 52_000, 30);

    MealOrder o12 = order(12L, m1, d, 35, OrderStatus.DELIVERED, 0, 0);
    o12.setTotalAmount(1_786_000);
    MealOrder o13 = order(13L, m2, d, 28, OrderStatus.DELIVERED, 0, 0);
    o13.setTotalAmount(1_512_000);
    MealOrder o14 = order(14L, m3, d, 22, OrderStatus.DELIVERED, 1, 649_000);
    o14.setTotalAmount(1_360_000);
    MealOrder o16 = order(16L, m4, d, 15, OrderStatus.DELIVERED, 0, 0);
    o16.setTotalAmount(680_000);

    when(mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(d, OrderStatus.DELIVERED))
        .thenReturn(List.of(o12, o13, o14, o16));
    when(menuItemRepository.findAllByOrderByIdAsc()).thenReturn(List.of(m1, m2, m3, m4, m5, m6));

    DailyReportResponse report = service.getDailyReport("2026-12-15");
    assertEquals("2026-12-15", report.getDate());
    assertEquals(4, report.getDeliveredOrderCount());
    assertEquals(100, report.getDeliveredQuantity());
    assertEquals(250, report.getTotalDailyLimit());
    assertEquals(40, report.getFillRatePercent());
    assertEquals(5_338_000L, report.getTotalRevenue());

    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.getDailyReport(null)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.getDailyReport("2026-13-01")).getStatus());
  }
}
