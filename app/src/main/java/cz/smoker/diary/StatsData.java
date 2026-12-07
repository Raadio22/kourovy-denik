package cz.smoker.diary;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class StatsData {
    static final Locale LOCALE = Locale.forLanguageTag("cs-CZ");
    private static final DateTimeFormatter FULL_DATE = dateFormat("d. MMMM yyyy");
    private static final DateTimeFormatter DATE_WITHOUT_YEAR = dateFormat("d. MMMM");
    private static final DateTimeFormatter SHORT_DATE = dateFormat("d. M. yyyy");
    private static final DateTimeFormatter MONTH_TITLE = dateFormat("LLLL yyyy");
    private static final DateTimeFormatter MONTH_SHORT = dateFormat("LLL");
    private static final DateTimeFormatter WEEKDAY = dateFormat("EEEE d. M.");
    private static final String[] SHORT_WEEKDAYS = {"Po", "Út", "St", "Čt", "Pá", "So", "Ne"};

    enum Period {
        DAY("Den"),
        WEEK("Týden"),
        MONTH("Měsíc"),
        YEAR("Rok"),
        ALL("Celkem");

        final String label;

        Period(String label) {
            this.label = label;
        }

        LocalDate start(LocalDate date) {
            return switch (this) {
                case DAY, ALL -> date;
                case WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case MONTH -> date.withDayOfMonth(1);
                case YEAR -> date.withDayOfYear(1);
            };
        }

        LocalDate move(LocalDate start, int steps) {
            return switch (this) {
                case DAY -> start.plusDays(steps);
                case WEEK -> start.plusWeeks(steps);
                case MONTH -> start.plusMonths(steps);
                case YEAR -> start.plusYears(steps);
                case ALL -> start;
            };
        }

        String title(LocalDate first, LocalDate last) {
            return switch (this) {
                case DAY -> FULL_DATE.format(first);
                case WEEK -> formatWeek(first, last);
                case MONTH -> capitalize(MONTH_TITLE.format(first));
                case YEAR -> Integer.toString(first.getYear());
                case ALL -> "Celá doba";
            };
        }
    }

    enum Metric {
        COUNT("Cigarety"),
        COST("Útrata"),
        SAVINGS("Odhad úspor"),
        NICOTINE("Nikotin"),
        TAR("Dehet"),
        CO("Oxid uhelnatý");

        final String label;

        Metric(String label) {
            this.label = label;
        }

        boolean emission() {
            return this == NICOTINE || this == TAR || this == CO;
        }
    }

    record Bucket(
            String label,
            String axisLabel,
            long count,
            BigDecimal costHalere,
            long knownCount,
            SmokeProfile.Yield emissions,
            boolean observed,
            Optional<BigDecimal> savingsHalere) {
        double value(Metric metric) {
            return switch (metric) {
                case COUNT -> count;
                case COST -> costHalere.movePointLeft(2).doubleValue();
                case SAVINGS ->
                        savingsHalere.orElse(BigDecimal.ZERO).movePointLeft(2).doubleValue();
                case NICOTINE, TAR, CO -> emissionUg(metric) / 1000.0;
            };
        }

        boolean hasValue(Metric metric) {
            return switch (metric) {
                case COUNT, COST -> true;
                case SAVINGS -> savingsHalere.isPresent();
                case NICOTINE, TAR, CO -> emissionAvailable();
            };
        }

        long emissionUg(Metric metric) {
            return switch (metric) {
                case NICOTINE -> emissions.nicotineUg();
                case TAR -> emissions.tarUg();
                case CO -> emissions.carbonMonoxideUg();
                default ->
                        throw new IllegalArgumentException(
                                "Expected smoke emission metric: " + metric);
            };
        }

        boolean emissionAvailable() {
            return knownCount > 0 || (observed && count == 0);
        }
    }

    record Snapshot(
            String title,
            String dates,
            String grouping,
            long count,
            BigDecimal costHalere,
            int confirmedDays,
            int estimatedDays,
            BigDecimal savingsHalere,
            DiaryStore.EmissionTotals emissions,
            DiaryStore.EmissionBaseline baseline,
            List<Bucket> buckets) {}

    private enum Grouping {
        HOURS("Po hodinách"),
        DAYS("Po dnech"),
        MONTHS("Po měsících"),
        YEARS("Po letech");

        final String label;

        Grouping(String label) {
            this.label = label;
        }
    }

    private static final class Totals {
        long count;
        BigDecimal costHalere = BigDecimal.ZERO;
        int confirmedDays, estimatedDays;
        BigDecimal savingsHalere = BigDecimal.ZERO;
        long knownCount, nicotine, tar, carbonMonoxide;
        boolean observed;

        void add(long count, BigDecimal costHalere) {
            this.count += count;
            this.costHalere = this.costHalere.add(costHalere);
        }

        void addDay(DiaryStore.DaySummary day) {
            add(day.count(), day.costHalere());
            if (!day.smokeFree()) return;
            confirmedDays++;
            Optional<BigDecimal> estimate = day.savingsHalere();
            if (estimate.isPresent()) {
                estimatedDays++;
                savingsHalere = savingsHalere.add(estimate.get());
            }
        }

        void addEmissions(DiaryStore.EmissionTotals total, boolean observed) {
            this.observed |= observed;
            if (total == null) return;
            knownCount += total.knownCount();
            nicotine += total.emissions().nicotineUg();
            tar += total.emissions().tarUg();
            carbonMonoxide += total.emissions().carbonMonoxideUg();
        }

        Bucket bucket(String label, String axisLabel) {
            return new Bucket(
                    label,
                    axisLabel,
                    count,
                    costHalere,
                    knownCount,
                    new SmokeProfile.Yield(nicotine, tar, carbonMonoxide),
                    observed,
                    estimatedDays == 0 ? Optional.empty() : Optional.of(savingsHalere));
        }
    }

    private StatsData() {}

    static Snapshot load(DiaryStore store, Period period, LocalDate anchor, LocalDate today) {
        LocalDate first = period.start(anchor);
        LocalDate intervalEnd = today;
        String dates = "";
        if (period == Period.ALL) {
            LocalDate firstRecorded = store.firstDate();
            first = today;
            if (firstRecorded != null && !firstRecorded.isAfter(today)) {
                first = firstRecorded;
                dates = SHORT_DATE.format(first) + " – " + SHORT_DATE.format(today);
            }
        } else {
            intervalEnd = period.move(first, 1).minusDays(1);
        }
        LocalDate last = intervalEnd.isAfter(today) ? today : intervalEnd;
        List<DiaryStore.DaySummary> days = store.days(first, last);
        Totals totals = new Totals();
        for (DiaryStore.DaySummary day : days) {
            totals.addDay(day);
        }
        Grouping grouping = grouping(period, first, last);
        List<Bucket> buckets = Collections.emptyList();
        if (totals.count > 0 || totals.confirmedDays > 0) {
            buckets =
                    grouping == Grouping.HOURS
                            ? hourly(store.entries(first), days.get(0).smokeFree())
                            : groupDays(
                                    days,
                                    store.emissionsByDay(first, last),
                                    grouping,
                                    period,
                                    first,
                                    last);
        }
        return new Snapshot(
                period.title(first, intervalEnd),
                dates,
                grouping.label,
                totals.count,
                totals.costHalere,
                totals.confirmedDays,
                totals.estimatedDays,
                totals.savingsHalere,
                store.emissions(first, last),
                period == Period.DAY ? store.emissionBaseline(first) : null,
                buckets);
    }

    private static Grouping grouping(Period period, LocalDate first, LocalDate last) {
        return switch (period) {
            case DAY -> Grouping.HOURS;
            case WEEK, MONTH -> Grouping.DAYS;
            case YEAR -> Grouping.MONTHS;
            case ALL -> {
                if (ChronoUnit.DAYS.between(first, last) < 31) {
                    yield Grouping.DAYS;
                }
                long months =
                        ChronoUnit.MONTHS.between(YearMonth.from(first), YearMonth.from(last));
                yield months < 24 ? Grouping.MONTHS : Grouping.YEARS;
            }
        };
    }

    private static List<Bucket> hourly(List<DiaryStore.Entry> entries, boolean smokeFree) {
        List<Totals> hours = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            hours.add(new Totals());
            hours.get(hour).observed = smokeFree;
        }
        for (DiaryStore.Entry entry : entries) {
            int hour = entry.localTime().getHour();
            BigDecimal cost =
                    BigDecimal.valueOf(entry.priceHalere())
                            .divide(BigDecimal.valueOf(entry.packSize()), MathContext.DECIMAL128);
            hours.get(hour).add(1, cost);
            SmokeProfile.Yield yield = entry.emissions();
            hours.get(hour)
                    .addEmissions(
                            yield == null
                                    ? new DiaryStore.EmissionTotals(
                                            1, 0, new SmokeProfile.Yield(0, 0, 0))
                                    : new DiaryStore.EmissionTotals(1, 1, yield),
                            true);
        }
        List<Bucket> buckets = new ArrayList<>(24);
        for (int hour = 0; hour < hours.size(); hour++) {
            String label = String.format(LOCALE, "%02d:00–%02d:59", hour, hour);
            buckets.add(hours.get(hour).bucket(label, hour + " h"));
        }
        return buckets;
    }

    private static List<Bucket> groupDays(
            List<DiaryStore.DaySummary> days,
            Map<LocalDate, DiaryStore.EmissionTotals> emissions,
            Grouping grouping,
            Period period,
            LocalDate first,
            LocalDate last) {
        int yearCount = last.getYear() - first.getYear() + 1;
        int yearsPerBucket = (yearCount + 23) / 24;
        Map<LocalDate, Totals> groups = new LinkedHashMap<>();
        for (DiaryStore.DaySummary day : days) {
            LocalDate date = day.date();
            LocalDate key =
                    switch (grouping) {
                        case DAYS -> date;
                        case MONTHS -> date.withDayOfMonth(1);
                        case YEARS -> {
                            int offset = date.getYear() - first.getYear();
                            int bucketStart =
                                    first.getYear() + offset / yearsPerBucket * yearsPerBucket;
                            yield LocalDate.of(bucketStart, 1, 1);
                        }
                        case HOURS ->
                                throw new IllegalArgumentException(
                                        "Hourly grouping requires entries");
                    };
            Totals totals = groups.computeIfAbsent(key, ignored -> new Totals());
            totals.addDay(day);
            totals.addEmissions(emissions.get(date), day.count() > 0 || day.smokeFree());
        }
        List<Bucket> buckets = new ArrayList<>(groups.size());
        for (Map.Entry<LocalDate, Totals> group : groups.entrySet()) {
            LocalDate date = group.getKey();
            Totals totals = group.getValue();
            switch (grouping) {
                case DAYS -> buckets.add(dailyBucket(period, date, totals));
                case MONTHS -> {
                    String label = capitalize(MONTH_TITLE.format(date));
                    String axis = capitalize(MONTH_SHORT.format(date));
                    buckets.add(totals.bucket(label, axis));
                }
                case YEARS -> {
                    String axis = Integer.toString(date.getYear());
                    int endYear = Math.min(last.getYear(), date.getYear() + yearsPerBucket - 1);
                    String label = endYear == date.getYear() ? axis : axis + "–" + endYear;
                    buckets.add(totals.bucket(label, axis));
                }
                case HOURS ->
                        throw new IllegalArgumentException("Hourly grouping requires entries");
            }
        }
        return buckets;
    }

    private static Bucket dailyBucket(Period period, LocalDate date, Totals totals) {
        String label = capitalize(WEEKDAY.format(date));
        String axis =
                switch (period) {
                    case WEEK -> SHORT_WEEKDAYS[date.getDayOfWeek().getValue() - 1];
                    case ALL -> date.getDayOfMonth() + ". " + date.getMonthValue() + ".";
                    default -> date.getDayOfMonth() + ".";
                };
        return totals.bucket(label, axis);
    }

    private static String formatWeek(LocalDate first, LocalDate last) {
        if (first.getMonth() == last.getMonth()) {
            return first.getDayOfMonth() + ".–" + FULL_DATE.format(last);
        }
        DateTimeFormatter startFormat =
                first.getYear() == last.getYear() ? DATE_WITHOUT_YEAR : FULL_DATE;
        return startFormat.format(first) + " – " + FULL_DATE.format(last);
    }

    private static DateTimeFormatter dateFormat(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, LOCALE);
    }

    private static String capitalize(String label) {
        return label.substring(0, 1).toUpperCase(LOCALE) + label.substring(1);
    }
}
