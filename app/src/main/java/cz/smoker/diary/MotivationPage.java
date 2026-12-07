package cz.smoker.diary;

import static cz.smoker.diary.Ui.*;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/** A small, optional plan for getting through a craving and following a daily goal. */
final class MotivationPage {
    private final MainActivity screen;
    private final DiaryStore store;
    private TextView countdown;
    private TextView countdownCaption;
    private TextView goalProgress;
    private LocalDate renderedDay;
    private MotivationStore.Craving shownCraving;
    private long lastGoalMinute;
    private boolean lunchInProgress;

    MotivationPage(MainActivity screen, DiaryStore store) {
        this.screen = screen;
        this.store = store;
    }

    View build() {
        countdown = null;
        countdownCaption = null;
        goalProgress = null;
        renderedDay = LocalDate.now();
        lastGoalMinute = Long.MIN_VALUE;
        Instant now = Instant.now();
        MotivationStore.Day day = MotivationStore.day(store, renderedDay, now);
        lunchInProgress =
                day.goal() == MotivationStore.Goal.AFTER_LUNCH
                        && day.goalStatus() == MotivationStore.GoalStatus.IN_PROGRESS;
        MotivationStore.Craving craving = MotivationStore.craving(store);
        shownCraving = craving;
        LinearLayout page = col(screen);
        pad(page, 20, 14);

        TextView title = bold(screen, "Ještě 10 minut", 32, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(-0.04f);
        page.addView(title);
        space(page, 18);

        LinearLayout challenge = card(CHAMPAGNE);
        if (craving == null) {
            challenge.addView(bold(screen, "Co pomůže, když přijde chuť?", 20, INK));
            space(challenge, 8);
            challenge.addView(text(screen, tipText(MotivationStore.tip(store)), 16, INK));
            space(challenge, 12);
            challenge.addView(action("Vybrat jiný tip", SAND, INK, v -> chooseTip()));
            space(challenge, 10);
            challenge.addView(
                    button(
                            screen,
                            R.drawable.i_clock,
                            "Mám chuť",
                            BRONZE,
                            SURFACE,
                            v -> startCraving()));
        } else {
            countdownCaption = text(screen, "Zbývá", 15, INK);
            challenge.addView(countdownCaption);
            space(challenge, 2);
            countdown = bold(screen, "10:00", 42, INK);
            countdown.setLetterSpacing(-0.04f);
            challenge.addView(countdown);
            space(challenge, 10);
            challenge.addView(bold(screen, tipText(MotivationStore.tip(store)), 17, INK));
            space(challenge, 12);
            challenge.addView(action("Vybrat jiný tip", SAND, INK, v -> chooseTip()));
            space(challenge, 10);
            challenge.addView(
                    action(
                            "Přešlo to",
                            BRONZE,
                            SURFACE,
                            v -> {
                                if (MotivationStore.finishCraving(store, Instant.now())) {
                                    screen.toast("Chuť překonána");
                                }
                                screen.changed();
                            }));
            space(challenge, 8);
            challenge.addView(
                    action(
                            "Ještě 10 minut",
                            SURFACE,
                            INK,
                            v -> {
                                MotivationStore.extendCraving(store, Instant.now());
                                screen.changed();
                            }));
            space(challenge, 8);
            challenge.addView(action("Zapsat cigaretu", CHAMPAGNE, INK, v -> screen.recordNow()));
        }
        page.addView(challenge);
        space(page, 16);

        LinearLayout goalCard = card(SURFACE);
        goalCard.addView(bold(screen, "Tvůj dnešní cíl", 21, INK));
        space(goalCard, 6);
        goalCard.addView(text(screen, goalName(day.goal()), 16, INK));
        space(goalCard, 4);
        DiaryStore.DaySummary todaySummary = store.day(renderedDay);
        String progress =
                day.goal() == MotivationStore.Goal.SMOKE_FREE && todaySummary.smokeFree()
                        ? "Dnešek je označený jako den bez cigarety."
                        : goalProgress(day, true);
        goalProgress = text(screen, progress, 14, MUTED);
        goalCard.addView(goalProgress);
        if (day.goal() == MotivationStore.Goal.AFTER_LUNCH
                && day.goalStatus() == MotivationStore.GoalStatus.NOT_STARTED) {
            space(goalCard, 12);
            goalCard.addView(
                    action(
                            "Spustit hodinu po obědě",
                            BRONZE,
                            SURFACE,
                            v -> {
                                MotivationStore.startLunchGoal(store, Instant.now());
                                screen.changed();
                            }));
        }
        if (day.goal() == MotivationStore.Goal.SMOKE_FREE
                && todaySummary.count() == 0
                && !todaySummary.smokeFree()) {
            space(goalCard, 12);
            goalCard.addView(
                    action(
                            "Označit den bez cigarety",
                            BRONZE,
                            SURFACE,
                            v -> {
                                store.setSmokeFree(LocalDate.now(), true);
                                screen.changed();
                            }));
        }
        space(goalCard, 10);
        goalCard.addView(action("Vybrat cíl", SAND, INK, v -> chooseGoal()));
        page.addView(goalCard);
        space(page, 16);
        page.addView(dayCard(day, true));
        space(page, 16);

        LinearLayout reminderCard = card(SURFACE);
        reminderCard.addView(bold(screen, "Připomínka", 21, INK));
        space(reminderCard, 5);
        TextView reminder = text(screen, MotivationReminder.label(screen), 14, MUTED);
        reminderCard.addView(reminder);
        space(reminderCard, 10);
        reminderCard.addView(
                action("Nastavit připomínku", SAND, INK, v -> MotivationReminder.edit(screen)));
        page.addView(reminderCard);
        space(page, 20);
        tick(now);
        return page;
    }

    void tick(Instant now) {
        if (countdown != null && shownCraving != null) {
            long millis = Math.max(0, Duration.between(now, shownCraving.endsAt()).toMillis());
            long seconds = (millis + 999) / 1000;
            countdown.setText(String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
            countdownCaption.setText(seconds == 0 ? "Čas uplynul" : "Zbývá");
        }
        long minute = now.getEpochSecond() / 60;
        if (lunchInProgress
                && goalProgress != null
                && minute != lastGoalMinute
                && LocalDate.now().equals(renderedDay)) {
            MotivationStore.Day day = MotivationStore.day(store, renderedDay, now);
            goalProgress.setText(goalProgress(day, true));
            lunchInProgress = day.goalStatus() == MotivationStore.GoalStatus.IN_PROGRESS;
            lastGoalMinute = minute;
        }
    }

    void startCraving() {
        MotivationStore.startCraving(store, Instant.now());
        screen.changed();
    }

    /** Returns no block when there is no saved goal, success, or comparison for the day. */
    View review(LocalDate date) {
        MotivationStore.Day day = MotivationStore.day(store, date, Instant.now());
        if (day.goal() == MotivationStore.Goal.NONE
                && day.handledCravings() == 0
                && !day.comparison().isPresent()) return null;
        return dayCard(day, false);
    }

    private View dayCard(MotivationStore.Day day, boolean today) {
        LinearLayout card = card(SAND);
        card.addView(bold(screen, today ? "Dnešní pokrok" : "Motivační přehled", 20, INK));
        space(card, 7);
        card.addView(text(screen, "Překonané chutě · " + day.handledCravings(), 15, INK));
        if (!today && day.goal() != MotivationStore.Goal.NONE) {
            space(card, 6);
            card.addView(
                    text(screen, goalName(day.goal()) + " · " + goalProgress(day, false), 15, INK));
        }
        space(card, 6);
        if (day.comparison().isPresent()) {
            MotivationStore.Comparison comparison = day.comparison().get();
            BigDecimal fewer = comparison.fewerCount();
            if (fewer.signum() > 0) {
                card.addView(
                        text(
                                screen,
                                "Rozdíl oproti dennímu průměru · −" + number(fewer) + " cig.",
                                15,
                                INK));
                if (comparison.savingsHalere().isPresent()) {
                    space(card, 4);
                    card.addView(
                            text(
                                    screen,
                                    (today ? "Průběžný odhad úspory · " : "Odhad úspory · ")
                                            + money(comparison.savingsHalere().get()),
                                    15,
                                    INK));
                }
            } else {
                card.addView(
                        text(
                                screen,
                                "Průměr předchozích dnů · "
                                        + number(comparison.averageCount())
                                        + " cigaret za den",
                                15,
                                INK));
            }
            space(card, 5);
            card.addView(
                    text(screen, "Průměr z evidovaných dnů za předchozích 28 dní.", 13, MUTED));
        } else {
            card.addView(
                    text(
                            screen,
                            "Pro srovnání je potřeba evidovaný den i předchozí záznamy.",
                            14,
                            MUTED));
        }
        return card;
    }

    private void chooseTip() {
        MotivationStore.Tip[] tips = MotivationStore.Tip.values();
        String[] options = {"Krátká procházka", "Napít se vody", "Pomalé dýchání"};
        int selected = MotivationStore.tip(store).ordinal();
        new AlertDialog.Builder(screen)
                .setTitle("Co ti pomáhá?")
                .setSingleChoiceItems(
                        options,
                        selected,
                        (dialog, which) -> {
                            MotivationStore.setTip(store, tips[which]);
                            dialog.dismiss();
                            screen.changed();
                        })
                .setNegativeButton("Zrušit", null)
                .show();
    }

    private void chooseGoal() {
        MotivationStore.Goal[] goals = {
            MotivationStore.Goal.NONE,
            MotivationStore.Goal.AFTER_LUNCH,
            MotivationStore.Goal.SMOKE_FREE
        };
        String[] options = {"Bez cíle", "Po obědě hodinu bez cigarety", "Dnes bez cigarety"};
        MotivationStore.Goal selected =
                MotivationStore.day(store, LocalDate.now(), Instant.now()).goal();
        int current =
                selected == MotivationStore.Goal.AFTER_LUNCH
                        ? 1
                        : selected == MotivationStore.Goal.SMOKE_FREE ? 2 : 0;
        new AlertDialog.Builder(screen)
                .setTitle("Vyber dnešní cíl")
                .setSingleChoiceItems(
                        options,
                        current,
                        (dialog, which) -> {
                            if (goals[which] != selected) {
                                MotivationStore.setGoal(store, LocalDate.now(), goals[which]);
                            }
                            dialog.dismiss();
                            screen.changed();
                        })
                .setNegativeButton("Zrušit", null)
                .show();
    }

    private String goalName(MotivationStore.Goal goal) {
        return switch (goal) {
            case NONE -> "Cíl zatím není vybraný";
            case AFTER_LUNCH -> "Po obědě hodinu bez cigarety";
            case SMOKE_FREE -> "Dnes bez cigarety";
        };
    }

    private String goalProgress(MotivationStore.Day day, boolean today) {
        if (day.goal() == MotivationStore.Goal.NONE)
            return "Vyber si cíl, který ti bude vyhovovat.";
        if (day.goal() == MotivationStore.Goal.AFTER_LUNCH) {
            return switch (day.goalStatus()) {
                case NOT_STARTED ->
                        today
                                ? "Až dojíš, spusť měření tlačítkem níže."
                                : "Měření po obědě se nespustilo.";
                case IN_PROGRESS -> "Vydržel jsi " + day.goalElapsedMinutes() + " z 60 minut.";
                case REACHED -> "Splněno · vydržel jsi alespoň 60 minut.";
                case INTERRUPTED -> "Vydržel jsi " + day.goalElapsedMinutes() + " minut.";
                case UNCONFIRMED -> "Čas zatím není potvrzený.";
            };
        }
        return switch (day.goalStatus()) {
            case NOT_STARTED, IN_PROGRESS -> "Cíl běží. Večer označ den bez cigarety v deníku.";
            case REACHED -> "Splněno · den bez cigarety potvrzen.";
            case INTERRUPTED -> "Cíl byl přerušený. Můžeš pokračovat dál.";
            case UNCONFIRMED ->
                    today
                            ? "Večer označ den bez cigarety v deníku."
                            : "Den bez cigarety zatím není potvrzený.";
        };
    }

    private String tipText(MotivationStore.Tip tip) {
        return switch (tip) {
            case WALK -> "Dojdi se na chvíli projít.";
            case WATER -> "Napij se sklenice vody.";
            case BREATH -> "Několikrát se pomalu nadechni a vydechni.";
        };
    }

    private String number(BigDecimal value) {
        NumberFormat format = NumberFormat.getNumberInstance(CS);
        format.setMaximumFractionDigits(1);
        return format.format(value);
    }

    private LinearLayout card(int color) {
        LinearLayout card = col(screen);
        card.setBackground(bg(color, 20, screen));
        pad(card, 18, 17);
        return card;
    }

    private TextView action(String label, int fill, int ink, View.OnClickListener onClick) {
        TextView view = bold(screen, label, 16, ink);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(screen, 48));
        pad(view, 12, 10);
        click(view, fill, 14, onClick);
        return view;
    }
}
