package cz.smoker.diary;

import static cz.smoker.diary.Ui.*;

import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

import java.math.BigDecimal;
import java.util.List;

final class ProductsPage {
    private final MainActivity screen;
    private final DiaryStore store;

    ProductsPage(MainActivity screen, DiaryStore store) {
        this.screen = screen;
        this.store = store;
    }

    View build() {
        LinearLayout page = col(screen);
        pad(page, 20, 12);
        TextView title = text(screen, "Moje cigarety", 32, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(-0.04f);
        page.addView(title);
        space(page, 8);
        page.addView(text(screen, "Aktivní krabičku používá deník i widget.", 15, MUTED));
        space(page, 20);
        List<DiaryStore.Product> items = store.products();
        DiaryStore.Product active = store.activeProduct();
        if (items.isEmpty()) {
            LinearLayout panel = col(screen);
            panel.setBackground(bg(SURFACE, 20, screen));
            pad(panel, 18, 18);
            ImageView image = icon(screen, R.drawable.i_pack, INK, 10);
            image.setBackground(bg(CHAMPAGNE, 14, screen));
            panel.addView(image, dp(screen, 46), dp(screen, 46));
            space(panel, 12);
            panel.addView(bold(screen, "První krabička", 20, INK));
            space(panel, 4);
            panel.addView(
                    text(
                            screen,
                            "Zadej značku, cenu a počet kusů. Deník z nich spočítá cenu jedné"
                                    + " cigarety.",
                            15,
                            MUTED));
            page.addView(panel);
            space(page, 10);
        }
        for (DiaryStore.Product p : items) {
            page.addView(productRow(p, active != null && p.id() == active.id()));
            space(page, 8);
        }
        page.addView(
                button(
                        screen,
                        R.drawable.i_plus,
                        "Přidat krabičku",
                        BRONZE,
                        SURFACE,
                        v -> edit(null, false)));
        space(page, 26);
        LinearLayout widget = col(screen);
        widget.setBackground(bg(SAND, 18, screen));
        pad(widget, 17, 17);
        LinearLayout head = row(screen);
        head.addView(icon(screen, R.drawable.i_grid, INK, 0), dp(screen, 20), dp(screen, 20));
        space(head, 9);
        head.addView(bold(screen, "Widget na plochu", 18, INK));
        widget.addView(head);
        space(widget, 8);
        widget.addView(
                text(
                        screen,
                        "Tlačítkem + zapíšeš cigaretu. Ozubeným kolečkem na widgetu si vybereš"
                            + " denní, týdenní a měsíční počet, dnešní útratu nebo čas od poslední"
                            + " cigarety.",
                        14,
                        MUTED));
        space(widget, 12);
        TextView pin = bold(screen, "Přidat widget", 15, INK);
        pad(pin, 14, 10);
        pin.setMinHeight(dp(screen, 44));
        click(pin, SURFACE, 12, v -> pinWidget());
        widget.addView(pin);
        page.addView(widget);
        space(page, 16);
        return page;
    }

    private View productRow(DiaryStore.Product p, boolean selected) {
        LinearLayout card = row(screen);
        pad(card, 10, 10);
        click(
                card,
                selected ? SAND : SURFACE,
                16,
                v -> {
                    store.setActiveProduct(p.id());
                    screen.changed();
                });
        RadioButton radio = new RadioButton(screen);
        radio.setChecked(selected);
        radio.setClickable(false);
        radio.setFocusable(false);
        radio.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(radio, dp(screen, 37), dp(screen, 44));
        LinearLayout labels = col(screen);
        labels.addView(bold(screen, p.name(), 18, INK));
        space(labels, 4);
        labels.addView(
                text(
                        screen,
                        money(BigDecimal.valueOf(p.priceHalere())) + " za " + p.packSize() + " ks",
                        14,
                        MUTED));
        space(labels, 2);
        labels.addView(
                text(screen, unitCost(p.priceHalere(), p.packSize()) + " / cigareta", 13, MUTED));
        if (p.emissions() != null) {
            space(labels, 4);
            labels.addView(text(screen, "Parametry kouře uloženy", 13, BRONZE));
        }
        card.addView(labels, weight());
        card.setContentDescription(
                p.name() + (selected ? ", aktivní krabička" : ", zvolit jako aktivní"));
        card.addView(
                iconButton(screen, R.drawable.i_edit, "Upravit " + p.name(), v -> edit(p, false)),
                dp(screen, 46),
                dp(screen, 46));
        return card;
    }

    void edit(DiaryStore.Product p, boolean fromDiary) {
        if (p == null) {
            chooseInitialProfile(fromDiary);
        } else {
            editForm(p, fromDiary, SmokeProfile.find(p.profileId()));
        }
    }

    private void chooseInitialProfile(boolean fromDiary) {
        List<SmokeProfile> profiles = SmokeProfile.catalog();
        String[] choices = new String[profiles.size() + 1];
        for (int i = 0; i < profiles.size(); i++) choices[i] = profiles.get(i).label();
        choices[profiles.size()] = "Vlastní krabička";
        new AlertDialog.Builder(screen)
                .setTitle("Vyber cigarety")
                .setItems(
                        choices,
                        (dialog, index) ->
                                editForm(
                                        null,
                                        fromDiary,
                                        index == profiles.size() ? null : profiles.get(index)))
                .setNegativeButton("Zrušit", null)
                .show();
    }

    private void editForm(DiaryStore.Product p, boolean fromDiary, SmokeProfile initialProfile) {
        LinearLayout form = col(screen);
        pad(form, 22, 10);
        final SmokeProfile[] selected = {initialProfile};
        final EditText[] nameField = new EditText[1];
        TextView profileHeading = bold(screen, "Parametry cigarety", 14, INK);
        form.addView(profileHeading);
        space(form, 6);
        TextView profileButton = bold(screen, "", 15, INK);
        profileButton.setMinimumHeight(dp(screen, 48));
        pad(profileButton, 12, 10);
        form.addView(profileButton, MATCH, WRAP);
        space(form, 8);
        TextView profileDetails = text(screen, "", 14, MUTED);
        form.addView(profileDetails, MATCH, WRAP);
        TextView source = text(screen, "Zdroj · SZPI, říjen 2026", 14, BRONZE);
        source.setMinimumHeight(dp(screen, 44));
        click(source, android.graphics.Color.TRANSPARENT, 8, v -> EmissionCard.source(screen));
        form.addView(source, MATCH, WRAP);
        Runnable updateProfile =
                () -> {
                    SmokeProfile profile = selected[0];
                    profileButton.setText(profile == null ? "Vybrat parametry" : profile.label());
                    source.setVisibility(profile == null ? View.GONE : View.VISIBLE);
                    if (profile == null) {
                        profileDetails.setText("Parametry kouře této krabičky nejsou vybrané.");
                    } else {
                        SmokeProfile.Yield values = profile.emissions();
                        profileDetails.setText(
                                "Na 1 cigaretu · nikotin "
                                        + EmissionCard.mg(values.nicotineUg())
                                        + " · dehet "
                                        + EmissionCard.mg(values.tarUg())
                                        + " · oxid uhelnatý "
                                        + EmissionCard.mg(values.carbonMonoxideUg())
                                        + "\n"
                                        + "Laboratorní emise v kouři. Vstřebanou dávku z těchto"
                                        + " hodnot nelze určit.");
                    }
                };
        click(
                profileButton,
                SAND,
                12,
                v -> {
                    List<SmokeProfile> profiles = SmokeProfile.catalog();
                    String[] options = new String[profiles.size() + 1];
                    options[0] = "Bez vybraných parametrů";
                    int current = 0;
                    for (int i = 0; i < profiles.size(); i++) {
                        SmokeProfile profile = profiles.get(i);
                        options[i + 1] = profile.label();
                        if (selected[0] != null && profile.id().equals(selected[0].id()))
                            current = i + 1;
                    }
                    new AlertDialog.Builder(screen)
                            .setTitle("Vyber parametry")
                            .setSingleChoiceItems(
                                    options,
                                    current,
                                    (dialog, which) -> {
                                        SmokeProfile previous = selected[0];
                                        selected[0] = which == 0 ? null : profiles.get(which - 1);
                                        if (p == null
                                                && selected[0] != null
                                                && nameField[0] != null
                                                && (nameField[0]
                                                                .getText()
                                                                .toString()
                                                                .trim()
                                                                .isEmpty()
                                                        || (previous != null
                                                                && nameField[0]
                                                                        .getText()
                                                                        .toString()
                                                                        .equals(
                                                                                previous
                                                                                        .label())))) {
                                            nameField[0].setText(selected[0].label());
                                        }
                                        updateProfile.run();
                                        dialog.dismiss();
                                    })
                            .setNegativeButton("Zrušit", null)
                            .show();
                });
        updateProfile.run();
        space(form, 12);
        EditText name =
                field(
                        form,
                        "Značka nebo název",
                        "Název krabičky",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                        80);
        EditText price =
                field(
                        form,
                        "Cena krabičky v Kč",
                        "0,00",
                        InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                        12);
        // Accept both Czech and international decimal separators, including pasted prices.
        price.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789,."));
        price.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText size = field(form, "Cigaret v krabičce", "20", InputType.TYPE_CLASS_NUMBER, 5);
        nameField[0] = name;
        size.setText(p == null ? "20" : Integer.toString(p.packSize()));
        if (p == null && initialProfile != null) {
            name.setText(initialProfile.label());
            size.setText(Integer.toString(initialProfile.packSize()));
        }
        if (p != null) {
            name.setText(p.name());
            price.setText(
                    BigDecimal.valueOf(p.priceHalere(), 2)
                            .stripTrailingZeros()
                            .toPlainString()
                            .replace('.', ','));
        }
        ScrollView scroll = new ScrollView(screen);
        scroll.addView(form);
        AlertDialog.Builder builder =
                new AlertDialog.Builder(screen)
                        .setTitle(p == null ? "Nová krabička" : "Upravit krabičku")
                        .setView(scroll)
                        .setNegativeButton("Zrušit", null)
                        .setPositiveButton("Uložit", null);
        if (p != null) builder.setNeutralButton("Smazat", (d, w) -> confirmDelete(p));
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(
                ignored ->
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                .setOnClickListener(
                                        v -> {
                                            String brand = name.getText().toString().trim();
                                            if (brand.isEmpty()) {
                                                fail(name, "Zadej název krabičky.");
                                                return;
                                            }
                                            long halere;
                                            try {
                                                BigDecimal value =
                                                        new BigDecimal(
                                                                price.getText()
                                                                        .toString()
                                                                        .trim()
                                                                        .replace(',', '.'));
                                                halere = value.movePointRight(2).longValueExact();
                                                if (halere < 0) throw new ArithmeticException();
                                            } catch (NumberFormatException
                                                    | ArithmeticException e) {
                                                fail(
                                                        price,
                                                        "Zadej cenu v Kč, nejvýše na dva desetinné"
                                                                + " řády.");
                                                return;
                                            }
                                            int count;
                                            try {
                                                count = Integer.parseInt(size.getText().toString());
                                                if (count < 1) throw new NumberFormatException();
                                            } catch (NumberFormatException e) {
                                                fail(size, "Zadej počet kusů větší než nula.");
                                                return;
                                            }
                                            if (p == null)
                                                store.createProduct(
                                                        brand,
                                                        halere,
                                                        count,
                                                        selected[0] == null
                                                                ? null
                                                                : selected[0].id());
                                            else
                                                store.updateProduct(
                                                        p.id(),
                                                        brand,
                                                        halere,
                                                        count,
                                                        selected[0] == null
                                                                ? null
                                                                : selected[0].id());
                                            dialog.dismiss();
                                            screen.changed();
                                            screen.toast(
                                                    fromDiary
                                                            ? "Krabička je připravena k zápisu."
                                                            : "Krabička uložena");
                                        }));
        dialog.show();
    }

    private EditText field(LinearLayout form, String label, String hint, int input, int limit) {
        TextView caption = bold(screen, label, 14, INK);
        form.addView(caption);
        EditText field = new EditText(screen);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setTextSize(17);
        field.setTextColor(INK);
        field.setSingleLine(true);
        field.setInputType(input);
        field.setHint(hint);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(limit)});
        form.addView(field);
        space(form, 12);
        return field;
    }

    private void fail(EditText field, String error) {
        field.requestFocus();
        field.setError(error);
    }

    private void confirmDelete(DiaryStore.Product p) {
        new AlertDialog.Builder(screen)
                .setTitle("Smazat krabičku " + p.name() + "?")
                .setMessage("Dřívější záznamy i jejich ceny zůstanou v deníku.")
                .setNegativeButton("Zrušit", null)
                .setPositiveButton(
                        "Smazat",
                        (d, w) -> {
                            store.deleteProduct(p.id());
                            screen.changed();
                        })
                .show();
    }

    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(screen);
        if (manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(
                        new ComponentName(screen, SmokeWidget.class), null, null)) return;
        new AlertDialog.Builder(screen)
                .setTitle("Přidat widget na plochu")
                .setMessage(
                        "Podrž prst na prázdném místě plochy, vyber Widgety a vyhledej Kouřový"
                                + " deník.")
                .setPositiveButton("Rozumím", null)
                .show();
    }
}
