package com.cateringbox.service;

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
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MealOrderService {
  public static final int MIN_ORDER_QUANTITY = 5;
  public static final int MAX_MODIFY_COUNT = 2;
  public static final int MAX_ADDED_QUANTITY = 30;
  public static final int FULL_PRICE_TIER_BOXES = 10;
  public static final int LATE_WAIVER_MINUTES = 30;
  public static final int MAX_SERVICE_FEE = 150_000;
  private static final List<OrderStatus> HOLDING_STATUSES =
      List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.DELIVERED);

  private final MealOrderRepository mealOrderRepository;
  private final MenuItemRepository menuItemRepository;
  private final QuantityIncreaseHistoryRepository quantityIncreaseHistoryRepository;
  private final String configuredToday;

  public MealOrderService(
      MealOrderRepository mealOrderRepository,
      MenuItemRepository menuItemRepository,
      QuantityIncreaseHistoryRepository quantityIncreaseHistoryRepository,
      @Value("${cateringbox.today:2026-12-16}") String configuredToday) {
    this.mealOrderRepository = mealOrderRepository;
    this.menuItemRepository = menuItemRepository;
    this.quantityIncreaseHistoryRepository = quantityIncreaseHistoryRepository;
    this.configuredToday = configuredToday;
  }

  public static int calculateIncreaseFee(int unitPrice, int addedQuantity) {
    int fullPriceBoxes = Math.min(addedQuantity, FULL_PRICE_TIER_BOXES);
    int discountedBoxes = Math.max(addedQuantity - FULL_PRICE_TIER_BOXES, 0);
    long fullPart = (long) fullPriceBoxes * unitPrice;
    long discountedPart = ((long) discountedBoxes * unitPrice * 90L + 50L) / 100L;
    return Math.toIntExact(fullPart + discountedPart);
  }

  public static int calculateServiceFee(int subtotal, int lateMinutes) {
    if (lateMinutes >= LATE_WAIVER_MINUTES) {
      return 0;
    }
    long rawCeil = ((subtotal * 5L + 99_999L) / 100_000L) * 1_000L;
    return (int) Math.min(rawCeil, MAX_SERVICE_FEE);
  }

  public static int calculateVatAmount(int subtotal, int serviceFee) {
    long base = (long) subtotal + serviceFee;
    return (int) (((base * 8L + 50_000L) / 100_000L) * 1_000L);
  }

  public static int calculateFillRatePercent(int deliveredQuantity, int totalDailyLimit) {
    if (totalDailyLimit <= 0) {
      return 0;
    }
    return (int) (((long) deliveredQuantity * 200L + totalDailyLimit) / (2L * totalDailyLimit));
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public List<MenuItem> listMenuItems() {
    return menuItemRepository.findAllByOrderByIdAsc();
  }

  public int calculateRemainingBoxes(MenuItem menuItem, LocalDate deliveryDate) {
    int usedBoxes = mealOrderRepository
        .findByMenuItemIdAndDeliveryDateAndStatusIn(menuItem.getId(), deliveryDate, HOLDING_STATUSES)
        .stream()
        .mapToInt(MealOrder::getQuantity)
        .sum();
    return Math.max(0, menuItem.getDailyLimit() - usedBoxes);
  }

  private MealOrder findOrder(Long orderId) {
    return mealOrderRepository.findById(orderId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
  }

  public List<MealOrder> listOrders(String statusFilter, String dateFilter) {
    OrderStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = OrderStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }

    LocalDate date = null;
    if (dateFilter != null && !dateFilter.isEmpty()) {
      date = parseStrictDate(dateFilter, "date");
    }

    if (date != null && status != null) {
      return mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(date, status);
    }
    if (date != null) {
      return mealOrderRepository.findByDeliveryDateOrderByIdAsc(date);
    }
    if (status != null) {
      return mealOrderRepository.findByStatusOrderByIdAsc(status);
    }
    return mealOrderRepository.findAllByOrderByIdAsc();
  }

  public MealOrder createOrder(CreateOrderRequest request) {
    if (request == null || request.getCompanyName() == null || request.getCompanyName().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "companyName is required");
    }
    if (request.getMenuItemId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "menuItemId is required");
    }
    MenuItem menuItem = menuItemRepository.findById(request.getMenuItemId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Menu item not found"));
    LocalDate deliveryDate = parseStrictDate(request.getDeliveryDate(), "deliveryDate");
    if (!deliveryDate.isAfter(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "deliveryDate must be after today");
    }
    Integer quantity = request.getQuantity();
    if (quantity == null || quantity < MIN_ORDER_QUANTITY) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "quantity must be a whole number >= 5");
    }
    int remaining = calculateRemainingBoxes(menuItem, deliveryDate);
    if (quantity > remaining) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Requested quantity exceeds remaining daily limit for this menu item");
    }

    MealOrder order = new MealOrder();
    order.setMenuItem(menuItem);
    order.setCompanyName(request.getCompanyName().trim());
    order.setDeliveryDate(deliveryDate);
    order.setQuantity(quantity);
    order.setUnitPrice(menuItem.getUnitPrice());
    order.setBaseAmount(quantity * menuItem.getUnitPrice());
    order.setStatus(OrderStatus.PENDING);
    return mealOrderRepository.save(order);
  }

  public MealOrder confirmOrder(Long orderId) {
    MealOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.PENDING) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING orders can be confirmed");
    }
    if (order.getDeliveryDate().isBefore(getToday())) {
      throw new ApiException(HttpStatus.CONFLICT, "Cannot confirm an order whose delivery date has passed");
    }
    order.setStatus(OrderStatus.CONFIRMED);
    return mealOrderRepository.save(order);
  }

  @Transactional
  public Map<String, Object> increaseQuantity(Long orderId, Integer newQuantity) {
    if (newQuantity == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity is required");
    }
    MealOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Only PENDING or CONFIRMED orders can increase quantity");
    }
    int oldQuantity = order.getQuantity();
    if (newQuantity <= oldQuantity) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "newQuantity must be greater than current quantity");
    }
    int addedQuantity = newQuantity - oldQuantity;
    if (addedQuantity > MAX_ADDED_QUANTITY) {
      throw new ApiException(
          HttpStatus.BAD_REQUEST, "Cannot add more than 30 boxes per request");
    }
    LocalDate today = getToday();
    if (!order.getDeliveryDate().isAfter(today)) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Cannot increase quantity on or after delivery date");
    }
    if (!order.getDeliveryDate().isAfter(today.plusDays(1))) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "Cannot increase quantity past kitchen cutoff (delivery date must be at least 2 days from today)");
    }
    if (order.getModifyCount() >= MAX_MODIFY_COUNT) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Order has reached maximum 2 quantity increases");
    }
    int remaining = calculateRemainingBoxes(order.getMenuItem(), order.getDeliveryDate());
    if (addedQuantity > remaining) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Added quantity exceeds remaining daily limit for this menu item");
    }

    int fee = calculateIncreaseFee(order.getUnitPrice(), addedQuantity);
    order.setQuantity(newQuantity);
    order.setModifyCount(order.getModifyCount() + 1);
    order.setAddedAmount(order.getAddedAmount() + fee);
    MealOrder saved = mealOrderRepository.save(order);

    QuantityIncreaseHistory entry = new QuantityIncreaseHistory();
    entry.setOrderId(orderId);
    entry.setOldQuantity(oldQuantity);
    entry.setNewQuantity(newQuantity);
    entry.setAddedQuantity(addedQuantity);
    entry.setFee(fee);
    entry.setChangedDate(today);
    quantityIncreaseHistoryRepository.save(entry);

    List<QuantityIncreaseHistory> history =
        quantityIncreaseHistoryRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", saved, "fee", fee, "history", history);
  }

  public Map<String, Object> getQuantityHistory(Long orderId) {
    MealOrder order = findOrder(orderId);
    List<QuantityIncreaseHistory> history =
        quantityIncreaseHistoryRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", order, "history", history);
  }

  @Transactional
  public MealOrder deliverOrder(Long orderId, Integer lateMinutesInput) {
    int lateMinutes = lateMinutesInput == null ? 0 : lateMinutesInput;
    if (lateMinutes < 0) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "lateMinutes must be an integer >= 0");
    }
    MealOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.CONFIRMED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only CONFIRMED orders can be delivered");
    }
    LocalDate today = getToday();
    if (!order.getDeliveryDate().equals(today)) {
      throw new ApiException(
          HttpStatus.CONFLICT, "Order can only be delivered on its scheduled delivery date (today)");
    }

    int subtotal = order.getBaseAmount() + order.getAddedAmount();
    int serviceFee = calculateServiceFee(subtotal, lateMinutes);
    int vatAmount = calculateVatAmount(subtotal, serviceFee);
    int totalAmount = subtotal + serviceFee + vatAmount;

    order.setLateMinutes(lateMinutes);
    order.setServiceFee(serviceFee);
    order.setVatAmount(vatAmount);
    order.setTotalAmount(totalAmount);
    order.setStatus(OrderStatus.DELIVERED);
    order.setDeliveredDate(today);
    return mealOrderRepository.save(order);
  }

  public DailyReportResponse getDailyReport(String rawDate) {
    LocalDate date = parseStrictDate(rawDate, "date");
    List<MealOrder> deliveredOrders =
        mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(date, OrderStatus.DELIVERED);
    int deliveredOrderCount = deliveredOrders.size();
    int deliveredQuantity = deliveredOrders.stream().mapToInt(MealOrder::getQuantity).sum();
    long totalRevenue = deliveredOrders.stream().mapToLong(MealOrder::getTotalAmount).sum();
    int totalDailyLimit =
        menuItemRepository.findAllByOrderByIdAsc().stream().mapToInt(MenuItem::getDailyLimit).sum();
    int fillRatePercent = calculateFillRatePercent(deliveredQuantity, totalDailyLimit);

    return new DailyReportResponse(
        date.toString(),
        deliveredOrderCount,
        deliveredQuantity,
        totalDailyLimit,
        fillRatePercent,
        totalRevenue);
  }
}
