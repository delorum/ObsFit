package ru.obsfit;

import static org.junit.Assert.*;
import static ru.obsfit.CalendarDay.Status.*;

import java.time.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.Test;

public class CalendarDayTest {
  @Test
  public void readsOnlyRequestedMonthAndUsesDiaryCaloriesAndIndividualLimits() throws Exception {
    var storage = new Fixtures.MemoryStorage();
    storage.data.remove(Fixtures.PATH);
    var month = YearMonth.of(2026, 12);
    put(storage, month.atDay(1), 1999, 2100);
    put(storage, month.atDay(2), 2000, 2100);
    put(storage, month.atDay(3), 2100, 2100);
    put(storage, month.atDay(4), 2101, 2100);
    put(storage, month.atDay(5), 0, 2100);
    put(storage, month.atDay(6), 2050, 0);
    put(storage, month.minusMonths(1).atEndOfMonth(), 2500, 2100);
    put(storage, month.plusMonths(1).atDay(1), 2500, 2100);
    var reads = new ArrayList<String>();
    storage.onRead = reads::add;
    var repo =
        new VaultRepository(
            storage,
            (path, text) -> {
              throw new AssertionError("Unexpected backup");
            });
    var days = new HashMap<LocalDate, CalendarDay>();
    repo.calendarMonth(
        month,
        (date, summary) -> {
          assertEquals(
              "Each mark must be emitted before the next note read", days.size() + 2, reads.size());
          assertTrue(reads.get(reads.size() - 1).endsWith(date + ".md"));
          assertNull(days.put(date, summary));
        });
    assertEquals(6, days.size());
    assertEquals(
        List.of(BELOW_LIMIT, NEAR_LIMIT, NEAR_LIMIT, OVER_LIMIT, UNLOGGED, NEAR_LIMIT),
        month.atDay(1).datesUntil(month.atDay(7)).map(day -> days.get(day).status()).toList());
    assertNull(days.get(month.atDay(7)));
    assertEquals(2150, days.get(month.atDay(6)).limit(), 0);
    assertEquals(7, reads.size());
    assertEquals(1, reads.stream().filter("Еда.md"::equals).count());
    assertFalse(
        reads.stream()
            .anyMatch(path -> path.endsWith("2026-11-30.md") || path.endsWith("2027-01-01.md")));
    assertEquals(0, storage.writes);
  }

  @Test
  public void exactDateJumpFindsNewNotesAndLeavesMissingDatesAbsent() throws Exception {
    var storage = new Fixtures.MemoryStorage();
    var repo =
        new VaultRepository(
            storage,
            (path, text) -> {
              throw new AssertionError("Unexpected backup");
            });
    var date = LocalDate.of(2026, 12, 2);
    assertFalse(repo.exactWindow(date).stream().anyMatch(note -> note.date.equals(date)));
    put(storage, date.minusDays(1), 200, 2000);
    String legacy = NoteIndex.ROOT + "/2026/" + date + "-ср.md";
    storage.data.put(legacy, Fixtures.DAY);
    assertEquals(
        legacy,
        repo.exactWindow(date).stream()
            .filter(note -> note.date.equals(date))
            .findFirst()
            .orElseThrow()
            .path);
  }

  @Test
  public void emptyCalendarDayKeepsItsDateAndCanNavigateToNearbyNotes() {
    var controller = new AppController();
    var date = LocalDate.of(2026, 12, 2);
    controller.state.selected = date;
    controller.state.notes =
        List.of(
            new VaultRepository.Note(date.minusDays(2), "earlier.md"),
            new VaultRepository.Note(date.plusDays(2), "later.md"));
    controller.day(null);
    assertEquals(date, controller.state.selected);
    assertTrue(controller.canNavigate(-1));
    assertTrue(controller.canNavigate(1));
    controller.navigate(1);
    assertEquals(date.plusDays(2), controller.state.selected);
    controller.navigate(-1);
    assertEquals(date.minusDays(2), controller.state.selected);
  }

  private static void put(Fixtures.MemoryStorage storage, LocalDate date, int eaten, int limit) {
    storage.data.put(
        DiaryLayout.weekFolder(date) + "/" + date + ".md",
        "## Заметки\n9000 ккал\n## Питание\n### Обед\n"
            + eaten
            + " ккал\n## Короткая часть\n### Спорт и диета\nСуточнаяНормаКалорий:: "
            + limit
            + "\nСъеденоКалорий:: 9999\n");
  }
}
