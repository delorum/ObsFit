package ru.obsfit.ui;

import static ru.obsfit.ui.Ui.*;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import ru.obsfit.CalendarDay;
import ru.obsfit.VaultMarkdown;

/** A month grid that stays interactive while diary summaries are loading. */
public final class CalendarDialog {
  @FunctionalInterface
  public interface Loader {
    void load(YearMonth month, BiConsumer<LocalDate, CalendarDay> onDay) throws IOException;
  }

  private static final Locale RU = Locale.forLanguageTag("ru");
  private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("LLLL yyyy", RU);
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM uuuu", RU);
  private final Ui ui;
  private final ExecutorService executor;
  private final Loader loader;
  private final Consumer<LocalDate> select;
  private AlertDialog dialog;
  private LinearLayout grid;
  private TextView title, message;
  private YearMonth month;
  private LocalDate selected;
  private Future<?> pending;
  private int generation;

  public CalendarDialog(
      Ui ui, ExecutorService executor, Loader loader, Consumer<LocalDate> select) {
    this.ui = ui;
    this.executor = executor;
    this.loader = loader;
    this.select = select;
  }

  public void show(LocalDate date) {
    selected = date;
    var content = ui.column();
    content.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(6));
    var controls = ui.row();
    controls.addView(
        ui.navigation(false, "Предыдущий месяц", () -> showMonth(month.minusMonths(1))),
        ui.actionLayout(44, 48));
    title = ui.bold("", 18, INK);
    title.setGravity(Gravity.CENTER);
    ui.weighted(controls, title);
    controls.addView(
        ui.navigation(true, "Следующий месяц", () -> showMonth(month.plusMonths(1))),
        ui.actionLayout(44, 48));
    content.addView(controls);
    var weekdays = ui.row();
    for (String day : List.of("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")) {
      var label = ui.text(day, 12, MUTED);
      label.setGravity(Gravity.CENTER);
      weekdays.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    }
    content.addView(weekdays);
    grid = ui.column();
    content.addView(grid);
    message = ui.text("", 12, MUTED);
    message.setGravity(Gravity.CENTER);
    message.setMinLines(2);
    message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    content.addView(message);
    dialog =
        new MaterialAlertDialogBuilder(ui.activity)
            .setView(content)
            .setNegativeButton("Закрыть", null)
            .create();
    dialog.setOnDismissListener(ignored -> cancel());
    dialog.show();
    showMonth(YearMonth.from(date));
  }

  public void dismiss() {
    cancel();
    if (dialog != null) dialog.dismiss();
  }

  private void cancel() {
    generation++;
    if (pending != null) pending.cancel(true);
    pending = null;
  }

  private void showMonth(YearMonth next) {
    cancel();
    int request = generation;
    month = next;
    title.setText(next.format(MONTH));
    var buttons = buildGrid(next);
    message.setText("Загружаем калории…");
    pending =
        executor.submit(
            () -> {
              try {
                loader.load(
                    next,
                    (date, day) ->
                        ui.activity.runOnUiThread(
                            () -> {
                              if (!active(request)) return;
                              var button = buttons.remove(date);
                              if (button != null) mark(date, button, day);
                            }));
                ui.activity.runOnUiThread(
                    () -> {
                      if (!active(request)) return;
                      buttons.forEach((date, button) -> markMissing(date, button));
                      message.setText(
                          "Зелёный — ниже нормы · жёлтый — у нормы\n"
                              + "Красный — превышение или 0 ккал");
                    });
              } catch (IOException | RuntimeException error) {
                ui.activity.runOnUiThread(
                    () -> {
                      if (active(request)) message.setText("Не удалось загрузить калории за месяц");
                    });
              }
            });
  }

  private boolean active(int request) {
    return request == generation && dialog.isShowing() && !ui.activity.isDestroyed();
  }

  private Map<LocalDate, MaterialButton> buildGrid(YearMonth month) {
    grid.removeAllViews();
    Map<LocalDate, MaterialButton> buttons = new LinkedHashMap<>();
    int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
    for (int week = 0; week < 6; week++) {
      var row = ui.row();
      for (int weekday = 0; weekday < 7; weekday++) {
        int day = week * 7 + weekday - offset + 1;
        View cell;
        if (day < 1 || day > month.lengthOfMonth()) {
          cell = new View(ui.activity);
        } else {
          LocalDate date = month.atDay(day);
          var button =
              ui.button(
                  Integer.toString(day),
                  () -> {
                    dialog.dismiss();
                    select.accept(date);
                  });
          button.setPadding(0, 0, 0, 0);
          button.setInsetTop(0);
          button.setInsetBottom(0);
          button.setTextColor(MUTED);
          button.setBackgroundTintList(ColorStateList.valueOf(CARD));
          button.setCornerRadius(ui.dp(8));
          button.setContentDescription(date.format(DATE));
          if (date.equals(selected)) {
            button.setStrokeColor(ColorStateList.valueOf(ACCENT));
            button.setStrokeWidth(ui.dp(2));
          }
          buttons.put(date, button);
          cell = button;
        }
        var params = new LinearLayout.LayoutParams(0, ui.dp(40), 1);
        params.bottomMargin = ui.dp(4);
        row.addView(cell, params);
      }
      grid.addView(row);
    }
    return buttons;
  }

  private void markMissing(LocalDate date, MaterialButton button) {
    button.setContentDescription(date.format(DATE) + ", нет заметки");
  }

  private void mark(LocalDate date, MaterialButton button, CalendarDay day) {
    String description = date.format(DATE);
    int color =
        switch (day.status()) {
          case BELOW_LIMIT -> GREEN;
          case NEAR_LIMIT -> YELLOW;
          case OVER_LIMIT, UNLOGGED -> RED;
        };
    button.setTextColor(color);
    button.setContentDescription(
        description
            + ", "
            + VaultMarkdown.fmt(day.eaten())
            + " из "
            + VaultMarkdown.fmt(day.limit())
            + " килокалорий");
  }
}
