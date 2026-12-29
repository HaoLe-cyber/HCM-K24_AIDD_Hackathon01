package com.cateringbox.dto;

public class DailyReportResponse {
  private final String date;
  private final int deliveredOrderCount;
  private final int deliveredQuantity;
  private final int totalDailyLimit;
  private final int fillRatePercent;
  private final long totalRevenue;

  public DailyReportResponse(
      String date,
      int deliveredOrderCount,
      int deliveredQuantity,
      int totalDailyLimit,
      int fillRatePercent,
      long totalRevenue) {
    this.date = date;
    this.deliveredOrderCount = deliveredOrderCount;
    this.deliveredQuantity = deliveredQuantity;
    this.totalDailyLimit = totalDailyLimit;
    this.fillRatePercent = fillRatePercent;
    this.totalRevenue = totalRevenue;
  }

  public String getDate() { return date; }
  public int getDeliveredOrderCount() { return deliveredOrderCount; }
  public int getDeliveredQuantity() { return deliveredQuantity; }
  public int getTotalDailyLimit() { return totalDailyLimit; }
  public int getFillRatePercent() { return fillRatePercent; }
  public long getTotalRevenue() { return totalRevenue; }
}
