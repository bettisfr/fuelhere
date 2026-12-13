package it.fuelhere.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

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

    PriceChart(Context context, Locale locale) {
        super(context);
        this.locale = locale;
        dp = getResources().getDisplayMetrics().density;
        dash = new android.graphics.DashPathEffect(new float[]{4*dp, 3*dp}, 0);
        paint.setTextSize(12 * dp);
    }

    void show(PriceHistory series) {
        this.series = series;
        setVisibility(series.points().isEmpty() ? GONE : VISIBLE);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (series == null || series.points().isEmpty()) return;
        float start = 46 * dp, end = getWidth() - 6 * dp;
        float top = 14 * dp, bottom = getHeight() - 28 * dp;
        double mid = (series.max() + series.min()) / 2;
        double span = Math.max(0.02, series.max() - series.min());
        paint.setColor(getContext().getColor(R.color.fuel_muted));
        paint.setStrokeWidth(dp);
        paint.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2;
            canvas.drawText(String.format(locale, "%.3f", mid + (1-i)*span/2), 0, y + 4*dp, paint);
            paint.setAlpha(50);
            canvas.drawLine(start, y, end, y, paint);
            paint.setAlpha(255);
        }
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("d MMM yy", locale);
        canvas.drawText(fmt.format(LocalDate.ofEpochDay(series.first())), start, getHeight()-5*dp, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(fmt.format(LocalDate.ofEpochDay(series.last())), end, getHeight()-5*dp, paint);
        paint.setColor(getContext().getColor(R.color.fuel_accent));
        paint.setStrokeWidth(2 * dp);
        float px = 0, py = 0;
        long last = Long.MIN_VALUE;
        for (var point : series.points().entrySet()) {
            float x = start + (end-start)*(point.getKey()-series.first())/(series.last()-series.first());
            float y = top + (bottom-top)*(float)(0.5 - (point.getValue()-mid)/span);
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
    }
}
