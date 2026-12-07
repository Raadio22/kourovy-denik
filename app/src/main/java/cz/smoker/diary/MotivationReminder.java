package cz.smoker.diary;

import android.Manifest;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** One opt-in reminder at a local time chosen by the user. */
public final class MotivationReminder extends BroadcastReceiver {
    static final String OPEN = "cz.smoker.diary.action.MOTIVATION";
    static final int REQUEST = 320;
    private static final String ALARM = "cz.smoker.diary.action.DAILY_REMINDER";
    private static final String CHANNEL = "motivation_daily";
    private static final int NOTIFICATION_ID = 321;
    private static final int TOKEN_FLAGS =
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Ui.CS);

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE);
    }

    static String label(Context context) {
        int minute = prefs(context).getInt("minute", -1);
        if (minute < 0) return "Vypnutá";
        String time = LocalTime.ofSecondOfDay(minute * 60L).format(CLOCK);
        return canNotify(context) ? "Denně kolem " + time : time + " · oznámení zablokována";
    }

    static void edit(MainActivity screen) {
        int saved = prefs(screen).getInt("minute", -1);
        if (saved >= 0 && !canNotify(screen)) {
            new AlertDialog.Builder(screen)
                    .setTitle("Připomínka je ztišená")
                    .setMessage("Povol oznámení Kouřového deníku v nastavení telefonu.")
                    .setPositiveButton("Nastavení oznámení", (d, w) -> openSettings(screen))
                    .setNeutralButton("Vypnout připomínku", (d, w) -> disable(screen))
                    .setNegativeButton("Zavřít", null)
                    .show();
            return;
        }
        int minute = saved >= 0 ? saved : 13 * 60;
        TimePickerDialog picker =
                new TimePickerDialog(
                        screen,
                        (v, hour, min) -> {
                            createChannel(screen);
                            prefs(screen).edit().putInt("minute", hour * 60 + min).apply();
                            schedule(screen);
                            screen.changed();
                            if (Build.VERSION.SDK_INT >= 33
                                    && screen.checkSelfPermission(
                                                    Manifest.permission.POST_NOTIFICATIONS)
                                            != PackageManager.PERMISSION_GRANTED) {
                                screen.requestPermissions(
                                        new String[] {Manifest.permission.POST_NOTIFICATIONS},
                                        REQUEST);
                            } else if (!canNotify(screen)) {
                                edit(screen);
                            }
                        },
                        minute / 60,
                        minute % 60,
                        true);
        picker.setTitle("Čas denní připomínky");
        if (saved >= 0)
            picker.setButton(AlertDialog.BUTTON_NEUTRAL, "Vypnout", (d, w) -> disable(screen));
        picker.show();
    }

    static void onPermissionResult(MainActivity screen) {
        if (!canNotify(screen)) screen.toast("Připomínku můžeš povolit v nastavení oznámení.");
    }

    private static void openSettings(MainActivity screen) {
        NotificationManager notifications = screen.getSystemService(NotificationManager.class);
        boolean channel = notifications.areNotificationsEnabled();
        Intent settings =
                new Intent(
                                channel
                                        ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                                        : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, screen.getPackageName());
        if (channel) settings.putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL);
        screen.startActivity(settings);
    }

    private static void createChannel(Context context) {
        context.getSystemService(NotificationManager.class)
                .createNotificationChannel(
                        new NotificationChannel(
                                CHANNEL,
                                "Denní připomínka",
                                NotificationManager.IMPORTANCE_DEFAULT));
    }

    private static boolean canNotify(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled()
                && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private static void disable(MainActivity screen) {
        prefs(screen).edit().remove("minute").apply();
        cancelAlarm(screen);
        screen.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        screen.changed();
    }

    private static Intent alarmIntent(Context context) {
        return new Intent(context, MotivationReminder.class).setAction(ALARM);
    }

    private static PendingIntent existingAlarm(Context context) {
        return PendingIntent.getBroadcast(
                context, 0, alarmIntent(context), TOKEN_FLAGS | PendingIntent.FLAG_NO_CREATE);
    }

    private static void cancelAlarm(Context context) {
        PendingIntent existing = existingAlarm(context);
        if (existing != null) {
            context.getSystemService(AlarmManager.class).cancel(existing);
            existing.cancel();
        }
    }

    static void ensureScheduled(Context context) {
        if (prefs(context).getInt("minute", -1) >= 0 && existingAlarm(context) == null)
            schedule(context);
    }

    private static void schedule(Context context) {
        cancelAlarm(context);
        SharedPreferences prefs = prefs(context);
        int minute = prefs.getInt("minute", -1);
        if (minute < 0) return;
        ZonedDateTime now = ZonedDateTime.now();
        LocalTime time = LocalTime.ofSecondOfDay(minute * 60L);
        LocalDate day = now.toLocalDate();
        ZonedDateTime when = day.atTime(time).atZone(now.getZone());
        if (!when.isAfter(now) || prefs.getLong("delivered", Long.MIN_VALUE) == day.toEpochDay())
            when = day.plusDays(1).atTime(time).atZone(now.getZone());
        Intent intent =
                alarmIntent(context)
                        .putExtra("day", when.toLocalDate().toEpochDay())
                        .putExtra("minute", minute);
        PendingIntent pending = PendingIntent.getBroadcast(context, 0, intent, TOKEN_FLAGS);
        context.getSystemService(AlarmManager.class)
                .setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, when.toInstant().toEpochMilli(), pending);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ALARM.equals(intent.getAction())) {
            SharedPreferences prefs = prefs(context);
            long day = LocalDate.now(ZoneId.systemDefault()).toEpochDay();
            if (prefs.getInt("minute", -1) >= 0
                    && prefs.getInt("minute", -1) == intent.getIntExtra("minute", -2)
                    && day == intent.getLongExtra("day", Long.MIN_VALUE)
                    && prefs.getLong("delivered", Long.MIN_VALUE) != day
                    && canNotify(context)) {
                Intent open =
                        new Intent(context, MainActivity.class)
                                .setAction(OPEN)
                                .addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK
                                                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                Notification note =
                        new Notification.Builder(context, CHANNEL)
                                .setSmallIcon(R.drawable.i_leaf)
                                .setContentTitle("Chvilka pro tvůj dnešní cíl")
                                .setContentText(
                                        "Otevři motivaci a podívej se, jak se ti dnes daří.")
                                .setAutoCancel(true)
                                .setContentIntent(
                                        PendingIntent.getActivity(
                                                context,
                                                NOTIFICATION_ID,
                                                open,
                                                PendingIntent.FLAG_IMMUTABLE
                                                        | PendingIntent.FLAG_UPDATE_CURRENT))
                                .build();
                if (Build.VERSION.SDK_INT < 33
                        || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                == PackageManager.PERMISSION_GRANTED) {
                    context.getSystemService(NotificationManager.class)
                            .notify(NOTIFICATION_ID, note);
                    prefs.edit().putLong("delivered", day).apply();
                }
            }
        }
        schedule(context);
    }
}
