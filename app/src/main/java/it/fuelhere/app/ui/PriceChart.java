package it.fuelhere.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.MotionEvent;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import it.fuelhere.app.R;
import it.fuelhere.app.data.PriceHistory;

final class PriceChart extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final android.graphics.DashPathEffect dash;
    private final Locale locale;
    private PriceHistory series;
    private final TextView selection;
    private final String unit;
    private final DateTimeFormatter selectionDate;
    private Long selectedDay;
    private Axis axis;
    private String[] tickLabels;
    private final java.util.List<DateTick> dateTicks = new java.util.ArrayList<>();

    private record DateTick(long day, String label) {}

    private record Axis(long first, long last, long step) {
        static Axis from(double min, double max) {
            // Use whole cents so decimal steps land on exact tick values.
            double low = Math.max(0, Math.min(min, max - 0.02)) * 100;
            double high = Math.max(max, min + 0.02) * 100;
            double target = (high - low) / 4;
            long scale = 1;
            while (target > 10 * scale) scale *= 10;
            long step = target <= scale ? scale : target <= 2 * scale ? 2 * scale
                    : target <= 5 * scale ? 5 * scale : 10 * scale;
            return new Axis((long) Math.floor((low + 1e-8) / step) * step,
                    (long) Math.ceil((high - 1e-8) / step) * step, step);
        }

        float fractionFromTop(double cents) {
            return (float) ((last - cents) / (last - first));
        }
    }

    PriceChart(Context context, Locale locale, TextView selection, String unit) {
        super(context);
        this.locale = locale;
        this.selection = selection;
        this.unit = unit;
        selectionDate = DateTimeFormatter.ofPattern("d MMM yyyy", locale);
        dp = getResources().getDisplayMetrics().density;
        dash = new android.graphics.DashPathEffect(new float[]{4*dp, 3*dp}, 0);
        paint.setTextSize(12 * dp);
    }

    void show(PriceHistory series) {
        this.series = series;
        if (selectedDay != null && selectedDay >= series.first() && selectedDay <= series.last()
                && !series.points().isEmpty()) {
            showSelection(selectedDay);
        } else {
            selectedDay = null;
            selection.setVisibility(GONE);
        }
        boolean hasPrices = !series.points().isEmpty();
        if (hasPrices) {
            DateTimeFormatter dates = DateTimeFormatter.ofPattern(series.last() - series.first() >= 180 ? "dd/MM/yy" : "dd/MM", locale);
            dateTicks.clear();
            LocalDate first = LocalDate.ofEpochDay(series.first());
            LocalDate last = LocalDate.ofEpochDay(series.last());
            for (LocalDate day = first.withDayOfMonth(1); !day.isAfter(last); day = day.plusMonths(1)) {
                if (!day.isBefore(first)) dateTicks.add(new DateTick(day.toEpochDay(), dates.format(day)));
            }
            axis = Axis.from(series.min(), series.max());
            tickLabels = new String[(int) ((axis.last() - axis.first()) / axis.step()) + 1];
            String format = axis.step() % 10 == 0 ? "%.1f" : "%.2f";
            for (int i = 0; i < tickLabels.length; i++) {
                tickLabels[i] = String.format(locale, format, (axis.last() - i * axis.step()) / 100.0);
            }
        }
        setVisibility(hasPrices ? VISIBLE : GONE);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (series == null || series.points().isEmpty()) return;
        float start = plotStart(), end = plotEnd();
        float top = 14 * dp, bottom = getHeight() - 28 * dp;
        paint.setColor(getContext().getColor(R.color.fuel_muted));
        paint.setStrokeWidth(dp);
        paint.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < tickLabels.length; i++) {
            float y = top + (bottom - top) * i / (tickLabels.length - 1);
            canvas.drawText(tickLabels[i], 0, y + 4*dp, paint);
            paint.setAlpha(50);
            canvas.drawLine(start, y, end, y, paint);
            paint.setAlpha(255);
        }
        drawDates(canvas, start, end, top, bottom);
        paint.setColor(getContext().getColor(R.color.fuel_accent));
        paint.setStrokeWidth(2 * dp);
        float px = 0, py = 0;
        long last = Long.MIN_VALUE;
        for (var point : series.points().entrySet()) {
            float x = xForDay(point.getKey(), start, end);
            float y = top + (bottom-top)*axis.fractionFromTop(point.getValue() * 100);
            if (last != Long.MIN_VALUE) {
                if (point.getKey() != last + 1) paint.setPathEffect(dash);
                canvas.drawLine(px, py, x, y, paint);
                paint.setPathEffect(null);
            }
            canvas.drawCircle(x, y, series.points().size() > 45 ? 1.6f*dp : 3*dp, paint);
            px = x;
            py = y;
            last = point.getKey();
        }
        if (selectedDay != null) {
            float x = xForDay(selectedDay, start, end);
            paint.setStrokeWidth(dp);
            canvas.drawLine(x, top, x, bottom, paint);
            Double price = series.points().get(selectedDay);
            if (price != null) {
                float y = top + (bottom - top) * axis.fractionFromTop(price * 100);
                canvas.drawCircle(x, y, 4 * dp, paint);
            }
        }
    }

    private float plotStart() { return 46 * dp; }

    private float plotEnd() { return getWidth() - 6 * dp; }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (series == null || series.points().isEmpty()) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            if (event.getY() < 14 * dp || event.getY() > getHeight() - 12 * dp) return false;
            getParent().requestDisallowInterceptTouchEvent(true);
        } else if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP) {
            return true;
        }
        float fraction = (event.getX() - plotStart()) / (plotEnd() - plotStart());
        long day = series.first() + Math.round(Math.max(0, Math.min(1, fraction)) * (series.last() - series.first()));
        if (selectedDay == null || selectedDay != day) {
            showSelection(day);
            invalidate();
        }
        if (action == MotionEvent.ACTION_UP) {
            getParent().requestDisallowInterceptTouchEvent(false);
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private void showSelection(long day) {
        selectedDay = day;
        String date = selectionDate.format(LocalDate.ofEpochDay(day));
        Double price = series.points().get(day);
        selection.setText(price == null ? getContext().getString(R.string.history_cursor_missing, date)
                : getContext().getString(R.string.history_cursor_price, date, price, unit));
        selection.setVisibility(VISIBLE);
    }

    private float xForDay(long day, float start, float end) {
        return start + (end - start) * (day - series.first()) / (series.last() - series.first());
    }

    private void drawDates(Canvas canvas, float start, float end, float top, float bottom) {
        paint.setTextSize(11 * dp);
        float previousRight = start - 4 * dp;
        paint.setTextAlign(Paint.Align.LEFT);
        for (DateTick tick : dateTicks) {
            float x = xForDay(tick.day(), start, end);
            paint.setAlpha(50);
            canvas.drawLine(x, top, x, bottom + 4 * dp, paint);
            paint.setAlpha(255);
            float width = paint.measureText(tick.label());
            float left = Math.max(start, Math.min(end - width, x - width / 2));
            if (left < previousRight + 4 * dp) continue;
            canvas.drawText(tick.label(), left, getHeight() - 5 * dp, paint);
            previousRight = left + width;
        }
        paint.setTextSize(12 * dp);
    }
}
