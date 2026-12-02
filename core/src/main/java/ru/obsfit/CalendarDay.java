package ru.obsfit;

/** Calories shown for an existing diary note in the calendar. */
public record CalendarDay(double eaten, double limit) {
  public enum Status {
    BELOW_LIMIT,
    NEAR_LIMIT,
    OVER_LIMIT,
    UNLOGGED
  }

  public Status status() {
    if (eaten == 0) return Status.UNLOGGED;
    if (eaten > limit) return Status.OVER_LIMIT;
    return eaten >= limit - 100 ? Status.NEAR_LIMIT : Status.BELOW_LIMIT;
  }
}
