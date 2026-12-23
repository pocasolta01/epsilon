package com.limelight.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroupAdapter;
import androidx.recyclerview.widget.RecyclerView;

/** Settings: a glass card behind each category and its rows. Only paints; the list itself is the same. */
@SuppressLint("RestrictedApi")
public final class GlassGroups extends RecyclerView.ItemDecoration {
    private final GlassCard card;
    private final int side, gap, far;

    public GlassGroups(Context c) {
        float dp = c.getResources().getDisplayMetrics().density;
        card = GlassCard.group(c.getResources(), 20);
        side = Math.round(12 * dp);
        gap = Math.round(7 * dp);
        far = Math.round(400 * dp);
    }

    /** A category starts a card, and so does the first row. */
    private static boolean starts(PreferenceGroupAdapter a, int position) {
        return position == 0 || (position < a.getItemCount() && a.getItem(position) instanceof PreferenceCategory);
    }

    @Override
    public void getItemOffsets(@NonNull Rect out, @NonNull View v, @NonNull RecyclerView list, @NonNull RecyclerView.State state) {
        int p = list.getChildAdapterPosition(v);
        if (p < 0 || !(list.getAdapter() instanceof PreferenceGroupAdapter)) {
            return;
        }
        PreferenceGroupAdapter a = (PreferenceGroupAdapter) list.getAdapter();
        out.left = out.right = side;
        out.top = starts(a, p) ? gap * 2 : 0;
        out.bottom = p + 1 >= a.getItemCount() || starts(a, p + 1) ? gap * 2 : 0;
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView list, @NonNull RecyclerView.State state) {
        if (!(list.getAdapter() instanceof PreferenceGroupAdapter)) {
            return;
        }
        PreferenceGroupAdapter a = (PreferenceGroupAdapter) list.getAdapter();
        int n = sortedRows(list), top = 0;
        for (int i = 0; i < n; i++) {
            View v = rows[i];
            int p = at[i], y = Math.round(v.getTranslationY());
            if (starts(a, p)) {
                top = v.getTop() + y - gap;
            } else if (i == 0) {
                top = -far;   // its category is above the screen
            }
            if (p + 1 >= a.getItemCount() || starts(a, p + 1)) {
                draw(c, list, top, v.getBottom() + y + gap);
            } else if (i == n - 1) {
                draw(c, list, top, list.getHeight() + far);
            } else if (starts(a, at[i + 1])) {   // new rows push the next card down: this one grows with it
                draw(c, list, top, rows[i + 1].getTop() + Math.round(rows[i + 1].getTranslationY()) - gap * 3);
            }
        }
        java.util.Arrays.fill(rows, null);
    }

    private void draw(Canvas c, RecyclerView list, int top, int bottom) {
        card.drawGroup(c, list.getPaddingLeft() + side, top, list.getWidth() - list.getPaddingRight() - side, bottom);
    }

    private View[] rows = new View[24];
    private int[] at = new int[24];

    /** The rows on screen in the order of the list: while rows come and go, those on their way out are the last children. */
    private int sortedRows(RecyclerView list) {
        int all = list.getChildCount(), n = 0;
        if (rows.length < all) {
            rows = new View[all];
            at = new int[all];
        }
        for (int i = 0; i < all; i++) {
            View v = list.getChildAt(i);
            int p = list.getChildAdapterPosition(v);
            if (p < 0) {
                continue;   // removed, fading out
            }
            int k = n++;
            for (; k > 0 && at[k - 1] > p; k--) {
                at[k] = at[k - 1];
                rows[k] = rows[k - 1];
            }
            at[k] = p;
            rows[k] = v;
        }
        return n;
    }
}
