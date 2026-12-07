package cz.smoker.diary;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.NavigableMap;
import java.util.Optional;

final class MotivationStore {
    enum Tip {
        WALK,
        WATER,
        BREATH
    }

    enum Goal {
        NONE,
        AFTER_LUNCH,
        SMOKE_FREE
    }

    enum GoalStatus {
        NOT_STARTED,
        IN_PROGRESS,
        REACHED,
        INTERRUPTED,
        UNCONFIRMED
    }

    record Craving(Instant startedAt, Instant endsAt) {}

    record Day(
            Goal goal,
            GoalStatus goalStatus,
            long goalElapsedMinutes,
            int handledCravings,
            Optional<Comparison> comparison,
            Instant goalEndsAt) {}

    record Comparison(
            BigDecimal averageCount, BigDecimal fewerCount, Optional<BigDecimal> savingsHalere) {}

    private record LunchProgress(GoalStatus status, long minutes) {}

    private record GoalChoice(Goal goal, Instant lunchStartedAt) {}

    private static final Duration CRAVING_STEP = Duration.ofMinutes(10);
    private static final long LUNCH_GOAL_MINUTES = 60;
    private static final MathContext PRECISION = MathContext.DECIMAL128;

    private MotivationStore() {}

    static void createTables(SQLiteDatabase database) {
        database.execSQL(
                """
                CREATE TABLE motivation_settings (
                    singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
                    tip TEXT NOT NULL DEFAULT 'WALK'
                )
                """);
        database.execSQL("INSERT INTO motivation_settings (singleton) VALUES (1)");
        database.execSQL(
                """
                CREATE TABLE motivation_cravings (
                    id INTEGER PRIMARY KEY,
                    start_second INTEGER NOT NULL,
                    start_nano INTEGER NOT NULL,
                    deadline_ms INTEGER NOT NULL,
                    outcome TEXT NOT NULL DEFAULT 'ACTIVE',
                    handled_day INTEGER
                )
                """);
        database.execSQL(
                """
                CREATE UNIQUE INDEX motivation_one_active_craving
                    ON motivation_cravings(outcome) WHERE outcome = 'ACTIVE'
                """);
        database.execSQL(
                """
                CREATE INDEX motivation_handled_day
                    ON motivation_cravings(handled_day) WHERE handled_day IS NOT NULL
                """);
        database.execSQL(
                """
                CREATE TABLE motivation_goals (
                    day INTEGER PRIMARY KEY,
                    goal TEXT NOT NULL,
                    lunch_started_second INTEGER,
                    lunch_started_nano INTEGER
                )
                """);
    }

    static Tip tip(DiaryStore store) {
        try (Cursor cursor =
                store.getReadableDatabase()
                        .rawQuery(
                                "SELECT tip FROM motivation_settings WHERE singleton = 1", null)) {
            return cursor.moveToFirst() ? Tip.valueOf(cursor.getString(0)) : Tip.WALK;
        }
    }

    static void setTip(DiaryStore store, Tip tip) {
        ContentValues values = new ContentValues(1);
        values.put("tip", tip.name());
        store.getWritableDatabase().update("motivation_settings", values, "singleton = 1", null);
    }

    static Craving craving(DiaryStore store) {
        return activeCraving(store.getReadableDatabase());
    }

    static Craving startCraving(DiaryStore store, Instant now) {
        SQLiteDatabase database = store.getWritableDatabase();
        database.beginTransaction();
        try {
            Craving active = activeCraving(database);
            if (active == null) {
                Instant deadline = deadline(now);
                ContentValues values = new ContentValues(3);
                values.put("start_second", now.getEpochSecond());
                values.put("start_nano", now.getNano());
                values.put("deadline_ms", deadline.toEpochMilli());
                database.insertOrThrow("motivation_cravings", null, values);
                active = new Craving(now, deadline);
            }
            database.setTransactionSuccessful();
            return active;
        } finally {
            database.endTransaction();
        }
    }

