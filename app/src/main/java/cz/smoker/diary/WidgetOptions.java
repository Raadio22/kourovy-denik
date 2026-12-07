package cz.smoker.diary;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

final class WidgetOptions {
    static final int DAY = 1, WEEK = 2, MONTH = 4, COST = 8, ELAPSED = 16;
    static final int GOAL = 32;
    private static final int PRE_MOTIVATION = DAY | WEEK | MONTH | COST | ELAPSED;
    private static final int DEFAULT = ELAPSED | GOAL;
    private static final int ALL = PRE_MOTIVATION | GOAL;
    private static final String DEFAULTS_MIGRATED = "motivation_defaults_migrated";

    private WidgetOptions() {}

    static void initialize(Context context, int[] ids) {
        SharedPreferences prefs = preferences(context);
        if (prefs.getBoolean(DEFAULTS_MIGRATED, false)) return;
        SharedPreferences.Editor edit = prefs.edit();
        // Before motivation, missing preferences meant all five statistics were enabled.
        if (ids.length > 0 && installedAsUpdate(context)) {
            for (int id : ids) {
                if (!prefs.contains(key(id))) edit.putInt(key(id), PRE_MOTIVATION);
            }
        }
        edit.putBoolean(DEFAULTS_MIGRATED, true).apply();
    }

    static int load(Context context, int id) {
        return preferences(context).getInt(key(id), DEFAULT) & ALL;
    }

    static void save(Context context, int id, int mask) {
        preferences(context).edit().putInt(key(id), mask & ALL).apply();
    }

    static void delete(Context context, int[] ids) {
        SharedPreferences.Editor edit = preferences(context).edit();
        for (int id : ids) edit.remove(key(id));
        edit.apply();
    }

    static void restore(Context context, int[] oldIds, int[] newIds) {
        if (oldIds.length != newIds.length) return;

        SharedPreferences prefs = preferences(context);
        SharedPreferences.Editor edit = prefs.edit();
        for (int oldId : oldIds) edit.remove(key(oldId));
        // Staged edits leave the source values readable even when ID sets overlap.
        for (int i = 0; i < oldIds.length; i++) {
            int mask = prefs.getInt(key(oldIds[i]), DEFAULT) & ALL;
            edit.putInt(key(newIds[i]), mask);
        }
        edit.apply();
    }

    private static boolean installedAsUpdate(Context context) {
        try {
            PackageInfo app =
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return app.lastUpdateTime != app.firstInstallTime;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("widget_options", Context.MODE_PRIVATE);
    }

    private static String key(int id) {
        return "widget_" + id;
    }
}
