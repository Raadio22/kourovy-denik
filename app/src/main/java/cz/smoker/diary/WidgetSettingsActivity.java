package cz.smoker.diary;

import static cz.smoker.diary.Ui.*;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Insets;
import android.os.BadParcelableException;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class WidgetSettingsActivity extends Activity {
    private static final String TITLE = "Nastavení widgetu";
    private static final String STATE_MASK = "mask";

    private int widgetId;
    private int draft;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        widgetId = readWidgetId(getIntent());
        if (!isOwnWidget()) {
            finish();
            return;
        }
        setResult(RESULT_CANCELED, widgetResult());
        SmokeWidget.initializeOptions(this);
        draft = WidgetOptions.load(this, widgetId);
        if (state != null) draft = state.getInt(STATE_MASK, draft);
        setTitle(TITLE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(PAPER);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener(
                    (view, insets) -> {
                        Insets edges =
                                insets.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout());
                        view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                        return insets;
                    });
        }

        LinearLayout content = col(this);
        pad(content, 20, 24);
        scroll.addView(content, MATCH, WRAP);

        TextView heading = bold(this, TITLE, 26, INK);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        content.addView(heading, MATCH, WRAP);
        space(content, 8);
        content.addView(
                text(this, "Obě akce, Mám chuť i +, zůstanou dostupné.", 15, MUTED), MATCH, WRAP);
        space(content, 20);

        LinearLayout options = col(this);
        options.setBackground(bg(SURFACE, 16, this));
        options.setClipToOutline(true);
        content.addView(options, MATCH, WRAP);
        addOption(options, "Cigarety dnes", WidgetOptions.DAY);
        addOption(options, "Cigarety tento týden", WidgetOptions.WEEK);
        addOption(options, "Cigarety tento měsíc", WidgetOptions.MONTH);
        addOption(options, "Dnešní útrata", WidgetOptions.COST);
        addOption(options, "Čas od poslední cigarety", WidgetOptions.ELAPSED);
        addOption(options, "Dnešní cíl", WidgetOptions.GOAL);
        space(content, 20);

        LinearLayout actions = row(this);
        actions.addView(action("Zrušit", SAND, INK, view -> finish()), weight());
        space(actions, 12);
        actions.addView(action("Uložit", BRONZE, SURFACE, view -> save()), weight());
        content.addView(actions, MATCH, WRAP);
        setContentView(scroll);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(STATE_MASK, draft);
    }

    private static int readWidgetId(Intent intent) {
        int invalid = AppWidgetManager.INVALID_APPWIDGET_ID;
        try {
            return intent == null
                    ? invalid
                    : intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, invalid);
        } catch (BadParcelableException ignored) {
            return invalid;
        }
    }

    private boolean isOwnWidget() {
        if (widgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) return false;
        AppWidgetProviderInfo info = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
        return info != null && new ComponentName(this, SmokeWidget.class).equals(info.provider);
    }

    private Intent widgetResult() {
        return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
    }

    private void addOption(LinearLayout options, String label, int flag) {
        if (options.getChildCount() != 0) {
            View divider = new View(this);
            divider.setBackgroundColor(LINE);
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(MATCH, dp(this, 1));
            spacing.setMarginStart(dp(this, 16));
            spacing.setMarginEnd(dp(this, 16));
            options.addView(divider, spacing);
        }

        CheckBox option = new CheckBox(this);
        option.setText(label);
        option.setTextColor(INK);
        option.setTextSize(16);
        option.setMinimumHeight(dp(this, 52));
        option.setCompoundDrawablePadding(dp(this, 8));
        pad(option, 12, 8);
        option.setChecked((draft & flag) != 0);
        option.setOnCheckedChangeListener(
                (button, checked) -> {
                    if (checked) draft |= flag;
                    else draft &= ~flag;
                });
        options.addView(option, MATCH, WRAP);
    }

    private Button action(String label, int fill, int ink, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(ink);
        button.setTextSize(16);
        button.setMinimumHeight(dp(this, 48));
        button.setStateListAnimator(null);
        pad(button, 12, 8);
        click(button, fill, 15, listener);
        return button;
    }

    private void save() {
        if (isOwnWidget()) {
            WidgetOptions.save(this, widgetId, draft);
            SmokeWidget.refresh(this);
            setResult(RESULT_OK, widgetResult());
        }
        finish();
    }
}
