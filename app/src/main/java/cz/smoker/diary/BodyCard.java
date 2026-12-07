package cz.smoker.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A live, general-information timeline anchored to the last recorded cigarette. */
final class BodyCard {
    private final Activity activity;
    private final List<BodyTimeline.Stage> stages = BodyTimeline.stages();
    private final LinearLayout card;
    private final TextView time;
    private final TextView current;
    private final TextView description;
    private final TextView next;
    private final TextView details;
    private AlertDialog dialog;
    private TextView dialogTime;
    private final List<LinearLayout> stageRows = new ArrayList<>();
    private final List<TextView> stageStates = new ArrayList<>();
    private Instant last;
    private int displayedIndex = Integer.MIN_VALUE;
    private boolean displayedHasLast;
    private boolean displayedFuture;
    private String displayedTime = "";

    BodyCard(Activity activity) {
        this.activity = activity;
        card = Ui.col(activity);
        card.setBackground(Ui.bg(Ui.SURFACE, 18, activity));
        Ui.pad(card, 16, 16);
        add(card, Ui.bold(activity, "Co se děje v těle", 20, Ui.INK), 0);
        add(card, Ui.text(activity, "Od poslední zapsané cigarety", 13, Ui.MUTED), 5);
        time = Ui.bold(activity, "—", 27, Ui.BRONZE);
        add(card, time, 3);
        current = Ui.bold(activity, "", 16, Ui.INK);
        add(card, current, 10);
        description = Ui.text(activity, "", 14, Ui.MUTED);
        add(card, description, 4);
        next = Ui.text(activity, "", 13, Ui.MUTED);
        add(card, next, 10);
        add(
                card,
                Ui.text(activity, "Časy jsou orientační. Průběh se u každého liší.", 12, Ui.MUTED),
                10);
        details = Ui.bold(activity, "Zobrazit časovou osu  ›", 14, Ui.INK);
        details.setMinHeight(dp(48));
        details.setPadding(dp(12), 0, dp(12), 0);
        Ui.click(details, Ui.SAND, 12, v -> showTimeline());
        add(card, details, 10);
        update(null, Instant.now());
    }

    View view() {
        return card;
    }

    void update(Instant last, Instant now) {
        this.last = last;
        boolean hasLast = last != null;
        boolean future = hasLast && last.isAfter(now);
        Duration elapsed = hasLast && !future ? Duration.between(last, now) : Duration.ZERO;
        int index = hasLast && !future ? BodyTimeline.indexAt(elapsed) : -1;
        String clock = !hasLast || future ? "—" : formatElapsed(elapsed);
        if (!clock.equals(displayedTime)) {
            displayedTime = clock;
            time.setText(clock);
            if (dialogTime != null) dialogTime.setText(dialogClock(clock, hasLast));
        }
        if (index != displayedIndex || hasLast != displayedHasLast || future != displayedFuture) {
            displayedIndex = index;
            displayedHasLast = hasLast;
            displayedFuture = future;
            if (!hasLast) {
                current.setText("První zápis spustí časomíru");
                description.setText(
                        "Jakmile zapíšeš cigaretu v deníku nebo na ploše, uvidíš tady průběh od"
                            + " posledního zápisu.");
                next.setVisibility(View.GONE);
            } else if (future) {
                current.setText("Čas posledního záznamu je v budoucnu.");
                description.setText("Zkontroluj čas v deníku.");
                next.setVisibility(View.GONE);
            } else {
                if (index >= 0 && index < stages.size()) {
                    BodyTimeline.Stage stage = stages.get(index);
                    current.setText(stage.title());
                    description.setText(stage.description());
                } else {
                    current.setText("Začátek časové osy");
                    description.setText("Další změny jsou uvedeny jako orientační milníky.");
                }
                int following = index + 1;
                if (following >= 0 && following < stages.size()) {
                    BodyTimeline.Stage stage = stages.get(following);
                    next.setText("Další milník · " + stage.interval() + " · " + stage.title());
                    next.setVisibility(View.VISIBLE);
                } else {
                    next.setVisibility(View.GONE);
                }
            }
            refreshRows();
        }
    }

    void close() {
        if (dialog != null) dialog.dismiss();
    }

