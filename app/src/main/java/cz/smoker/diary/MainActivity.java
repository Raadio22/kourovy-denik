package cz.smoker.diary;

import static cz.smoker.diary.Ui.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.DataSetObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class MainActivity extends Activity {
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("EEEE d. MMMM yyyy", CS);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", CS);
    private DiaryStore store;
    private StatsPage stats;
    private ProductsPage products;
    private MotivationPage motivation;
    private LocalDate selected = LocalDate.now(), lastToday = selected;
    private int tab;
    private ScrollView scroll;
    private LinearLayout nav;
    private BodyCard bodyCard;
    private Instant lastCigarette;
    private boolean resumed;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::refreshElapsed;
    private final DataSetObserver widgetChanges =
            new DataSetObserver() {
                @Override
                public void onChanged() {
                    render();
                }
            };
    private final BroadcastReceiver dateChanges =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    render();
                }
            };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        SmokeWidget.initializeOptions(this);
        store = new DiaryStore(this);
        stats = new StatsPage(this, store);
        products = new ProductsPage(this, store);
        motivation = new MotivationPage(this, store);
        if (state != null) {
            tab = state.getInt("tab");
            selected = LocalDate.ofEpochDay(state.getLong("selected"));
            lastToday = LocalDate.ofEpochDay(state.getLong("lastToday"));
        } else {
            tab = destination(getIntent());
            if (isCravingTap(getIntent())
                    && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
                beginWidgetCraving();
            }
        }
        LinearLayout shell = col(this);
        shell.setBackgroundColor(PAPER);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            shell.setOnApplyWindowInsetsListener(
                    (v, insets) -> {
                        android.graphics.Insets edges =
                                insets.getInsets(
                                        android.view.WindowInsets.Type.systemBars()
                                                | android.view.WindowInsets.Type.displayCutout());
                        v.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                        return insets;
                    });
        }
        FrameLayout top = new FrameLayout(this);
        LinearLayout brand = row(this);
        pad(brand, 20, 0);
        ImageView mark = icon(this, R.drawable.i_smoke, SURFACE, 6);
        mark.setBackground(bg(BRONZE, 10, this));
        brand.addView(mark, dp(this, 33), dp(this, 33));
        space(brand, 10);
        TextView name = bold(this, "Kouřový deník", 20, INK);
        name.setLetterSpacing(-0.025f);
        brand.addView(name);
        top.addView(brand, new FrameLayout.LayoutParams(MATCH, MATCH));
        shell.addView(top, MATCH, dp(this, 62));
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        shell.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        shell.addView(divider, MATCH, dp(this, 1));
        nav = row(this);
        nav.setBackgroundColor(SURFACE);
        pad(nav, 8, 4);
        shell.addView(nav, MATCH, WRAP);
        setContentView(shell);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(dateChanges, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(dateChanges, filter);
        SmokeWidget.entryChanges.registerObserver(widgetChanges);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        MotivationReminder.ensureScheduled(this);
        render();
    }

    @Override
    protected void onPause() {
        resumed = false;
        timer.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onStop() {
        SmokeWidget.entryChanges.unregisterObserver(widgetChanges);
        unregisterReceiver(dateChanges);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (bodyCard != null) bodyCard.close();
        store.close();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putLong("selected", selected.toEpochDay());
        out.putLong("lastToday", lastToday.toEpochDay());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        selected = LocalDate.now();
        if (isCravingTap(intent)) beginWidgetCraving();
        navigate(destination(intent));
    }

    private boolean isCravingTap(Intent intent) {
        return SmokeWidget.CRAVING_ACTION.equals(intent.getAction())
                && intent.getComponent() != null
                && "cz.smoker.diary.WidgetCraving".equals(intent.getComponent().getClassName());
    }

    private int destination(Intent intent) {
        if (isCravingTap(intent) || MotivationReminder.OPEN.equals(intent.getAction())) return 3;
        return intent.getBooleanExtra("open_products", false) ? 2 : 0;
    }

    private void beginWidgetCraving() {
        MotivationStore.startCraving(store, Instant.now());
        SmokeWidget.refresh(this);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == MotivationReminder.REQUEST) {
            MotivationReminder.onPermissionResult(this);
            render();
        }
    }

    void navigate(int dest) {
        tab = dest;
        scroll.scrollTo(0, 0);
        render();
    }

    void changed() {
        SmokeWidget.refresh(this);
        render();
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void render() {
        LocalDate today = LocalDate.now();
        if (selected.equals(lastToday) || selected.isAfter(today)) selected = today;
        lastToday = today;
        timer.removeCallbacks(tick);
        if (bodyCard != null) {
            View card = bodyCard.view();
            if (card.getParent() instanceof ViewGroup parent) parent.removeView(card);
            if (tab != 0 || !selected.equals(today)) {
                bodyCard.close();
                bodyCard = null;
            }
        }
        int position = scroll.getScrollY();
        scroll.removeAllViews();
        View page =
                switch (tab) {
                    case 1 -> stats.build();
                    case 2 -> products.build();
                    case 3 -> motivation.build();
                    default -> diaryPage();
                };
        scroll.addView(page, new ScrollView.LayoutParams(MATCH, WRAP));
        scroll.post(() -> scroll.scrollTo(0, position));
        nav.removeAllViews();
        navItem(0, R.drawable.i_book, "Deník");
        navItem(3, R.drawable.i_leaf, "Motivace");
        navItem(1, R.drawable.i_stats, "Statistiky");
        navItem(2, R.drawable.i_pack, "Moje cigarety");
        if (tab == 3) refreshElapsed();
    }

    private void refreshElapsed() {
        Instant now = Instant.now();
        if (tab == 3) motivation.tick(now);
        else if (bodyCard != null) bodyCard.update(lastCigarette, now);
        if (resumed && (tab == 3 || (bodyCard != null && lastCigarette != null))) {
            timer.postDelayed(tick, 1000);
        }
    }

    private void navItem(int index, int resource, String label) {
        boolean active = tab == index;
        LinearLayout item = col(this);
        item.setGravity(Gravity.CENTER);
        item.setMinimumHeight(dp(this, 56));
        click(item, Color.TRANSPARENT, 16, v -> navigate(index));
        item.setContentDescription(label);
        item.setSelected(active);
        ImageView image = icon(this, resource, active ? INK : MUTED, 4);
        if (active) image.setBackground(bg(CHAMPAGNE, 18, this));
        item.addView(image, dp(this, 53), dp(this, 29));
        space(item, 2);
        TextView caption = bold(this, label, 12, active ? INK : MUTED);
        caption.setGravity(Gravity.CENTER);
        item.addView(caption);
        nav.addView(item, weight());
    }

    private View diaryPage() {
        DiaryStore.DaySummary day = store.day(selected);
        DiaryStore.Product product = store.activeProduct();
        boolean today = selected.equals(LocalDate.now());
        LinearLayout page = col(this);
        pad(page, 20, 10);
        LinearLayout title = row(this);
        TextView heading = text(this, today ? "Dnešní přehled" : "Denní přehled", 32, INK);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setLetterSpacing(-0.045f);
        title.addView(heading, weight());
        title.addView(
                iconButton(this, R.drawable.i_calendar, "Vybrat datum", v -> pickDate()),
                dp(this, 48),
                dp(this, 48));
        page.addView(title);

        LinearLayout dates = row(this);
        String date = selected.format(DATE);
        TextView dayLabel =
                text(this, date.substring(0, 1).toUpperCase(CS) + date.substring(1), 15, MUTED);
        click(dayLabel, Color.TRANSPARENT, 8, v -> pickDate());
        dayLabel.setMinimumHeight(dp(this, 44));
        dates.addView(dayLabel, weight());
        dates.addView(
                iconButton(
                        this,
                        R.drawable.i_left,
                        "Předchozí den",
                        v -> select(selected.minusDays(1))),
                dp(this, 44),
                dp(this, 44));
        ImageView next =
                iconButton(
                        this,
                        R.drawable.i_right,
                        "Následující den",
                        v -> select(selected.plusDays(1)));
        next.setEnabled(!today);
        next.setAlpha(today ? 0.25f : 1f);
        dates.addView(next, dp(this, 44), dp(this, 44));
        page.addView(dates);
        space(page, 8);
        page.addView(hero(day, product, today));
        space(page, 14);
        if (today) {
            if (bodyCard == null) bodyCard = new BodyCard(this);
            lastCigarette = store.lastCigarette();
            refreshElapsed();
            page.addView(bodyCard.view());
            space(page, 14);
        }
        if (day.count() == 0) {
            page.addView(smokeFree(day));
            space(page, 14);
        }
        if (!today) {
            View review = motivation.review(selected);
            if (review != null) {
                page.addView(review);
                space(page, 14);
            }
        }

        LinearLayout section = row(this);
        section.addView(bold(this, "Záznamy dne", 21, INK), weight());
        TextView manual = bold(this, "Zapsat čas", 14, INK);
        pad(manual, 10, 10);
        manual.setMinimumHeight(dp(this, 44));
        click(manual, SAND, 12, v -> recordAtTime(product));
        section.addView(manual);
        page.addView(section);
        space(page, 10);
        List<DiaryStore.Entry> entries = store.entries(selected);
        LinearLayout history = col(this);
        history.setBackground(bg(SURFACE, 18, this));
        if (entries.isEmpty()) {
            LinearLayout empty = row(this);
            pad(empty, 16, 19);
            ImageView time = icon(this, R.drawable.i_clock, MUTED, 8);
            time.setBackground(bg(SAND, 12, this));
            empty.addView(time, dp(this, 38), dp(this, 38));
            space(empty, 12);
            empty.addView(
                    text(
                            this,
                            day.smokeFree()
                                    ? "Den je označený jako nekuřácký."
                                    : "Zatím žádná zapsaná cigareta.",
                            14,
                            MUTED),
                    weight());
            history.addView(empty);
        } else {
            for (DiaryStore.Entry e : entries) {
                if (history.getChildCount() > 0) {
                    View line = new View(this);
                    line.setBackgroundColor(SAND);
                    history.addView(line, MATCH, dp(this, 1));
                }
                history.addView(entryRow(e));
            }
        }
        page.addView(history);
        space(page, 16);
        return page;
    }

    private View hero(DiaryStore.DaySummary day, DiaryStore.Product product, boolean today) {
        FrameLayout card = new FrameLayout(this);
        card.setBackgroundResource(R.drawable.amber_panel);
        card.setClipToOutline(true);
        card.addView(
                new DayArtwork(this),
                new FrameLayout.LayoutParams(
                        dp(this, 132), dp(this, 108), Gravity.TOP | Gravity.END));
        LinearLayout body = col(this);
        pad(body, 20, 20);
        TextView label = bold(this, "DENNÍ SOUČET", 11, INK);
        label.setLetterSpacing(0.13f);
        body.addView(label);
        space(body, 5);
        LinearLayout number = row(this);
        number.setGravity(Gravity.BOTTOM);
        TextView count = bold(this, Integer.toString(day.count()), 54, INK);
        count.setLetterSpacing(-0.055f);
        number.addView(count);
        space(number, 8);
        TextView unit =
                text(
                        this,
                        day.count() == 1
                                ? "cigareta"
                                : day.count() >= 2 && day.count() <= 4 ? "cigarety" : "cigaret",
                        17,
                        INK);
        unit.setPadding(0, 0, 0, dp(this, 7));
        number.addView(unit);
        body.addView(number);
        space(body, 11);
        LinearLayout cost = row(this);
        cost.addView(text(this, "Prokouřeno", 14, INK));
        space(cost, 8);
        cost.addView(bold(this, money(day.costHalere()), 18, INK));
        body.addView(cost);
        space(body, 16);
        if (product != null) {
            TextView current = text(this, "Aktivní krabička  ·  " + product.name(), 13, INK);
            current.setMaxLines(1);
            current.setEllipsize(TextUtils.TruncateAt.END);
            click(current, Color.TRANSPARENT, 8, v -> navigate(2));
            body.addView(current);
            space(body, 9);
        }
        String action =
                product == null
                        ? "Nastavit první krabičku"
                        : today ? "Zapsat cigaretu" : "Zapsat cigaretu zpětně";
        body.addView(
                button(
                        this,
                        R.drawable.i_plus,
                        action,
                        BRONZE,
                        SURFACE,
                        v -> {
                            if (product == null) products.edit(null, true);
                            else if (today) saveEntry(Instant.now());
                            else recordAtTime(product);
                        }),
                MATCH,
                WRAP);
        card.addView(body);
        return card;
    }

    private View smokeFree(DiaryStore.DaySummary day) {
        LinearLayout tile = row(this);
        pad(tile, 15, 12);
        click(
                tile,
                day.smokeFree() ? CHAMPAGNE : SAND,
                16,
                v -> {
                    store.setSmokeFree(selected, !day.smokeFree());
                    changed();
                });
        tile.addView(icon(this, R.drawable.i_leaf, INK, 1), dp(this, 23), dp(this, 23));
        space(tile, 12);
        LinearLayout labels = col(this);
        labels.addView(
                bold(
                        this,
                        day.smokeFree() ? "Den bez cigarety" : "Označit den bez cigarety",
                        15,
                        INK));
        if (day.smokeFree()) {
            space(labels, 3);
            String saved =
                    day.savingsHalere()
                            .map(h -> "Odhad úspory " + money(h))
                            .orElse("Pro odhad zatím chybí předchozí záznamy.");
            labels.addView(text(this, saved, 13, MUTED));
            tile.setContentDescription("Den bez cigarety. " + saved + ". Zrušit označení.");
        }
        tile.addView(labels, weight());
        tile.addView(
                icon(this, day.smokeFree() ? R.drawable.i_check : R.drawable.i_plus, INK, 1),
                dp(this, 19),
                dp(this, 19));
        tile.setMinimumHeight(dp(this, 48));
        return tile;
    }

    private View entryRow(DiaryStore.Entry e) {
        String time = e.localTime().format(TIME);
        LinearLayout row = row(this);
        pad(row, 14, 7);
        TextView badge = bold(this, time, 14, INK);
        badge.setBackground(bg(SAND, 10, this));
        pad(badge, 9, 7);
        row.addView(badge);
        space(row, 10);
        LinearLayout detail = col(this);
        detail.addView(bold(this, e.productName(), 15, INK));
        space(detail, 2);
        detail.addView(text(this, unitCost(e.priceHalere(), e.packSize()), 13, MUTED));
        if (e.emissions() != null) {
            space(detail, 2);
            detail.addView(text(this, "Látky v 1 cigaretě  ›", 13, BRONZE));
            detail.setMinimumHeight(dp(this, 48));
            click(
                    detail,
                    android.graphics.Color.TRANSPARENT,
                    8,
                    v -> EmissionCard.showEntry(this, e));
            detail.setContentDescription(
                    e.productName() + ", " + time + ", zobrazit látky v kouři z jedné cigarety");
        }
        row.addView(detail, weight());
        row.addView(
                iconButton(
                        this,
                        R.drawable.i_more,
                        "Možnosti záznamu " + time,
                        v ->
                                new AlertDialog.Builder(this)
                                        .setTitle("Smazat záznam?")
                                        .setMessage(e.productName() + " · " + time)
                                        .setNegativeButton("Zrušit", null)
                                        .setPositiveButton(
                                                "Smazat",
                                                (d, w) -> {
                                                    store.deleteEntry(e.id());
                                                    changed();
                                                })
                                        .show()),
                dp(this, 44),
                dp(this, 44));
        return row;
    }

    private void select(LocalDate date) {
        selected = date;
        scroll.scrollTo(0, 0);
        render();
    }

    private void pickDate() {
        DatePickerDialog dialog =
                new DatePickerDialog(
                        this,
                        (p, y, m, d) -> select(LocalDate.of(y, m + 1, d)),
                        selected.getYear(),
                        selected.getMonthValue() - 1,
                        selected.getDayOfMonth());
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void recordAtTime(DiaryStore.Product product) {
        if (product == null) {
            products.edit(null, true);
            return;
        }
        LocalTime now = LocalTime.now();
        TimePickerDialog dialog =
                new TimePickerDialog(
                        this,
                        (p, h, m) -> {
                            Instant at =
                                    selected.atTime(h, m)
                                            .atZone(ZoneId.systemDefault())
                                            .toInstant();
                            if (at.isAfter(Instant.now())) toast("Vyber čas, který už uplynul.");
                            else saveEntry(at);
                        },
                        now.getHour(),
                        now.getMinute(),
                        true);
        dialog.setTitle("Čas cigarety · " + product.name());
        dialog.show();
    }

    private void saveEntry(Instant at) {
        DiaryStore.Entry e = store.addCigarette(at);
        if (e == null) products.edit(null, true);
        else {
            changed();
            toast("Cigareta zapsána");
        }
    }

    void recordNow() {
        saveEntry(Instant.now());
    }
}
