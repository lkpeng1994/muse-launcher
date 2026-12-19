package com.seekstars.muselauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;

/** Selected-avatar backing: the blue portion measures remaining (not used) quota. */
final class WeeklyQuotaRing extends View {
    static final int UNKNOWN = -1;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path(), progress = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final RectF bounds = new RectF();
    private final float density = getResources().getDisplayMetrics().density;
    private final DashPathEffect unknownDash = new DashPathEffect(new float[]{3 * density, 3 * density}, 0);
    private final int blue, track, fill;
    private int remaining = UNKNOWN;

    WeeklyQuotaRing(Context tc) {
        super(tc);
        blue = tc.getColor(R.color.blue);
        track = tc.getColor(R.color.dot_off);
        fill = tc.getColor(R.color.row_active);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setRemaining(int value) {
        if (remaining != value) {
            remaining = value;
            invalidate();
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        bounds.set(density, density, w - density, h - density);
        float l = bounds.left, t = bounds.top, r = bounds.right, b = bounds.bottom;
        float radius = Math.min(13 * density, Math.min(bounds.width(), bounds.height()) / 2);
        outline.reset();
        outline.moveTo(bounds.centerX(), t);
        outline.arcTo(r - 2 * radius, t, r, t + 2 * radius, -90, 90, false);
        outline.arcTo(r - 2 * radius, b - 2 * radius, r, b, 0, 90, false);
        outline.arcTo(l, b - 2 * radius, l + 2 * radius, b, 90, 90, false);
        outline.arcTo(l, t, l + 2 * radius, t + 2 * radius, 180, 90, false);
        outline.close();
        measure.setPath(outline, true);
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        paint.setPathEffect(null);
        canvas.drawPath(outline, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * density);
        paint.setColor(track);
        paint.setPathEffect(remaining == UNKNOWN ? unknownDash : null);
        canvas.drawPath(outline, paint);
        paint.setPathEffect(null);
        if (remaining <= 0) return;
        paint.setColor(blue);
        if (remaining == 100) {
            canvas.drawPath(outline, paint);
        } else {
            progress.reset();
            measure.getSegment(0, measure.getLength() * remaining / 100f, progress, true);
            canvas.drawPath(progress, paint);
        }
    }
}