    private void showTimeline() {
        if (dialog != null) return;
        LinearLayout panel = Ui.col(activity);
        panel.setPadding(dp(20), dp(4), dp(20), dp(8));
        add(panel, Ui.text(activity, "Od poslední zapsané cigarety", 13, Ui.MUTED), 0);
        dialogTime = Ui.bold(activity, dialogClock(displayedTime, last != null), 22, Ui.BRONZE);
        add(panel, dialogTime, 3);
        add(
                panel,
                Ui.text(
                        activity,
                        "Čas se počítá od zápisu. Milníky popisují obvyklý průběh po dokouření a"
                            + " vycházejí z předpokladu, že od té doby nekouříš.",
                        13,
                        Ui.MUTED),
                8);
        LinearLayout content = Ui.col(activity);
        stageRows.clear();
        stageStates.clear();
        for (BodyTimeline.Stage stage : stages) {
            LinearLayout row = Ui.col(activity);
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            TextView status = Ui.bold(activity, "", 12, Ui.MUTED);
            row.addView(status);
            add(row, Ui.bold(activity, stage.interval() + " · " + stage.title(), 16, Ui.INK), 4);
            add(row, Ui.text(activity, stage.description(), 14, Ui.MUTED), 5);
            if (stage.source() != null
                    && stage.source().url() != null
                    && !stage.source().url().isEmpty()) {
                TextView link = Ui.bold(activity, stage.source().name() + " ↗", 13, Ui.INK);
                link.setContentDescription("Otevřít zdroj · " + stage.source().name());
                link.setMinHeight(dp(48));
                link.setOnClickListener(v -> openSource(stage.source().url()));
                link.setFocusable(true);
                add(row, link, 2);
            }
            add(content, row, 8);
            stageRows.add(row);
            stageStates.add(status);
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.addView(content);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        dialog =
                new AlertDialog.Builder(activity)
                        .setTitle("Časová osa změn")
                        .setView(panel)
                        .setPositiveButton("Zavřít", (d, which) -> d.dismiss())
                        .create();
        dialog.setOnDismissListener(
                d -> {
                    dialog = null;
                    dialogTime = null;
                    stageRows.clear();
                    stageStates.clear();
                });
        refreshRows();
        dialog.show();
        if (displayedIndex > 0) {
            View activeRow = stageRows.get(displayedIndex);
            scroll.post(() -> scroll.scrollTo(0, activeRow.getTop()));
        }
    }

    private void refreshRows() {
        for (int i = 0; i < stageRows.size(); i++) {
            boolean currentStage = displayedHasLast && !displayedFuture && i == displayedIndex;
            boolean passed = displayedHasLast && !displayedFuture && i < displayedIndex;
            stageRows.get(i).setBackground(Ui.bg(currentStage ? Ui.CHAMPAGNE : Ui.PAPER, 12, activity));
            stageStates
                    .get(i)
                    .setVisibility(displayedHasLast && !displayedFuture ? View.VISIBLE : View.GONE);
            stageStates
                    .get(i)
                    .setText(currentStage ? "AKTUÁLNÍ INTERVAL" : passed ? "DŘÍVE" : "POZDĚJI");
            stageStates.get(i).setTextColor(currentStage ? Ui.INK : Ui.MUTED);
        }
    }

    private void openSource(String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "Odkaz se nepodařilo otevřít.", Toast.LENGTH_SHORT).show();
        }
    }

    private static String dialogClock(String clock, boolean hasLast) {
        return hasLast ? clock : "Zatím není zapsaná cigareta";
    }

    private static String formatElapsed(Duration elapsed) {
        long seconds = elapsed.getSeconds();
        long days = seconds / 86400;
        long hours = (seconds / 3600) % 24;
        long minutes = (seconds / 60) % 60;
        long remainder = seconds % 60;
        return days > 0
                ? String.format(
                        Locale.ROOT, "%d d %02d h %02d min %02d s", days, hours, minutes, remainder)
                : String.format(Locale.ROOT, "%02d h %02d min %02d s", hours, minutes, remainder);
    }

    private void add(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private int dp(int value) {
        return Ui.dp(activity, value);
    }
}
