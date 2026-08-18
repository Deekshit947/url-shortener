package com.schwab.urlshortener.repository;

import com.schwab.urlshortener.model.entity.ClickEvent;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClickEventRepository extends JpaRepository<ClickEvent, Long> {

  long countByShortCode(String shortCode);

  /** Clicks bucketed by day, for the last N days, for a simple time-series in the stats API. */
  @Query(
      value =
          "SELECT CAST(clicked_at AS date) AS day, COUNT(*) AS cnt "
              + "FROM click_events "
              + "WHERE short_code = :shortCode AND clicked_at >= :since "
              + "GROUP BY CAST(clicked_at AS date) "
              + "ORDER BY day",
      nativeQuery = true)
  List<Object[]> countClicksByDay(
      @Param("shortCode") String shortCode, @Param("since") Instant since);

  /** Top referrers for a short code, most-frequent first, capped by the caller via Pageable. */
  @Query(
      "SELECT c.referrer AS referrer, COUNT(c) AS cnt FROM ClickEvent c "
          + "WHERE c.shortCode = :shortCode AND c.referrer IS NOT NULL "
          + "GROUP BY c.referrer ORDER BY COUNT(c) DESC")
  List<Object[]> topReferrers(@Param("shortCode") String shortCode);

  long countByShortCodeAndClickedAtAfter(String shortCode, Instant since);
}