    static Craving extendCraving(DiaryStore store, Instant now) {
        SQLiteDatabase database = store.getWritableDatabase();
        database.beginTransaction();
        try {
            Craving active = activeCraving(database);
            if (active != null) {
                Instant base = active.endsAt().isAfter(now) ? active.endsAt() : now;
                Instant end = deadline(base);
                ContentValues values = new ContentValues(1);
                values.put("deadline_ms", end.toEpochMilli());
                database.update("motivation_cravings", values, "outcome = 'ACTIVE'", null);
                active = new Craving(active.startedAt(), end);
            }
            database.setTransactionSuccessful();
            return active;
        } finally {
            database.endTransaction();
        }
    }

    static boolean finishCraving(DiaryStore store, Instant now) {
        ContentValues values = new ContentValues(2);
        values.put("outcome", "HANDLED");
        values.put("handled_day", dateAt(now).toEpochDay());
        return store.getWritableDatabase()
                        .update("motivation_cravings", values, "outcome = 'ACTIVE'", null)
                == 1;
    }

    // Called in the same transaction that writes the cigarette.
    static void interruptCraving(SQLiteDatabase database, Instant timestamp) {
        ContentValues values = new ContentValues(1);
        values.put("outcome", "INTERRUPTED");
        database.update(
                "motivation_cravings",
                values,
                """
                outcome = 'ACTIVE' AND
                (start_second < ? OR (start_second = ? AND start_nano <= ?))
                """,
                instantArgs(timestamp));
    }

    static Day day(DiaryStore store, LocalDate date, Instant now) {
        SQLiteDatabase database = store.getReadableDatabase();
        long day = date.toEpochDay();
        NavigableMap<Long, DiaryStore.DayTotals> days =
                store.readKnownDays(day - DiaryStore.BASELINE_DAYS, day);
        DiaryStore.DayTotals totals = days.getOrDefault(day, DiaryStore.DayTotals.UNKNOWN);
        GoalChoice choice = goalChoice(database, day);
        LunchProgress progress =
                switch (choice.goal()) {
                    case NONE -> new LunchProgress(GoalStatus.NOT_STARTED, 0);
                    case AFTER_LUNCH -> lunchProgress(database, choice.lunchStartedAt(), now);
                    case SMOKE_FREE -> new LunchProgress(smokeFreeStatus(totals, date, now), 0);
                };
        Instant goalEndsAt =
                choice.goal() == Goal.AFTER_LUNCH && progress.status() == GoalStatus.IN_PROGRESS
                        ? lunchDeadline(choice.lunchStartedAt())
                        : null;
        return new Day(
                choice.goal(),
                progress.status(),
                progress.minutes(),
                handledCravings(database, day),
                compare(days, day, totals),
                goalEndsAt);
    }

