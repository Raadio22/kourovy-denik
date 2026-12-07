package cz.smoker.diary;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import static cz.smoker.diary.Ui.CHAMPAGNE;
import static cz.smoker.diary.Ui.INK;
import static cz.smoker.diary.Ui.MUTED;
import static cz.smoker.diary.Ui.PAPER;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;

public final class StatsPage {
    private final Context context;
    private final DiaryStore store;
    private final NumberFormat numberFormat = NumberFormat.getIntegerInstance(StatsData.LOCALE);
    private final NumberFormat currencyFormat = NumberFormat.getCurrencyInstance(StatsData.LOCALE);
    private final EnumMap<StatsData.Period, Button> periodButtons =
            new EnumMap<>(StatsData.Period.class);
    private EnumSet<StatsData.Metric> visibleMetrics = EnumSet.allOf(StatsData.Metric.class);
    private List<StatsData.Metric> chartMetrics;

    private StatsData.Period period = StatsData.Period.MONTH;
    private LocalDate anchor;
    private int selectedBucket;

    private StatsData.Snapshot snapshot;
    private Button previous;
    private Button next;
    private TextView dateTitle;
    private TextView range;
    private TextView count;
    private TextView cost;
    private TextView grouping;
    private EmissionCard emissionCard;
    private StatsChart chart;
    private TextView emptyChart;
    private Button chartOptions;
    private LinearLayout bucketDetail;
    private Button earlierBucket;
    private Button laterBucket;
    private TextView bucketLabel;
    private LinearLayout bucketValues;
    private TextView bucketCoverage;
    private TextView savingsValue;
    private TextView savingsStatus;
    private TextView savingsMethod;

    public StatsPage(Context context, DiaryStore store) {
        this.context = context;
        this.store = store;
        currencyFormat.setMinimumFractionDigits(0);
        currencyFormat.setMaximumFractionDigits(2);
        currencyFormat.setRoundingMode(RoundingMode.HALF_UP);
    }

    public View build() {
        LinearLayout root = Ui.col(context);
        root.setPadding(dp(20), dp(18), dp(20), dp(28));
        root.setBackgroundColor(PAPER);
        root.addView(heading("Statistiky", 36));

        HorizontalScrollView picker = buildPeriodPicker();
        addBlock(root, picker, 14);
        addBlock(root, buildDateNavigation(), 12);
        range = text("", 13, MUTED);
        range.setGravity(Gravity.CENTER_HORIZONTAL);
        addBlock(root, range, 0);
        addBlock(root, buildChart(), 12);
        addBlock(root, heading("Souhrn období", 20), 20);
        addBlock(root, buildTotals(), 8);
        emissionCard = new EmissionCard(context);
        addBlock(root, emissionCard, 14);
        addBlock(root, buildSavings(), 14);

        refreshPeriod();
        Button selected = periodButtons.get(period);
        picker.post(
                () -> {
                    if (selected.getRight() > picker.getWidth()) {
                        picker.scrollTo(selected.getRight() - picker.getWidth(), 0);
                    }
                });
        return root;
    }

    private HorizontalScrollView buildPeriodPicker() {
        HorizontalScrollView picker = new HorizontalScrollView(context);
        picker.setFillViewport(true);
        picker.setHorizontalScrollBarEnabled(false);
        LinearLayout choices = Ui.row(context);
        picker.addView(choices, new ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        for (StatsData.Period option : StatsData.Period.values()) {
            Button button = button(option.label, 14);
            button.setOnClickListener(
                    view -> {
                        if (option != period) {
                            period = option;
                            anchor = null;
                            refreshPeriod();
                        }
                    });
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1);
            if (option != StatsData.Period.DAY) {
                params.setMarginStart(dp(4));
            }
            choices.addView(button, params);
            periodButtons.put(option, button);
        }
        return picker;
    }

