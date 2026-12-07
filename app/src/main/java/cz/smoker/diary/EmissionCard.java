package cz.smoker.diary;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;

/** Machine yields for the recorded cigarettes, with their coverage and measurement context. */
final class EmissionCard extends LinearLayout {
    private static final String METHOD =
            "Hodnoty udávají množství látek v kouři při standardizovaném strojovém měření. "
                    + "Kolik jich vdechneš a vstřebáš, závisí mimo jiné na délce a hloubce potahů. "
                    + "Osobní dávku z těchto údajů nelze určit.";

    private final TextView coverage;
    private final LinearLayout measurements;
    private final TextView comparison;

    EmissionCard(Context context) {
        super(context);
        setOrientation(VERTICAL);
        Ui.pad(this, 16, 16);
        setBackground(Ui.bg(Ui.SURFACE, 18, context));
        addView(Ui.bold(context, "Látky v kouři", 21, Ui.INK));
        Ui.space(this, 4);
        addView(
                Ui.text(
                        context,
                        "Součet laboratorních hodnot pro zapsané cigarety.",
                        14,
                        Ui.MUTED));
        Ui.space(this, 3);
        coverage = Ui.text(context, "", 14, Ui.MUTED);
        addView(coverage);
        measurements = Ui.col(context);
        addView(measurements);
        comparison = Ui.text(context, "", 14, Ui.INK);
        addView(comparison);
        Ui.space(this, 6);
        TextView info = Ui.bold(context, "Co tyto hodnoty znamenají?  ›", 14, Ui.BRONZE);
        info.setMinHeight(Ui.dp(context, 44));
        Ui.click(info, Ui.SURFACE, 8, view -> explain(context));
        addView(info);
    }

    void bind(
            DiaryStore.EmissionTotals totals,
            int confirmedDays,
            DiaryStore.EmissionBaseline baseline,
            boolean isToday) {
        long all = totals.allCount();
        long known = totals.knownCount();
        boolean hasMeasuredData = known > 0 || (all == 0 && confirmedDays > 0);
        if (all > 0) {
            coverage.setText("Parametry známe u " + known + " z " + all + " zapsaných cigaret.");
        } else if (confirmedDays > 0) {
            coverage.setText(
                    "Zapsané cigarety: 0. Potvrzené dny bez kouření: " + confirmedDays + ".");
        } else {
            coverage.setText(
                    "Pro toto období zatím chybí zápis. Den bez cigarety můžeš potvrdit v deníku.");
        }
        measurements.removeAllViews();
        if (hasMeasuredData) {
            Ui.space(measurements, 8);
            addMeasurements(measurements, totals.emissions());
        } else if (all > 0) {
            Ui.space(measurements, 8);
            measurements.addView(
                    Ui.text(
                            getContext(),
                            "Pro další zápisy vyber v části Moje cigarety variantu své krabičky.",
                            14,
                            Ui.MUTED));
        }
        boolean compare =
                baseline != null && baseline.days() > 0 && hasMeasuredData && known == all;
        comparison.setVisibility(compare ? View.VISIBLE : View.GONE);
        if (compare) {
            SmokeProfile.Yield sum = baseline.emissions();
            SmokeProfile.Yield day = totals.emissions();
            int n = baseline.days();
            comparison.setText(
                    (isToday ? "Dnešní průběžný rozdíl" : "Rozdíl za tento den")
                            + " proti tvému dennímu průměru\n"
                            + "Nikotin "
                            + difference(day.nicotineUg(), sum.nicotineUg(), n)
                            + " · dehet "
                            + difference(day.tarUg(), sum.tarUg(), n)
                            + " · CO "
                            + difference(day.carbonMonoxideUg(), sum.carbonMonoxideUg(), n)
                            + "\nPočet dnů v průměru: "
                            + n
                            + " z předchozích 28. Zahrnuje dny se známými parametry všech zápisů i"
                            + " potvrzené dny bez cigarety.");
            comparison.setPadding(0, Ui.dp(getContext(), 12), 0, 0);
        }
    }

    private static String difference(long day, long sum, int days) {
        BigDecimal mean =
                BigDecimal.valueOf(sum, 3)
                        .divide(BigDecimal.valueOf(days), 3, RoundingMode.HALF_UP);
        BigDecimal delta = BigDecimal.valueOf(day, 3).subtract(mean);
        return (delta.signum() > 0 ? "+" : "") + formatMg(delta);
    }

    static String mg(long ug) {
        return formatMg(BigDecimal.valueOf(ug, 3));
    }

    private static String formatMg(BigDecimal mg) {
        NumberFormat format = NumberFormat.getNumberInstance(Ui.CS);
        format.setMaximumFractionDigits(3);
        return format.format(mg) + " mg";
    }

    private static void addMeasurements(LinearLayout list, SmokeProfile.Yield values) {
        addLine(list, "Nikotin", values.nicotineUg());
        addLine(list, "Dehet", values.tarUg());
        addLine(list, "Oxid uhelnatý (CO)", values.carbonMonoxideUg());
    }

    private static void addLine(LinearLayout list, String label, long ug) {
        Context context = list.getContext();
        LinearLayout row = Ui.row(context);
        Ui.pad(row, 0, 5);
        row.addView(Ui.text(context, label, 15, Ui.INK), Ui.weight());
        TextView amount = Ui.bold(context, mg(ug), 17, Ui.INK);
        amount.setGravity(Gravity.END);
        row.addView(amount);
        list.addView(row);
    }

    static void showEntry(Context context, DiaryStore.Entry entry) {
        if (entry.emissions() == null) return;
        SmokeProfile profile = SmokeProfile.find(entry.profileId());
        LinearLayout content = Ui.col(context);
        Ui.pad(content, 22, 12);
        content.addView(
                Ui.text(
                        context,
                        profile == null ? entry.productName() : profile.label(),
                        16,
                        Ui.INK));
        Ui.space(content, 8);
        addMeasurements(content, entry.emissions());
        Ui.space(content, 10);
        content.addView(Ui.text(context, METHOD, 14, Ui.MUTED));
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.addView(content);
        new AlertDialog.Builder(context)
                .setTitle("Látky v kouři z jedné cigarety")
                .setView(scroll)
                .setNeutralButton("Zdroj SZPI", (dialog, id) -> source(context))
                .setPositiveButton("Zavřít", null)
                .show();
    }

    private static void explain(Context context) {
        new AlertDialog.Builder(context)
                .setTitle("Jak počítáme látky v kouři")
                .setMessage(
                        METHOD
                                + "\n\n"
                                + "Součet pro každou látku vychází z hodnot uložených u"
                                + " jednotlivých cigaret. Dehet označuje směs částic. CO je oxid"
                                + " uhelnatý. Další látky tento přehled nevyčísluje.\n\n"
                                + SmokeProfile.SOURCE_LABEL)
                .setNeutralButton("Zdroj SZPI", (dialog, id) -> source(context))
                .setPositiveButton("Zavřít", null)
                .show();
    }

    static void source(Context context) {
        try {
            context.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(SmokeProfile.SOURCE_URL)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(
                            context,
                            "Chybí aplikace pro otevření odkazu na SZPI.",
                            Toast.LENGTH_LONG)
                    .show();
        }
    }
}
