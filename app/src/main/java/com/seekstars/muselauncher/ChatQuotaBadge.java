package com.seekstars.muselauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatTextView;

/** Non-interactive weekly balance next to the Muse chat menu. */
public final class ChatQuotaBadge extends AppCompatTextView {
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int remaining = WeeklyQuotaRing.UNKNOWN;
    private int fill, track, progress;
    private boolean onChatPage;

    public ChatQuotaBadge(Context context, AttributeSet attrs) {
        super(context, attrs);
        applyColors(context);
    }

    void applyColors(Context theme) {
        fill = theme.getColor(R.color.card_bg);
        track = theme.getColor(R.color.dot_off);
        progress = theme.getColor(R.color.blue);
        setTextColor(theme.getColor(R.color.text_primary));
        invalidate();
    }

    void setPage(String url) {
        onChatPage = MuseUrlHelper.isChatPage(url);
        updateVisibility();
    }

    void setRemaining(int value) {
        if (value < 0 || value > 100) value = WeeklyQuotaRing.UNKNOWN;
        if (remaining == value) return;
        remaining = value;
        setText(value < 0 ? "" : Integer.toString(value));
        setContentDescription(value < 0 ? null : getContext().getString(R.string.chat_weekly_remaining, value));
        updateVisibility();
        invalidate();
    }

    private void updateVisibility() {
        setVisibility(onChatPage && remaining >= 0 ? VISIBLE : GONE);
    }

    @Override protected void onDraw(Canvas canvas) {
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float stroke = 3f * getResources().getDisplayMetrics().density;
        float r = Math.min(x, y) - stroke / 2f;
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(fill);
        canvas.drawCircle(x, y, r, brush);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeWidth(stroke);
        brush.setColor(track);
        canvas.drawCircle(x, y, r, brush);
        if (remaining > 0) {
            brush.setColor(progress);
            canvas.drawArc(x - r, y - r, x + r, y + r, -90f, remaining * 3.6f, false, brush);
        }
        super.onDraw(canvas);
    }
}
