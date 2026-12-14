/*
 * Copyright (C) 2026 openWorkout+ contributors (based on openWorkout by olie.xdev)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */

package com.health.openworkout.gui.history;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Simple bar chart of minutes trained per week; the current week is highlighted. */
public class WeeklyChartView extends View {
    private float[] values = new float[0];
    private long[] weekStarts = new long[0];
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint currentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final SimpleDateFormat labelFormat = new SimpleDateFormat("d MMM", Locale.getDefault());
    private final float dp;

    public WeeklyChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        int primary = themeColor(com.google.android.material.R.attr.colorPrimary, 0xFF0B6E63);
        int onSurface = themeColor(com.google.android.material.R.attr.colorOnSurface, 0xFF1B1B1B);
        currentPaint.setColor(primary);
        barPaint.setColor(primary);
        barPaint.setAlpha(110);
        emptyPaint.setColor(onSurface);
        emptyPaint.setAlpha(28);
        textPaint.setColor(onSurface);
        textPaint.setAlpha(170);
        textPaint.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        textPaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setColor(onSurface);
        valuePaint.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        valuePaint.setFakeBoldText(true);
        valuePaint.setTextAlign(Paint.Align.CENTER);
    }

    private int themeColor(int attr, int fallback) {
        TypedArray a = getContext().obtainStyledAttributes(new int[]{attr});
        int c = a.getColor(0, fallback);
        a.recycle();
        return c;
    }

    public void setData(float[] values, long[] weekStarts) {
        this.values = values;
        this.weekStarts = weekStarts;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = values.length;
        if (n == 0) return;
        float w = getWidth(), h = getHeight();
        float labelH = textPaint.getTextSize() + 8 * dp;
        float topPad = valuePaint.getTextSize() + 6 * dp;
        float chartH = h - labelH - topPad;
        float slot = w / n, barW = slot * 0.62f, radius = 5 * dp;
        float max = 1;
        for (float v : values) max = Math.max(max, v);

        for (int i = 0; i < n; i++) {
            float cx = slot * i + slot / 2;
            float bh = values[i] <= 0 ? 3 * dp : Math.max(4 * dp, chartH * values[i] / max);
            rect.set(cx - barW / 2, topPad + chartH - bh, cx + barW / 2, topPad + chartH);
            Paint p = values[i] <= 0 ? emptyPaint : (i == n - 1 ? currentPaint : barPaint);
            canvas.drawRoundRect(rect, radius, radius, p);

            boolean isMax = values[i] == max && values[i] > 0;
            if (i == n - 1 || isMax) {
                canvas.drawText(Math.round(values[i]) + "", cx, rect.top - 4 * dp, valuePaint);
            }
            // Label every third week, counted back from the current one, so labels never crowd.
            if ((n - 1 - i) % 3 == 0 && i < weekStarts.length) {
                canvas.drawText(labelFormat.format(new Date(weekStarts[i])), cx, h - 4 * dp, textPaint);
            }
        }
    }
}
