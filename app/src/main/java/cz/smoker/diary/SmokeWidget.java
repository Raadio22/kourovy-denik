package cz.smoker.diary;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.DataSetObservable;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One-tap entry and independently configured home-screen summaries. */
public class SmokeWidget extends AppWidgetProvider {
    // Both the widget receiver and visible activities run on the application's main thread.
    static final DataSetObservable entryChanges = new DataSetObservable();
    static final String CRAVING_ACTION = "cz.smoker.diary.action.CRAVING";
    private static final int ROOMY_WIDTH = 220;
    private static final int ROOMY_HEIGHT = 170;
    private static final String ADD = "cz.smoker.diary.widget.ADD";
    private static final String MIDNIGHT = "cz.smoker.diary.widget.MIDNIGHT";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(
            Context context, AppWidgetManager manager, int id, Bundle options) {
        refresh(context);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        WidgetOptions.delete(context, ids);
    }

    @Override
    public void onRestored(Context context, int[] oldIds, int[] newIds) {
        WidgetOptions.restore(context, oldIds, newIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (ADD.equals(action)) {
            boolean added;
            try (DiaryStore store = new DiaryStore(context)) {
                added = store.addCigarette(Instant.now()) != null;
            }
            refresh(context);
            // The active product can disappear between rendering and the tap.
            if (added) {
                entryChanges.notifyChanged();
            } else {
                try {
                    openActivity(context, true).send();
                } catch (PendingIntent.CanceledException ignored) {
                    // A subsequent tap on the refreshed widget opens settings.
                }
            }
        } else if (MIDNIGHT.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            refresh(context);
        }
    }

    @Override
    public void onDisabled(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(midnightIntent(context));
    }

    /** Re-read persistent data and update every placed instance. */
    public static void refresh(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        ComponentName provider = new ComponentName(app, SmokeWidget.class);
        int[] ids = manager.getAppWidgetIds(provider);
        WidgetOptions.initialize(app, ids);
        if (ids.length == 0) return;

        Instant now = Instant.now();
        ZoneId zone = ZoneId.systemDefault();
        LocalDate date = now.atZone(zone).toLocalDate();
        Summary summary;
        try (DiaryStore store = new DiaryStore(app)) {
            summary = summary(store, date, now);
        }
        PendingIntent open = openActivity(app, false);
        PendingIntent add = summary.hasProduct() ? addIntent(app) : openActivity(app, true);
        PendingIntent craving = cravingIntent(app);
        for (int id : ids) {
            int mask = WidgetOptions.load(app, id);
            PendingIntent configure = configureIntent(app, id);
            RemoteViews compact = view(app, summary, mask, false, open, add, craving, configure);
            RemoteViews display;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Map<SizeF, RemoteViews> variants = new HashMap<>();
                variants.put(new SizeF(180, 110), compact);
                variants.put(
                        new SizeF(ROOMY_WIDTH, ROOMY_HEIGHT),
                        view(app, summary, mask, true, open, add, craving, configure));
                display = new RemoteViews(variants);
            } else {
                Bundle options = manager.getAppWidgetOptions(id);
                boolean widePortrait =
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= ROOMY_WIDTH
                                && options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                                        >= ROOMY_HEIGHT;
                boolean wideLandscape =
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) >= ROOMY_WIDTH
                                && options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                                        >= ROOMY_HEIGHT;
                if (widePortrait || wideLandscape) {
                    RemoteViews roomy =
                            view(app, summary, mask, true, open, add, craving, configure);
                    display =
                            widePortrait && wideLandscape
                                    ? roomy
                                    : new RemoteViews(
                                            wideLandscape ? roomy : compact,
                                            widePortrait ? roomy : compact);
                } else {
                    display = compact;
                }
            }
            manager.updateAppWidget(id, display);
        }
        Instant next = date.plusDays(1).atStartOfDay(zone).toInstant();
        if (summary.last() != null && summary.last().isAfter(now) && summary.last().isBefore(next))
            next = summary.last();
        Instant goalEndsAt = summary.motivation().goalEndsAt();
        if (goalEndsAt != null && goalEndsAt.isAfter(now) && goalEndsAt.isBefore(next)) {
            next = goalEndsAt;
        }
        scheduleUpdate(app, next);
    }

    static void initializeOptions(Context context) {
        ComponentName provider = new ComponentName(context, SmokeWidget.class);
        WidgetOptions.initialize(
                context, AppWidgetManager.getInstance(context).getAppWidgetIds(provider));
    }

    private record Summary(
            int day,
            int week,
            int month,
            String cost,
            Instant last,
            Instant now,
            boolean hasProduct,
            MotivationStore.Day motivation,
            boolean cravingActive) {}

    private static Summary summary(DiaryStore store, LocalDate date, Instant now) {
        LocalDate monday = StatsData.Period.WEEK.start(date);
        LocalDate monthStart = StatsData.Period.MONTH.start(date);
        int week = 0;
        int month = 0;
        List<DiaryStore.DaySummary> days =
                store.days(monday.isBefore(monthStart) ? monday : monthStart, date);
        for (DiaryStore.DaySummary day : days) {
            if (!day.date().isBefore(monday)) week += day.count();
            if (!day.date().isBefore(monthStart)) month += day.count();
        }
        DiaryStore.DaySummary today = days.get(days.size() - 1);
        return new Summary(
                today.count(),
                week,
                month,
                Ui.money(today.costHalere()),
                store.lastCigarette(),
                now,
                store.activeProduct() != null,
                MotivationStore.day(store, date, now),
                MotivationStore.craving(store) != null);
    }

    private static RemoteViews view(
            Context app,
            Summary summary,
            int mask,
            boolean roomy,
            PendingIntent open,
            PendingIntent add,
            PendingIntent craving,
            PendingIntent configure) {
        RemoteViews views =
                WidgetView.build(
                        app,
                        mask,
                        summary.day(),
                        summary.week(),
                        summary.month(),
                        summary.cost(),
                        summary.last(),
                        summary.now(),
                        summary.motivation(),
                        summary.cravingActive(),
                        roomy);
        views.setOnClickPendingIntent(R.id.widget_root, open);
        views.setOnClickPendingIntent(R.id.widget_add, add);
        views.setOnClickPendingIntent(R.id.widget_craving, craving);
        views.setOnClickPendingIntent(R.id.widget_configure, configure);
        return views;
    }

    private static PendingIntent cravingIntent(Context context) {
        Intent intent =
                new Intent(CRAVING_ACTION)
                        .setClassName(context, "cz.smoker.diary.WidgetCraving")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                context,
                2,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent configureIntent(Context context, int id) {
        Intent intent =
                new Intent(context, WidgetSettingsActivity.class)
                        .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        return PendingIntent.getActivity(
                context,
                id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openActivity(Context context, boolean products) {
        Intent intent =
                new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra("open_products", products);
        return PendingIntent.getActivity(
                context,
                products ? 1 : 0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent addIntent(Context context) {
        Intent intent = new Intent(context, SmokeWidget.class).setAction(ADD);
        return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent midnightIntent(Context context) {
        Intent intent = new Intent(context, SmokeWidget.class).setAction(MIDNIGHT);
        return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleUpdate(Context context, Instant when) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        // Inexact alarms can be delayed by Android's battery management.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC, when.toEpochMilli(), midnightIntent(context));
    }
}
