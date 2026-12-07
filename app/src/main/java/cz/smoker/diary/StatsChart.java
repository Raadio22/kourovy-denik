package cz.smoker.diary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/** One time axis with an independently labeled scale for each visible metric. */
final class StatsChart extends View {
    static final int COUNT = 0xff98712f;
    static final int SPENDING = 0xff674334;

    private static final int SELECTION = 0x24b88738;
    private static final int CURSOR = 0x88725321;

    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint scale = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final NumberFormat numberFormat = NumberFormat.getNumberInstance(StatsData.LOCALE);
    private final GestureDetector taps;
    private List<StatsData.Bucket> buckets = Collections.emptyList();
    private List<Track> tracks = Collections.emptyList();
    private int selected = -1;

    private record Track(StatsData.Metric metric, double maximum, String scaleLabel) {}

    StatsChart(Context context, IntConsumer onSelect) {
        super(context);
        label.setTextSize(sp(13));
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        scale.setTextSize(sp(11));
        scale.setColor(Ui.MUTED);
        grid.setStrokeWidth(dp(1));
        numberFormat.setMaximumFractionDigits(2);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        taps =
                new GestureDetector(
                        context,
                        new GestureDetector.SimpleOnGestureListener() {
                            @Override
                            public boolean onDown(MotionEvent event) {
                                return !buckets.isEmpty();
                            }

                            @Override
                            public boolean onSingleTapUp(MotionEvent event) {
                                float width = getWidth() - dp(8);
                                if (width <= 0 || buckets.isEmpty()) return false;
                                int index = (int) ((event.getX() - dp(4)) / width * buckets.size());
                                onSelect.accept(Math.max(0, Math.min(buckets.size() - 1, index)));
                                performClick();
                                return true;
                            }
                        });
        taps.setIsLongpressEnabled(false);
    }

    void setValues(List<StatsData.Bucket> buckets, List<StatsData.Metric> metrics) {
        this.buckets = buckets;
        List<Track> visible = new ArrayList<>(metrics.size());
        for (StatsData.Metric metric : metrics) {
            double maximum = 0;
            boolean available = false;
            for (StatsData.Bucket bucket : buckets) {
                if (bucket.hasValue(metric)) {
                    available = true;
                    maximum = Math.max(maximum, bucket.value(metric));
                }
            }
            double ceiling = maximum > 0 ? axisCeiling(maximum) : 1;
            String caption =
                    available
                            ? (maximum == 0 ? "0 " : "0–" + axisNumber(ceiling) + " ")
                                    + unit(metric)
                            : metric == StatsData.Metric.SAVINGS ? "Bez odhadu" : "Bez údajů";
            visible.add(new Track(metric, ceiling, caption));
        }
        tracks = visible;
        requestLayout();
        invalidate();
    }