    private LinearLayout buildDateNavigation() {
        LinearLayout navigation = Ui.row(context);
        previous = arrow("‹", "Předchozí období", -1);
        navigation.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));

        dateTitle = text("", 18, INK);
        bold(dateTitle);
        dateTitle.setGravity(Gravity.CENTER);
        dateTitle.setPadding(dp(5), 0, dp(5), 0);
        dateTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        navigation.addView(dateTitle, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));

        next = arrow("›", "Následující období", 1);
        navigation.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return navigation;
    }

    private LinearLayout buildTotals() {
        LinearLayout totals = Ui.row(context);
        totals.setGravity(Gravity.TOP);
        count = text("", 27, INK);
        cost = text("", 27, INK);
        LinearLayout countCard = metric("Počet cigaret", count, StatsChart.COUNT);
        LinearLayout costCard = metric("Útrata", cost, StatsChart.SPENDING);
        float fontScale = context.getResources().getConfiguration().fontScale;
        int width = context.getResources().getConfiguration().screenWidthDp;
        if (fontScale > 1.3f || (width < 360 && fontScale > 1.1f)) {
            totals.setOrientation(LinearLayout.VERTICAL);
            addBlock(totals, countCard, 0);
            addBlock(totals, costCard, 8);
        } else {
            totals.addView(countCard, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, MATCH_PARENT, 1);
            params.setMarginStart(dp(8));
            totals.addView(costCard, params);
        }
        return totals;
    }

    private LinearLayout metric(String label, TextView value, int accent) {
        LinearLayout card = card(Ui.SURFACE);
        View mark = new View(context);
        mark.setBackground(Ui.bg(accent, 3, context));
        card.addView(mark, new LinearLayout.LayoutParams(dp(24), dp(4)));
        addBlock(card, text(label, 14, MUTED), 8);
        bold(value);
        addBlock(card, value, 2);
        return card;
    }

    private LinearLayout buildChart() {
        LinearLayout card = card(Ui.SURFACE);
        LinearLayout header = Ui.row(context);
        header.addView(heading("Vývoj v čase", 21), Ui.weight());
        chartOptions = button("Údaje", 14);
        chartOptions.setContentDescription("Zobrazené údaje grafu");
        chartOptions.setOnClickListener(view -> chooseChartMetrics());
        header.addView(chartOptions);
        card.addView(header);
        grouping = text("", 13, MUTED);
        addBlock(card, grouping, 4);
        chart = new StatsChart(context, this::selectBucket);
        addBlock(card, chart, 10);
        emptyChart = text("", 15, MUTED);
        addBlock(card, emptyChart, 8);

        bucketDetail = Ui.col(context);
        bucketDetail.setBackground(Ui.bg(Ui.SAND, 12, context));
        Ui.pad(bucketDetail, 8, 6);
        LinearLayout navigation = Ui.row(context);
        earlierBucket = bucketArrow("‹", "Předchozí úsek grafu", -1);
        navigation.addView(earlierBucket);
        bucketLabel = heading("", 16);
        bucketLabel.setGravity(Gravity.CENTER);
        bucketLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        navigation.addView(bucketLabel, Ui.weight());
        laterBucket = bucketArrow("›", "Následující úsek grafu", 1);
        navigation.addView(laterBucket);
        bucketDetail.addView(navigation);
        bucketValues = Ui.col(context);
        Ui.pad(bucketValues, 8, 0);
        bucketDetail.addView(bucketValues);
        bucketCoverage = text("", 13, MUTED);
        Ui.pad(bucketCoverage, 8, 4);
        addBlock(bucketDetail, bucketCoverage, 2);
        addBlock(card, bucketDetail, 6);
        return card;
    }

    private Button bucketArrow(String symbol, String description, int offset) {
        Button arrow = button(symbol, 25);
        arrow.setContentDescription(description);
        arrow.setBackground(ripple(Ui.SAND, 16));
        arrow.setOnClickListener(view -> selectBucket(selectedBucket + offset));
        return arrow;
    }

    private void chooseChartMetrics() {
        EnumSet<StatsData.Metric> pending = EnumSet.copyOf(visibleMetrics);
        List<StatsData.Metric> options = new ArrayList<>(periodMetrics());
        String[] names = new String[options.size()];
        boolean[] checked = new boolean[options.size()];
        for (int i = 0; i < options.size(); i++) {
            names[i] = options.get(i).label;
            checked[i] = pending.contains(options.get(i));
        }
        new AlertDialog.Builder(context)
                .setTitle("Zobrazené údaje grafu")
                .setMultiChoiceItems(
                        names,
                        checked,
                        (dialog, which, enabled) -> {
                            if (enabled) pending.add(options.get(which));
                            else pending.remove(options.get(which));
                        })
                .setNegativeButton("Zrušit", null)
                .setPositiveButton(
                        "Použít",
                        (dialog, which) -> {
                            visibleMetrics = pending;
                            refreshChart();
                        })
                .show();
    }

    private EnumSet<StatsData.Metric> periodMetrics() {
        EnumSet<StatsData.Metric> applicable = EnumSet.allOf(StatsData.Metric.class);
        if (period == StatsData.Period.DAY) applicable.remove(StatsData.Metric.SAVINGS);
        return applicable;
    }

    private LinearLayout buildSavings() {
        LinearLayout card = card(Ui.SAND);
        card.addView(heading("Odhad úspor", 21));
        savingsValue = text("", 27, INK);
        bold(savingsValue);
        addBlock(card, savingsValue, 4);
        savingsStatus = text("", 14, INK);
        addBlock(card, savingsStatus, 4);
        savingsMethod =
                text("Odhad vychází z evidovaných útrat v předchozích až 28 dnech.", 13, MUTED);
        addBlock(card, savingsMethod, 4);
        return card;
    }

    private void refreshPeriod() {
        LocalDate today = LocalDate.now();
        if (anchor != null && anchor.isAfter(today)) {
            anchor = null;
        }
        LocalDate selected = anchor == null ? today : anchor;
        snapshot = StatsData.load(store, period, selected, today);
        for (StatsData.Period option : StatsData.Period.values()) {
            setSelection(periodButtons.get(option), option == period, CHAMPAGNE);
        }
        int arrowVisibility = period == StatsData.Period.ALL ? View.GONE : View.VISIBLE;
        previous.setVisibility(arrowVisibility);
        next.setVisibility(arrowVisibility);
        next.setEnabled(period.start(selected).isBefore(period.start(today)));
        next.setBackground(ripple(next.isEnabled() ? CHAMPAGNE : PAPER, 24));
        next.setTextColor(next.isEnabled() ? INK : 0xff837769);
        dateTitle.setText(snapshot.title());
        range.setText(snapshot.dates());
        range.setVisibility(snapshot.dates().isEmpty() ? View.GONE : View.VISIBLE);
        count.setText(numberFormat.format(snapshot.count()));
        cost.setText(money(snapshot.costHalere()));
        emissionCard.bind(
                snapshot.emissions(),
                snapshot.confirmedDays(),
                snapshot.baseline(),
                period == StatsData.Period.DAY && selected.equals(today));
        List<StatsData.Bucket> buckets = snapshot.buckets();
        selectedBucket = buckets.size() - 1;
        while (selectedBucket > 0 && !buckets.get(selectedBucket).observed()) {
            selectedBucket--;
        }
        refreshChart();
        refreshSavings();
    }

    private void refreshChart() {
        EnumSet<StatsData.Metric> metrics = periodMetrics();
        metrics.retainAll(visibleMetrics);
        chartMetrics = new ArrayList<>(metrics);
        boolean hasData = !snapshot.buckets().isEmpty();
        boolean show = hasData && !chartMetrics.isEmpty();
        grouping.setText(
                snapshot.grouping() + " · Klepnutím vybereš úsek. Každý řádek má vlastní měřítko.");
        chartOptions.setVisibility(hasData ? View.VISIBLE : View.GONE);
        grouping.setVisibility(show ? View.VISIBLE : View.GONE);
        chart.setVisibility(show ? View.VISIBLE : View.GONE);
        bucketDetail.setVisibility(show ? View.VISIBLE : View.GONE);
        emptyChart.setText(
                hasData
                        ? "V nabídce Údaje vyber, co chceš zobrazit."
                        : "V tomto období zatím nemáš žádný záznam.");
        emptyChart.setVisibility(show ? View.GONE : View.VISIBLE);
        if (show) {
            chart.setValues(snapshot.buckets(), chartMetrics);
            selectBucket(selectedBucket);
        }
    }

    private void selectBucket(int index) {
        List<StatsData.Bucket> buckets = snapshot.buckets();
        if (index < 0 || index >= buckets.size()) return;
        selectedBucket = index;
        chart.select(index);
        StatsData.Bucket bucket = buckets.get(index);
        bucketLabel.setText(bucket.label());
        setBucketArrow(earlierBucket, index > 0);
        setBucketArrow(laterBucket, index + 1 < buckets.size());
        bucketValues.removeAllViews();
        LinearLayout row = null;
        int columns = context.getResources().getConfiguration().fontScale > 1.4f ? 1 : 2;
        for (int i = 0; i < chartMetrics.size(); i++) {
            if (i % columns == 0) {
                row = Ui.row(context);
                row.setGravity(Gravity.TOP);
                addBlock(bucketValues, row, 5);
            }
            StatsData.Metric metric = chartMetrics.get(i);
            LinearLayout value = Ui.col(context);
            value.setPadding(0, 0, dp(4), 0);
            value.addView(Ui.bold(context, metric.label, 13, StatsChart.color(metric)));
            Ui.space(value, 2);
            value.addView(Ui.bold(context, formattedValue(bucket, metric), 16, INK));
            row.addView(value, Ui.weight());
        }
        if (columns == 2 && chartMetrics.size() % 2 == 1) {
            row.addView(new View(context), Ui.weight());
        }
        String coverage = "";
        if (!bucket.observed()) {
            coverage = "Úsek bez záznamu.";
        } else if (chartMetrics.stream().anyMatch(StatsData.Metric::emission)) {
            coverage =
                    bucket.count() == 0
                            ? "Potvrzený den bez cigarety."
                            : "Laboratorní emise · parametry u "
                                    + numberFormat.format(bucket.knownCount())
                                    + " z "
                                    + numberFormat.format(bucket.count())
                                    + " cigaret.";
        }
        bucketCoverage.setText(coverage);
        bucketCoverage.setVisibility(coverage.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void setBucketArrow(Button arrow, boolean enabled) {
        arrow.setEnabled(enabled);
        arrow.setTextColor(enabled ? INK : 0xff837769);
    }

    private String formattedValue(StatsData.Bucket bucket, StatsData.Metric metric) {
        if (!bucket.hasValue(metric)) return "—";
        return switch (metric) {
            case COUNT -> numberFormat.format(bucket.count()) + " ks";
            case COST -> money(bucket.costHalere());
            case SAVINGS -> money(bucket.savingsHalere().get());
            case NICOTINE, TAR, CO -> EmissionCard.mg(bucket.emissionUg(metric));
        };
    }

    private void refreshSavings() {
        int confirmed = snapshot.confirmedDays();
        int estimated = snapshot.estimatedDays();
        savingsValue.setVisibility(estimated > 0 ? View.VISIBLE : View.GONE);
        savingsValue.setText(money(snapshot.savingsHalere()));
        savingsMethod.setVisibility(estimated > 0 ? View.VISIBLE : View.GONE);
        if (confirmed == 0) {
            savingsStatus.setText("V tomto období nejsou potvrzené dny bez kouření.");
        } else if (estimated == 0) {
            savingsStatus.setText(
                    "Potvrzené dny bez kouření · "
                            + numberFormat.format(confirmed)
                            + "\nK odhadu zatím chybí dřívější záznamy.");
        } else {
            savingsStatus.setText(
                    "Dny zahrnuté do odhadu · "
                            + numberFormat.format(estimated)
                            + " z "
                            + numberFormat.format(confirmed)
                            + " potvrzených dnů bez kouření");
        }
    }

    private Button arrow(String symbol, String description, int direction) {
        Button button = button(symbol, 28);
        button.setPadding(0, 0, 0, 0);
        button.setContentDescription(description);
        button.setBackground(ripple(CHAMPAGNE, 24));
        button.setOnClickListener(
                view -> {
                    LocalDate today = LocalDate.now();
                    LocalDate current = period.start(today);
                    LocalDate start = anchor == null ? current : period.start(anchor);
                    LocalDate moved = period.move(start, direction);
                    anchor = moved.isBefore(current) ? moved : null;
                    refreshPeriod();
                });
        return button;
    }

    private Button button(String label, int size) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(size);
        button.setTextColor(INK);
        button.setAllCaps(false);
        button.setLetterSpacing(0);
        button.setMinWidth(0);
        button.setMinimumWidth(dp(48));
        button.setMinHeight(0);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setStateListAnimator(null);
        button.setGravity(Gravity.CENTER);
        button.setBackground(ripple(PAPER, 14));
        bold(button);
        return button;
    }

    private void setSelection(Button button, boolean selected, int marker) {
        button.setSelected(selected);
        button.setTextColor(selected ? INK : MUTED);
        button.setBackground(ripple(selected ? marker : PAPER, 14));
    }

    private LinearLayout card(int color) {
        LinearLayout card = Ui.col(context);
        card.setBackground(Ui.bg(color, 18, context));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        return card;
    }

    private void addBlock(LinearLayout layout, View view, int topMargin) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.topMargin = dp(topMargin);
        layout.addView(view, params);
    }

    private TextView text(String label, int size, int color) {
        return Ui.text(context, label, size, color);
    }

    private TextView heading(String label, int size) {
        TextView view = text(label, size, INK);
        bold(view);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setAccessibilityHeading(true);
        }
        return view;
    }

    private void bold(TextView view) {
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    }

    private RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(
                ColorStateList.valueOf(Ui.PRESSED), Ui.bg(color, radius, context), null);
    }

    private String money(BigDecimal halere) {
        return currencyFormat.format(halere.movePointLeft(2));
    }

    private int dp(float value) {
        return Ui.dp(context, value);
    }
}