    static void setGoal(DiaryStore store, LocalDate date, Goal goal) {
        SQLiteDatabase database = store.getWritableDatabase();
        long day = date.toEpochDay();
        database.beginTransaction();
        try {
            ContentValues values = new ContentValues(2);
            values.put("goal", goal.name());
            if (database.update("motivation_goals", values, "day = ?", arguments(day)) == 0) {
                values.put("day", day);
                database.insertOrThrow("motivation_goals", null, values);
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    static boolean startLunchGoal(DiaryStore store, Instant now) {
        ContentValues values = new ContentValues(2);
        values.put("lunch_started_second", now.getEpochSecond());
        values.put("lunch_started_nano", now.getNano());
        return store.getWritableDatabase()
                        .update(
                                "motivation_goals",
                                values,
                                """
                                day = ? AND goal = 'AFTER_LUNCH' AND lunch_started_second IS NULL
                                """,
                                arguments(dateAt(now).toEpochDay()))
                == 1;
    }

    private static Craving activeCraving(SQLiteDatabase database) {
        try (Cursor cursor =
                database.rawQuery(
                        """
                        SELECT start_second, start_nano, deadline_ms FROM motivation_cravings
                        WHERE outcome = 'ACTIVE'
                        """,
                        null)) {
            return cursor.moveToFirst()
                    ? new Craving(instant(cursor), Instant.ofEpochMilli(cursor.getLong(2)))
                    : null;
        }
    }

    private static GoalChoice goalChoice(SQLiteDatabase database, long day) {
        try (Cursor cursor =
                database.rawQuery(
                        """
                        SELECT lunch_started_second, lunch_started_nano, goal FROM motivation_goals
                        WHERE day = ?
                        """,
                        arguments(day))) {
            return cursor.moveToFirst()
                    ? new GoalChoice(
                            Goal.valueOf(cursor.getString(2)),
                            cursor.isNull(0) ? null : instant(cursor))
                    : new GoalChoice(Goal.NONE, null);
        }
    }

    private static int handledCravings(SQLiteDatabase database, long day) {
        try (Cursor cursor =
                database.rawQuery(
                        "SELECT COUNT(*) FROM motivation_cravings WHERE handled_day = ?",
                        arguments(day))) {
            cursor.moveToFirst();
            return cursor.getInt(0);
        }
    }

    private static GoalStatus smokeFreeStatus(
            DiaryStore.DayTotals totals, LocalDate date, Instant now) {
        if (totals.count() > 0) return GoalStatus.INTERRUPTED;
        if (!date.isBefore(dateAt(now))) return GoalStatus.IN_PROGRESS;
        return totals.smokeFree() ? GoalStatus.REACHED : GoalStatus.UNCONFIRMED;
    }

    private static LunchProgress lunchProgress(
            SQLiteDatabase database, Instant start, Instant now) {
        if (start == null) return new LunchProgress(GoalStatus.NOT_STARTED, 0);
        Instant target = lunchDeadline(start);
        Instant end = now.isBefore(target) ? now : target;
        try (Cursor cursor =
                database.rawQuery(
                        """
                        SELECT epoch_second, nanosecond FROM entries
                        WHERE epoch_second >= ? AND
                              (epoch_second > ? OR nanosecond >= ?)
                        ORDER BY epoch_second, nanosecond LIMIT 1
                        """,
                        instantArgs(start))) {
            if (cursor.moveToFirst()) {
                Instant first = instant(cursor);
                if (!first.isAfter(end) && first.isBefore(target)) {
                    return new LunchProgress(
                            GoalStatus.INTERRUPTED, Duration.between(start, first).toMinutes());
                }
            }
        }
        if (!now.isBefore(target)) return new LunchProgress(GoalStatus.REACHED, LUNCH_GOAL_MINUTES);
        return new LunchProgress(
                GoalStatus.IN_PROGRESS, Math.max(0, Duration.between(start, now).toMinutes()));
    }

    private static Optional<Comparison> compare(
            NavigableMap<Long, DiaryStore.DayTotals> days, long day, DiaryStore.DayTotals totals) {
        var historical = days.headMap(day, false).values();
        if (historical.isEmpty() || (totals.count() == 0 && !totals.smokeFree())) {
            return Optional.empty();
        }
        long count = 0;
        BigDecimal cost = BigDecimal.ZERO;
        for (DiaryStore.DayTotals past : historical) {
            count += past.count();
            cost = cost.add(past.costHalere());
        }
        BigDecimal average =
                BigDecimal.valueOf(count).divide(BigDecimal.valueOf(historical.size()), PRECISION);
        BigDecimal fewer = average.subtract(BigDecimal.valueOf(totals.count()));
        Optional<BigDecimal> savings = Optional.empty();
        if (count > 0 && fewer.signum() > 0) {
            BigDecimal unit = cost.divide(BigDecimal.valueOf(count), PRECISION);
            savings = Optional.of(fewer.multiply(unit, PRECISION));
        }
        return Optional.of(new Comparison(average, fewer, savings));
    }

    private static Instant deadline(Instant base) {
        return base.plus(CRAVING_STEP).truncatedTo(ChronoUnit.MILLIS);
    }

    private static Instant lunchDeadline(Instant start) {
        return start.plus(LUNCH_GOAL_MINUTES, ChronoUnit.MINUTES);
    }

    private static Instant instant(Cursor cursor) {
        return Instant.ofEpochSecond(cursor.getLong(0), cursor.getInt(1));
    }

    private static LocalDate dateAt(Instant timestamp) {
        return timestamp.atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String[] instantArgs(Instant timestamp) {
        String second = Long.toString(timestamp.getEpochSecond());
        return new String[] {second, second, Integer.toString(timestamp.getNano())};
    }

    private static String[] arguments(long value) {
        return new String[] {Long.toString(value)};
    }
}