    void select(int index) {
        selected = index;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return taps.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int height = (int) Math.ceil(tracks.size() * rowHeight() + scale.getTextSize() + dp(14));
        setMeasuredDimension(resolveSize(0, widthSpec), resolveSize(height, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = dp(4);
        float right = getWidth() - dp(4);
        if (buckets.isEmpty() || tracks.isEmpty() || right <= left) return;

        float rowHeight = rowHeight();
        float slot = (right - left) / buckets.size();
        float barWidth = Math.min(dp(25), slot * 0.62f);
        for (int row = 0; row < tracks.size(); row++) {
            Track track = tracks.get(row);
            float top = row * rowHeight;
            float header = top + dp(3) - label.ascent();
            float plotTop = top + label.getTextSize() + dp(9);
            float bottom = top + rowHeight - dp(6);

            drawHeading(canvas, track, left, right, header);
            if (selected >= 0 && selected < buckets.size()) {
                float x = left + slot * selected;
                fill.setColor(SELECTION);
                canvas.drawRect(x, plotTop - dp(2), x + slot, bottom + dp(1), fill);
            }
            grid.setColor(Ui.LINE);
            canvas.drawLine(left, bottom, right, bottom, grid);

            fill.setColor(color(track.metric));
            for (int i = 0; i < buckets.size(); i++) {
                StatsData.Bucket bucket = buckets.get(i);
                float x = left + slot * (i + 0.5f);
                if (!bucket.hasValue(track.metric)) {
                    if (bucket.count() > 0 && track.metric.emission()) {
                        canvas.drawLine(
                                x - barWidth / 2,
                                bottom - dp(3),
                                x + barWidth / 2,
                                bottom - dp(3),
                                grid);
                    }
                    continue;
                }
                double value = bucket.value(track.metric);
                if (value > 0) {
                    float height =
                            Math.max(dp(1), (float) (value / track.maximum * (bottom - plotTop)));
                    float radius = Math.min(dp(2), Math.min(barWidth, height) / 2);
                    canvas.drawRoundRect(
                            x - barWidth / 2,
                            bottom - height,
                            x + barWidth / 2,
                            bottom,
                            radius,
                            radius,
                            fill);
                } else if (bucket.observed()) {
                    canvas.drawRect(
                            x - barWidth / 2, bottom - dp(1), x + barWidth / 2, bottom, fill);
                }
            }
        }
        float axisY = tracks.size() * rowHeight + dp(4);
        drawTimeAxis(canvas, left, right, slot, axisY);
    }

    private void drawHeading(Canvas canvas, Track track, float left, float right, float baseline) {
        float width = right - left;
        String caption =
                TextUtils.ellipsize(
                                track.scaleLabel, scale, width * 0.52f, TextUtils.TruncateAt.END)
                        .toString();
        float scaleLeft = right - scale.measureText(caption);
        String title =
                TextUtils.ellipsize(
                                track.metric.label,
                                label,
                                Math.max(0, scaleLeft - left - dp(8)),
                                TextUtils.TruncateAt.END)
                        .toString();
        label.setColor(color(track.metric));
        canvas.drawText(title, left, baseline, label);
        canvas.drawText(caption, scaleLeft, baseline, scale);
    }

    private void drawTimeAxis(Canvas canvas, float left, float right, float slot, float top) {
        float y = top - scale.ascent();
        if (selected >= 0 && selected < buckets.size()) {
            float x = left + slot * (selected + 0.5f);
            grid.setColor(CURSOR);
            canvas.drawLine(x, top - dp(8), x, top - dp(3), grid);
        }
        int count =
                Math.min(
                        buckets.size(),
                        Math.max(
                                1,
                                (int)
                                        ((right - left)
                                                / Math.max(
                                                        dp(39),
                                                        scale.measureText("00. 00.") + dp(8)))));
        float previousEnd = left - dp(5);
        for (int i = 0; i < count; i++) {
            int index = count == 1 ? 0 : Math.round((float) i * (buckets.size() - 1) / (count - 1));
            String text = buckets.get(index).axisLabel();
            float width = scale.measureText(text);
            float x =
                    Math.max(
                            left,
                            Math.min(right - width, left + slot * (index + 0.5f) - width / 2));
            if (x >= previousEnd + dp(4)) {
                canvas.drawText(text, x, y, scale);
                previousEnd = x + width;
            }
        }
    }

    static int color(StatsData.Metric metric) {
        return switch (metric) {
            case COUNT -> COUNT;
            case COST -> SPENDING;
            case NICOTINE -> 0xff9a4f36;
            case TAR -> 0xff625d77;
            case CO -> 0xff395d72;
            case SAVINGS -> 0xff3f654e;
        };
    }

    private static String unit(StatsData.Metric metric) {
        return switch (metric) {
            case COUNT -> "ks";
            case COST, SAVINGS -> "Kč";
            case NICOTINE, TAR, CO -> "mg";
        };
    }

    private String axisNumber(double value) {
        if (value >= 1e12) return numberFormat.format(value / 1e12) + " bil.";
        if (value >= 1e9) return numberFormat.format(value / 1e9) + " mld.";
        if (value >= 1e6) return numberFormat.format(value / 1e6) + " mil.";
        if (value >= 1e3) return numberFormat.format(value / 1e3) + " tis.";
        return numberFormat.format(value);
    }

    private static double axisCeiling(double value) {
        double unit = Math.pow(10, Math.floor(Math.log10(value)));
        for (double multiplier : new double[] {1, 2, 2.5, 5, 10}) {
            if (value <= unit * multiplier) return unit * multiplier;
        }
        return value;
    }

    private float rowHeight() {
        return label.getTextSize() + dp(43);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
