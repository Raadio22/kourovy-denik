package cz.smoker.diary;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

public final class DiaryStore extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "smoker.db";
    private static final int DATABASE_VERSION = 5;
    private static final String INDEX_LATEST_ENTRY =
            "CREATE INDEX entries_by_instant ON entries(epoch_second DESC, nanosecond DESC)";
    private static final String EMISSION_TOTALS =
            """
            COUNT(*), COUNT(nicotine_ug), COALESCE(SUM(nicotine_ug), 0),
            COALESCE(SUM(tar_ug), 0), COALESCE(SUM(carbon_monoxide_ug), 0)
            """;
    static final int BASELINE_DAYS = 28;
    private static final MathContext MONEY_PRECISION = MathContext.DECIMAL128;

    public record Product(long id, String name, long priceHalere, int packSize, String profileId) {
        public Product(long id, String name, long priceHalere, int packSize) {
            this(id, name, priceHalere, packSize, null);
        }

        public SmokeProfile.Yield emissions() {
            SmokeProfile profile = SmokeProfile.find(profileId);
            return profile == null ? null : profile.emissions();
        }
    }

    public record Entry(
            long id,
            long productId,
            String productName,
            long priceHalere,
            int packSize,
            Instant timestamp,
            ZoneOffset recordedOffset,
            String profileId,
            SmokeProfile.Yield emissions) {
        public Entry(
                long id,
                long productId,
                String productName,
                long priceHalere,
                int packSize,
                Instant timestamp) {
            this(id, productId, productName, priceHalere, packSize, timestamp, null);
        }

        public Entry(
                long id,
                long productId,
                String productName,
                long priceHalere,
                int packSize,
                Instant timestamp,
                ZoneOffset recordedOffset) {
            this(
                    id,
                    productId,
                    productName,
                    priceHalere,
                    packSize,
                    timestamp,
                    recordedOffset,
                    null,
                    null);
        }

        public LocalTime localTime() {
            ZoneId zone = recordedOffset == null ? ZoneId.systemDefault() : recordedOffset;
            return timestamp.atZone(zone).toLocalTime();
        }
    }

    public record DaySummary(
            LocalDate date,
            int count,
            BigDecimal costHalere,
            boolean smokeFree,
            Optional<BigDecimal> savingsHalere) {}

    public record SavingsSummary(int confirmedDays, int estimatedDays, BigDecimal totalHalere) {}

    /** Emission sums are for the known subset of all recorded cigarettes. */
    public record EmissionTotals(long allCount, long knownCount, SmokeProfile.Yield emissions) {}

    /** Sum over completely documented days only, before dividing by their number. */
    public record EmissionBaseline(int days, SmokeProfile.Yield emissions) {}

    public DiaryStore(Context context) {
        super(context.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase database) {
        database.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase database) {
        database.execSQL(
                """
                CREATE TABLE products (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    price_halere INTEGER NOT NULL CHECK (price_halere >= 0),
                    pack_size INTEGER NOT NULL CHECK (pack_size > 0)
                )
                """);
        database.execSQL(
                """
                CREATE TABLE settings (
                    singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
                    active_product_id INTEGER REFERENCES products(id) ON DELETE SET NULL
                )
                """);
        database.execSQL("INSERT INTO settings (singleton) VALUES (1)");
        database.execSQL(
                """
                CREATE TABLE entries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    product_id INTEGER NOT NULL,
                    product_name TEXT NOT NULL,
                    price_halere INTEGER NOT NULL CHECK (price_halere >= 0),
                    pack_size INTEGER NOT NULL CHECK (pack_size > 0),
                    day INTEGER NOT NULL,
                    epoch_second INTEGER NOT NULL,
                    nanosecond INTEGER NOT NULL,
                    offset_seconds INTEGER
                )
                """);
        database.execSQL(
                """
                CREATE INDEX entries_by_day_time
                ON entries(day, epoch_second DESC, nanosecond DESC, id DESC)
                """);
        database.execSQL("CREATE TABLE smoke_free_days (day INTEGER PRIMARY KEY)");
        database.execSQL(INDEX_LATEST_ENTRY);
        MotivationStore.createTables(database);
        addEmissionColumns(database);
    }

    @Override
    public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        if (oldVersion == 1) {
            database.execSQL("ALTER TABLE entries ADD COLUMN offset_seconds INTEGER");
            oldVersion = 2;
        }
        if (oldVersion == 2 && newVersion >= 3) {
            database.execSQL(INDEX_LATEST_ENTRY);
            oldVersion = 3;
        }
        if (oldVersion == 3 && newVersion >= 4) {
            MotivationStore.createTables(database);
            oldVersion = 4;
        }
        if (oldVersion == 4 && newVersion >= 5) {
            addEmissionColumns(database);
            oldVersion = 5;
        }
        if (oldVersion != newVersion) {
            throw new IllegalStateException(
                    "Missing diary database migration " + oldVersion + " to " + newVersion);
        }
    }

    private static void addEmissionColumns(SQLiteDatabase database) {
        database.execSQL("ALTER TABLE products ADD COLUMN smoke_profile_id TEXT");
        database.execSQL("ALTER TABLE entries ADD COLUMN smoke_profile_id TEXT");
        database.execSQL("ALTER TABLE entries ADD COLUMN nicotine_ug INTEGER");
        database.execSQL("ALTER TABLE entries ADD COLUMN tar_ug INTEGER");
        database.execSQL("ALTER TABLE entries ADD COLUMN carbon_monoxide_ug INTEGER");
    }

    public List<Product> products() {
        List<Product> products = new ArrayList<>();
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                """
                                SELECT id, name, price_halere, pack_size, smoke_profile_id
                                FROM products ORDER BY name COLLATE NOCASE, id
                                """,
                                null)) {
            while (cursor.moveToNext()) {
                products.add(readProduct(cursor));
            }
        }
        return products;
    }

    public Product activeProduct() {
        return activeProduct(getReadableDatabase());
    }

    public Product createProduct(String name, long priceHalere, int packSize) {
        return createProduct(name, priceHalere, packSize, null);
    }

    public Product createProduct(String name, long priceHalere, int packSize, String profileId) {
        ContentValues values = productValues(name, priceHalere, packSize);
        setProfile(values, profileId);
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            long id = database.insertOrThrow("products", null, values);
            selectFallbackProduct(database);
            database.setTransactionSuccessful();
            return new Product(id, values.getAsString("name"), priceHalere, packSize, profileId);
        } finally {
            database.endTransaction();
        }
    }

    public Product updateProduct(long id, String name, long priceHalere, int packSize) {
        return updateProduct(id, productValues(name, priceHalere, packSize));
    }

    public Product updateProduct(
            long id, String name, long priceHalere, int packSize, String profileId) {
        ContentValues values = productValues(name, priceHalere, packSize);
        setProfile(values, profileId);
        return updateProduct(id, values);
    }

    private Product updateProduct(long id, ContentValues values) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            if (database.update("products", values, "id = ?", args(id)) == 0) {
                throw new IllegalArgumentException("Unknown product: " + id);
            }
            try (Cursor cursor =
                    database.rawQuery(
                            "SELECT id, name, price_halere, pack_size, smoke_profile_id FROM"
                                + " products WHERE id = ?",
                            args(id))) {
                cursor.moveToFirst();
                Product product = readProduct(cursor);
                database.setTransactionSuccessful();
                return product;
            }
        } finally {
            database.endTransaction();
        }
    }

    public void setActiveProduct(long id) {
        ContentValues values = new ContentValues(1);
        values.put("active_product_id", id);
        int updated =
                getWritableDatabase()
                        .update(
                                "settings",
                                values,
                                "singleton = 1 AND EXISTS (SELECT 1 FROM products WHERE id = ?)",
                                args(id));
        if (updated == 0) {
            throw new IllegalArgumentException("Unknown product: " + id);
        }
    }

    public boolean deleteProduct(long id) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            boolean deleted = database.delete("products", "id = ?", args(id)) > 0;
            if (deleted) {
                selectFallbackProduct(database);
            }
            database.setTransactionSuccessful();
            return deleted;
        } finally {
            database.endTransaction();
        }
    }

    public Entry addCigarette(Instant timestamp) {
        // Keep the calendar date where it was recorded even when the device changes time zones.
        ZonedDateTime recordedAt = timestamp.atZone(ZoneId.systemDefault());
        long day = recordedAt.toLocalDate().toEpochDay();
        ZoneOffset offset = recordedAt.getOffset();
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            Product product = activeProduct(database);
            if (product == null) {
                return null;
            }
            SmokeProfile.Yield emissions = product.emissions();
            ContentValues values = new ContentValues(12);
            values.put("product_id", product.id());
            values.put("product_name", product.name());
            values.put("price_halere", product.priceHalere());
            values.put("pack_size", product.packSize());
            values.put("day", day);
            values.put("epoch_second", timestamp.getEpochSecond());
            values.put("nanosecond", timestamp.getNano());
            values.put("offset_seconds", offset.getTotalSeconds());
            if (emissions != null) {
                values.put("smoke_profile_id", product.profileId());
                values.put("nicotine_ug", emissions.nicotineUg());
                values.put("tar_ug", emissions.tarUg());
                values.put("carbon_monoxide_ug", emissions.carbonMonoxideUg());
            }
            long id = database.insertOrThrow("entries", null, values);
            database.delete("smoke_free_days", "day = ?", args(day));
            MotivationStore.interruptCraving(database, timestamp);
            database.setTransactionSuccessful();
            return new Entry(
                    id,
                    product.id(),
                    product.name(),
                    product.priceHalere(),
                    product.packSize(),
                    timestamp,
                    offset,
                    emissions == null ? null : product.profileId(),
                    emissions);
        } finally {
            database.endTransaction();
        }
    }

    public boolean deleteEntry(long id) {
        return getWritableDatabase().delete("entries", "id = ?", args(id)) > 0;
    }

    public Instant lastCigarette() {
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT epoch_second, nanosecond FROM entries "
                                        + "ORDER BY epoch_second DESC, nanosecond DESC LIMIT 1",
                                null)) {
            return cursor.moveToFirst()
                    ? Instant.ofEpochSecond(cursor.getLong(0), cursor.getInt(1))
                    : null;
        }
    }

    public List<Entry> entries(LocalDate day) {
        List<Entry> entries = new ArrayList<>();
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                """
                                SELECT id, product_id, product_name, price_halere, pack_size,
                                       epoch_second, nanosecond, offset_seconds, smoke_profile_id,
                                       nicotine_ug, tar_ug, carbon_monoxide_ug
                                FROM entries WHERE day = ?
                                ORDER BY epoch_second DESC, nanosecond DESC, id DESC
                                """,
                                args(day.toEpochDay()))) {
            while (cursor.moveToNext()) {
                ZoneOffset offset =
                        cursor.isNull(7) ? null : ZoneOffset.ofTotalSeconds(cursor.getInt(7));
                entries.add(
                        new Entry(
                                cursor.getLong(0),
                                cursor.getLong(1),
                                cursor.getString(2),
                                cursor.getLong(3),
                                cursor.getInt(4),
                                Instant.ofEpochSecond(cursor.getLong(5), cursor.getInt(6)),
                                offset,
                                cursor.getString(8),
                                cursor.isNull(9) ? null : readYield(cursor, 9)));
            }
        }
        return entries;
    }

    public boolean setSmokeFree(LocalDate date, boolean confirmed) {
        long day = date.toEpochDay();
        SQLiteDatabase database = getWritableDatabase();
        if (!confirmed) {
            database.delete("smoke_free_days", "day = ?", args(day));
            return true;
        }

        database.beginTransaction();
        try (Cursor cursor =
                database.rawQuery("SELECT 1 FROM entries WHERE day = ? LIMIT 1", args(day))) {
            if (cursor.moveToFirst()) {
                return false;
            }
            ContentValues values = new ContentValues(1);
            values.put("day", day);
            database.insertWithOnConflict(
                    "smoke_free_days", null, values, SQLiteDatabase.CONFLICT_IGNORE);
            database.setTransactionSuccessful();
            return true;
        } finally {
            database.endTransaction();
        }
    }

    public LocalDate firstDate() {
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                """
                                SELECT MIN(day) FROM (
                                    SELECT MIN(day) AS day FROM entries
                                    UNION ALL
                                    SELECT MIN(day) AS day FROM smoke_free_days
                                )
                                """,
                                null)) {
            return cursor.moveToFirst() && !cursor.isNull(0)
                    ? LocalDate.ofEpochDay(cursor.getLong(0))
                    : null;
        }
    }

    public DaySummary day(LocalDate date) {
        return days(date, date).get(0);
    }

    public List<DaySummary> days(LocalDate first, LocalDate last) {
        long firstDay = first.toEpochDay();
        long lastDay = last.toEpochDay();
        if (lastDay < firstDay) {
            throw new IllegalArgumentException("End date precedes start date");
        }
        NavigableMap<Long, DayTotals> knownDays = readKnownDays(firstDay - BASELINE_DAYS, lastDay);
        List<DaySummary> result = new ArrayList<>();
        for (long day = firstDay; day <= lastDay; day++) {
            DayTotals totals = knownDays.getOrDefault(day, DayTotals.UNKNOWN);
            Optional<BigDecimal> estimate =
                    totals.smokeFree() ? savingsEstimate(knownDays, day) : Optional.empty();
            result.add(
                    new DaySummary(
                            LocalDate.ofEpochDay(day),
                            totals.count(),
                            totals.costHalere(),
                            totals.smokeFree(),
                            estimate));
        }
        return result;
    }

    public SavingsSummary totalSavings() {
        NavigableMap<Long, DayTotals> knownDays = readKnownDays(Long.MIN_VALUE, Long.MAX_VALUE);
        int confirmedDays = 0;
        int estimatedDays = 0;
        BigDecimal totalHalere = BigDecimal.ZERO;
        for (Map.Entry<Long, DayTotals> entry : knownDays.entrySet()) {
            if (!entry.getValue().smokeFree()) {
                continue;
            }
            confirmedDays++;
            Optional<BigDecimal> estimate = savingsEstimate(knownDays, entry.getKey());
            if (estimate.isPresent()) {
                estimatedDays++;
                totalHalere = totalHalere.add(estimate.get());
            }
        }
        return new SavingsSummary(confirmedDays, estimatedDays, totalHalere);
    }

    public EmissionTotals emissions(LocalDate first, LocalDate last) {
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT "
                                        + EMISSION_TOTALS
                                        + " FROM entries WHERE day BETWEEN ? AND ?",
                                dayBounds(first, last))) {
            cursor.moveToFirst();
            return readEmissionTotals(cursor, 0);
        }
    }

    public Map<LocalDate, EmissionTotals> emissionsByDay(LocalDate first, LocalDate last) {
        Map<LocalDate, EmissionTotals> days = new TreeMap<>();
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                "SELECT day, "
                                        + EMISSION_TOTALS
                                        + " FROM entries WHERE day BETWEEN ? AND ? GROUP BY day",
                                dayBounds(first, last))) {
            while (cursor.moveToNext()) {
                days.put(LocalDate.ofEpochDay(cursor.getLong(0)), readEmissionTotals(cursor, 1));
            }
        }
        return days;
    }

    public EmissionBaseline emissionBaseline(LocalDate date) {
        long day = date.toEpochDay();
        String first = Long.toString(day - BASELINE_DAYS);
        String last = Long.toString(day - 1);
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                """
SELECT COUNT(*), COALESCE(SUM(nicotine), 0),
       COALESCE(SUM(tar), 0), COALESCE(SUM(co), 0)
FROM (
    SELECT SUM(nicotine_ug) AS nicotine, SUM(tar_ug) AS tar,
           SUM(carbon_monoxide_ug) AS co
    FROM entries WHERE day BETWEEN ? AND ?
    GROUP BY day HAVING COUNT(*) = COUNT(nicotine_ug)
    UNION ALL
    SELECT 0, 0, 0 FROM smoke_free_days AS confirmed
    WHERE confirmed.day BETWEEN ? AND ?
      AND NOT EXISTS (SELECT 1 FROM entries WHERE day = confirmed.day)
)
""",
                                new String[] {first, last, first, last})) {
            cursor.moveToFirst();
            return new EmissionBaseline(cursor.getInt(0), readYield(cursor, 1));
        }
    }

    private static String[] dayBounds(LocalDate first, LocalDate last) {
        long firstDay = first.toEpochDay();
        long lastDay = last.toEpochDay();
        if (lastDay < firstDay) {
            throw new IllegalArgumentException("End date precedes start date");
        }
        return new String[] {Long.toString(firstDay), Long.toString(lastDay)};
    }

    private static EmissionTotals readEmissionTotals(Cursor cursor, int firstColumn) {
        return new EmissionTotals(
                cursor.getLong(firstColumn),
                cursor.getLong(firstColumn + 1),
                readYield(cursor, firstColumn + 2));
    }

    private static SmokeProfile.Yield readYield(Cursor cursor, int firstColumn) {
        return new SmokeProfile.Yield(
                cursor.getLong(firstColumn),
                cursor.getLong(firstColumn + 1),
                cursor.getLong(firstColumn + 2));
    }

    private static ContentValues productValues(String name, long priceHalere, int packSize) {
        String normalizedName = Objects.requireNonNull(name, "name").trim();
        if (normalizedName.isEmpty() || priceHalere < 0 || packSize <= 0) {
            throw new IllegalArgumentException("Invalid product");
        }
        ContentValues values = new ContentValues(3);
        values.put("name", normalizedName);
        values.put("price_halere", priceHalere);
        values.put("pack_size", packSize);
        return values;
    }

    private static void setProfile(ContentValues values, String profileId) {
        if (profileId != null && SmokeProfile.find(profileId) == null) {
            throw new IllegalArgumentException("Unknown smoke profile: " + profileId);
        }
        values.put("smoke_profile_id", profileId);
    }

    private static Product activeProduct(SQLiteDatabase database) {
        try (Cursor cursor =
                database.rawQuery(
                        """
SELECT products.id, products.name, products.price_halere, products.pack_size, products.smoke_profile_id
FROM settings JOIN products ON products.id = settings.active_product_id
WHERE settings.singleton = 1
""",
                        null)) {
            return cursor.moveToFirst() ? readProduct(cursor) : null;
        }
    }

    private static Product readProduct(Cursor cursor) {
        return new Product(
                cursor.getLong(0),
                cursor.getString(1),
                cursor.getLong(2),
                cursor.getInt(3),
                cursor.getString(4));
    }

    private static void selectFallbackProduct(SQLiteDatabase database) {
        database.execSQL(
                """
UPDATE settings SET active_product_id = (SELECT id FROM products ORDER BY id LIMIT 1)
WHERE singleton = 1 AND active_product_id IS NULL
""");
    }

    NavigableMap<Long, DayTotals> readKnownDays(long firstDay, long lastDay) {
        Map<Long, DayAccumulator> days = new HashMap<>();
        String[] bounds = {
            Long.toString(firstDay),
            Long.toString(lastDay),
            Long.toString(firstDay),
            Long.toString(lastDay)
        };
        try (Cursor cursor =
                getReadableDatabase()
                        .rawQuery(
                                """
                                SELECT day, pack_size, price_halere, COUNT(*) FROM entries
                                WHERE day BETWEEN ? AND ? GROUP BY day, pack_size, price_halere
                                UNION ALL
                                SELECT day, 0, 0, 0 FROM smoke_free_days WHERE day BETWEEN ? AND ?
                                """,
                                bounds)) {
            while (cursor.moveToNext()) {
                DayAccumulator day =
                        days.computeIfAbsent(cursor.getLong(0), key -> new DayAccumulator());
                int count = cursor.getInt(3);
                if (count == 0) {
                    day.smokeFree = true;
                } else {
                    day.add(cursor.getInt(1), cursor.getLong(2), count);
                }
            }
        }
        NavigableMap<Long, DayTotals> result = new TreeMap<>();
        days.forEach((day, accumulator) -> result.put(day, accumulator.totals()));
        return result;
    }

    private static Optional<BigDecimal> savingsEstimate(
            NavigableMap<Long, DayTotals> knownDays, long day) {
        var baseline = knownDays.subMap(day - BASELINE_DAYS, true, day, false).values();
        if (baseline.isEmpty()) {
            return Optional.empty();
        }
        BigDecimal cost = BigDecimal.ZERO;
        for (DayTotals totals : baseline) {
            cost = cost.add(totals.costHalere());
        }
        return Optional.of(cost.divide(BigDecimal.valueOf(baseline.size()), MONEY_PRECISION));
    }

    private static String[] args(long value) {
        return new String[] {Long.toString(value)};
    }

    record DayTotals(int count, BigDecimal costHalere, boolean smokeFree) {
        static final DayTotals UNKNOWN = new DayTotals(0, BigDecimal.ZERO, false);
    }

    private static final class DayAccumulator {
        private final Map<Integer, BigDecimal> priceTotalsByPackSize = new HashMap<>();
        private int count;
        private boolean smokeFree;

        private void add(int packSize, long priceHalere, int entries) {
            count += entries;
            BigDecimal priceTotal =
                    BigDecimal.valueOf(priceHalere).multiply(BigDecimal.valueOf(entries));
            priceTotalsByPackSize.merge(packSize, priceTotal, BigDecimal::add);
        }

        private DayTotals totals() {
            BigDecimal costHalere = BigDecimal.ZERO;
            for (Map.Entry<Integer, BigDecimal> entry : priceTotalsByPackSize.entrySet()) {
                BigDecimal cost =
                        entry.getValue()
                                .divide(BigDecimal.valueOf(entry.getKey()), MONEY_PRECISION);
                costHalere = costHalere.add(cost);
            }
            return new DayTotals(count, costHalere, count == 0 && smokeFree);
        }
    }
}
