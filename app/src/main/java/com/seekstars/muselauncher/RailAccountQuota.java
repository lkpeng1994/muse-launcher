package com.seekstars.muselauncher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** The collapsed rail shows the quota of the account represented by each tile. */
final class RailAccountQuota {
    final Account account;
    private final MergedPoolStore.PoolMemberStats member;
    private final FrameLayout row;
    private final WeeklyQuotaRing ring;
    private final TextView digits;
    private final String name;
    private int displayed = Integer.MIN_VALUE;

    RailAccountQuota(Context context, FrameLayout row, Account account, MergedPoolStore.MergedAccountPool pool) {
        this.row = row;
        this.account = account;
        member = pool == null ? null : pool.memberStats.get(String.valueOf(account.id));
        name = pool == null ? account.name : pool.name + " · " + account.name;
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(44 * density);
        ring = new WeeklyQuotaRing(context);
        row.addView(ring, 0, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));

        // Keep the avatar text and the login dot (or member count) unobstructed.
        digits = new TextView(context);
        digits.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        digits.setGravity(Gravity.CENTER);
        digits.setTypeface(Typeface.DEFAULT_BOLD);
        digits.setIncludeFontPadding(false);
        digits.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10);
        digits.setTextColor(context.getColor(R.color.text_primary));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(7 * density);
        background.setColor(context.getColor(R.color.rail_bg));
        digits.setBackground(background);
        int padding = Math.round(3 * density);
        digits.setPadding(padding, 0, padding, 0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, Math.round(14 * density), Gravity.BOTTOM | Gravity.START);
        lp.setMarginStart(Math.round(2 * density));
        row.addView(digits, lp);
    }

    WeeklyQuotaCache.Snapshot refresh(WeeklyQuotaCache cache, long now) {
        WeeklyQuotaCache.Snapshot value = cache.read(account, member, now);
        int remaining = value.remaining;
        if (displayed == remaining) return value;
        displayed = remaining;
        ring.setRemaining(remaining);
        digits.setText(remaining < 0 ? "" : Integer.toString(remaining));
        digits.setVisibility(remaining < 0 ? View.GONE : View.VISIBLE);
        row.setContentDescription(remaining < 0
                ? row.getContext().getString(R.string.rail_quota_unknown, name)
                : row.getContext().getString(R.string.rail_quota_remaining, name, remaining));
        return value;
    }
}
