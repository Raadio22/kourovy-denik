package cz.smoker.diary;

import android.content.Context;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.Duration;
import java.time.Instant;

/** Builds the display for one home-screen widget instance. */
final class WidgetView {
    private WidgetView() {}

    static RemoteViews build(
            Context context,
            int mask,
            int today,
            int week,
            int month,
            String todayCost,
            Instant last,
            Instant now,
            MotivationStore.Day motivation,
            boolean cravingActive,
            boolean roomy) {
        RemoteViews views =
                new RemoteViews(
                        context.getPackageName(),
                        roomy ? R.layout.widget_diary_roomy : R.layout.widget_diary);
        boolean day = (mask & WidgetOptions.DAY) != 0;
        boolean weekly = (mask & WidgetOptions.WEEK) != 0;
        boolean monthly = (mask & WidgetOptions.MONTH) != 0;
        boolean cost = (mask & WidgetOptions.COST) != 0;
        boolean elapsed = (mask & WidgetOptions.ELAPSED) != 0;
        boolean goal = (mask & WidgetOptions.GOAL) != 0;

        visible(views, R.id.widget_counts, day || weekly || monthly);
        visible(views, R.id.widget_day_group, day);
        visible(views, R.id.widget_week_group, weekly);
        visible(views, R.id.widget_month_group, monthly);
        views.setTextViewText(R.id.widget_day_value, String.valueOf(today));
        views.setTextViewText(R.id.widget_week_value, String.valueOf(week));
        views.setTextViewText(R.id.widget_month_value, String.valueOf(month));
        visible(views, R.id.widget_cost, cost);
        views.setTextViewText(R.id.widget_cost, context.getString(R.string.widget_cost, todayCost));
        views.setTextViewText(
                R.id.widget_since_label,
                context.getString(roomy ? R.string.widget_since_roomy : R.string.widget_since));
        if (roomy) {
            int[] labels = {
                R.id.widget_cost,
                R.id.widget_since_label,
                R.id.widget_elapsed,
                R.id.widget_elapsed_empty,
                R.id.widget_goal
            };
            for (int id : labels) views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, 14);
            int spacing = Math.round(4 * context.getResources().getDisplayMetrics().density);
            views.setViewPadding(R.id.widget_cost, 0, spacing, 0, 0);
            views.setViewPadding(R.id.widget_elapsed_group, 0, spacing, 0, 0);
            views.setViewPadding(R.id.widget_goal, 0, spacing, 0, 0);
        }
        visible(views, R.id.widget_elapsed_group, elapsed);
        visible(views, R.id.widget_goal, goal);
        visible(views, R.id.widget_empty, !(day || weekly || monthly || cost || elapsed || goal));
        views.setTextViewText(R.id.widget_goal, goalText(context, motivation));
        int cravingLabel = cravingActive ? R.string.widget_craving_active : R.string.widget_craving;
        views.setTextViewText(R.id.widget_craving, context.getString(cravingLabel));
        views.setContentDescription(
                R.id.widget_craving,
                context.getString(
                        cravingActive ? R.string.widget_craving_active_desc : cravingLabel));

        boolean validLast = last != null && !last.isAfter(now);
        visible(views, R.id.widget_elapsed, validLast);
        visible(views, R.id.widget_elapsed_empty, !validLast);
        if (validLast) {
            long duration;
            try {
                duration = Duration.between(last, now).toMillis();
            } catch (ArithmeticException overflow) {
                duration = Long.MAX_VALUE / 2;
            }
            duration = Math.min(duration, Long.MAX_VALUE / 2);
            views.setChronometer(
                    R.id.widget_elapsed, SystemClock.elapsedRealtime() - duration, null, elapsed);
        } else {
            views.setChronometer(R.id.widget_elapsed, SystemClock.elapsedRealtime(), null, false);
            views.setTextViewText(
                    R.id.widget_elapsed_empty,
                    context.getString(
                            last == null ? R.string.widget_no_last : R.string.widget_future_last));
        }
        return views;
    }

    private static String goalText(Context context, MotivationStore.Day day) {
        return switch (day.goal()) {
            case NONE -> context.getString(R.string.widget_goal_none);
            case AFTER_LUNCH ->
                    switch (day.goalStatus()) {
                        case IN_PROGRESS -> context.getString(R.string.widget_goal_lunch_running);
                        case REACHED -> context.getString(R.string.widget_goal_lunch_reached);
                        case INTERRUPTED ->
                                context.getString(
                                        R.string.widget_goal_lunch_interrupted,
                                        day.goalElapsedMinutes());
                        default -> context.getString(R.string.widget_goal_lunch);
                    };
            case SMOKE_FREE ->
                    context.getString(
                            switch (day.goalStatus()) {
                                case REACHED -> R.string.widget_goal_smoke_free_reached;
                                case INTERRUPTED -> R.string.widget_goal_smoke_free_interrupted;
                                case UNCONFIRMED -> R.string.widget_goal_smoke_free_unconfirmed;
                                default -> R.string.widget_goal_smoke_free;
                            });
        };
    }

    private static void visible(RemoteViews views, int id, boolean show) {
        views.setViewVisibility(id, show ? View.VISIBLE : View.GONE);
    }
}
