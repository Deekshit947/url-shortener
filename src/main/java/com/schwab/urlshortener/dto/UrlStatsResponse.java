package com.schwab.urlshortener.dto;

import java.util.List;
import java.util.Map;

public record UrlStatsResponse(
    String shortCode,
    long totalClicks,
    long clicksLast24h,
    List<DailyClickCount> clicksByDay,
    List<ReferrerCount> topReferrers) {

  public record DailyClickCount(String date, long count) {}

  public record ReferrerCount(String referrer, long count) {}
}
