package com.limelight.utils;

import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;

import org.xmlpull.v1.XmlPullParser;

/**
 * A card of tinted glass: soft shadow, light from the top left on the rim, the sky behind showing through. Used from
 * XML (drawable-v24/glass_*.xml): kind = card, dialog, stream (over the video: solid, never a blur), popup or
 * rim (only the light, over a cover); radius and inset in dp. The inset is the room for the shadow.
 */
public final class GlassCard extends Drawable {
    static final int DAY = 0xFFFFFFFF, NIGHT = 0xFF292B2E;
    /** How much of the card colour shows, day and night; the rest is what is behind it. */
    static final float[] CARD = {0.60f, 0.86f}, DIALOG_BLURRED = {0.86f, 0.86f}, SOLID = {1f, 1f};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), sheen = new Paint(Paint.ANTI_ALIAS_FLAG),
            rim = new Paint(Paint.ANTI_ALIAS_FLAG), inner = new Paint(Paint.ANTI_ALIAS_FLAG),
            shade = new Paint(Paint.ANTI_ALIAS_FLAG),
            innerRest = new Paint(), rimRest = new Paint();   // group cards: below the light
    private static final int LIGHT = 120;
    private final RectF box = new RectF();
    private final Path path = new Path();
    private String kind = "card";
    private boolean night;
    private float dp = 1, r, inset;
    private int alpha = 255;

    public GlassCard() {
        rim.setStyle(Paint.Style.STROKE);
        inner.setStyle(Paint.Style.STROKE);
    }

    /** The card behind a group of rows in Settings. */
    static GlassCard group(Resources res, float radiusDp) {
        GlassCard c = new GlassCard();
        c.set(res, "group", radiusDp, 0);
        return c;
    }

    @Override
    public void inflate(Resources res, XmlPullParser parser, AttributeSet attrs, Resources.Theme theme) {
        String k = attrs.getAttributeValue(null, "kind");
        set(res, k == null ? "card" : k, attrs.getAttributeIntValue(null, "radius", 20),
                attrs.getAttributeIntValue(null, "inset", 0));
    }

    private void set(Resources res, String kind, float radiusDp, float insetDp) {
        this.kind = kind;
        night = isNight(res);
        dp = res.getDisplayMetrics().density;
        r = radiusDp * dp;
        inset = insetDp * dp;
    }

    static boolean isNight(Resources res) {
        return (res.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private float amount() {
        float[] a = kind.equals("stream") || kind.equals("popup") ? SOLID
                : kind.equals("dialog") ? (Glass.blurOn ? DIALOG_BLURRED : SOLID) : CARD;
        return a[night ? 1 : 0];
    }

    @Override
    protected void onBoundsChange(Rect b) {
        box.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        path.reset();
        path.addRoundRect(box, r, r, Path.Direction.CW);
        fill.setColor(night ? NIGHT : DAY);
        fill.setAlpha(Math.round(255 * amount()));
        float k = night ? 0.75f : 1f;
        float x0 = box.left, y0 = box.top, x1 = box.right, y1 = box.bottom;
        rim.setStrokeWidth(1.1f * dp);
        inner.setStrokeWidth(4 * dp);
        // The shape itself is clipped away, only its shadow stays. Android 8.1 and older draw no shadow here.
        shade.setColor(Color.BLACK);
        shade.setShadowLayer(9 * dp, 0, 4 * dp, Color.argb(Math.round(255 * (night ? 0.45f : 0.20f)), 0, 0, 0));
        if (kind.equals("group")) {
            // As tall as its rows and mostly off the screen: fixed lengths, so nothing shimmers while it scrolls
            // (and drawn at 0,0 by drawGroup, so they are made once, not for every frame)
            if (rim.getShader() != null) {
                return;
            }
            float t = y0 + LIGHT * dp;
            innerRest.set(inner);
            innerRest.setColor(white(0.015f * k));
            rimRest.set(rim);
            rimRest.setColor(white(0.14f * k));
            rim.setShader(new LinearGradient(0, y0, 0, t, white(0.55f * k), white(0.14f * k), Shader.TileMode.CLAMP));
            inner.setShader(new LinearGradient(0, y0, 0, t, white(0.05f * k), white(0.015f * k), Shader.TileMode.CLAMP));
            sheen.setShader(new LinearGradient(0, y0, 0, t, white(0.06f * k), 0x00FFFFFF, Shader.TileMode.CLAMP));
        } else {
            rim.setShader(new LinearGradient(x0, y0, x1, y1,
                    new int[]{white(0.80f * k), white(0.10f * k), white(0.10f * k), white(0.48f * k)},
                    new float[]{0, 0.35f, 0.7f, 1}, Shader.TileMode.CLAMP));
            inner.setShader(new LinearGradient(x0, y0, x1, y1, white(0.065f * k), white(0.015f * k), Shader.TileMode.CLAMP));
            sheen.setShader(new LinearGradient(0, y0, 0, y0 + Math.max(1, box.height() * 0.6f), white(0.06f * k), 0x00FFFFFF,
                    Shader.TileMode.CLAMP));
        }
    }

    private static int white(float a) {
        return Color.argb(Math.round(255 * a), 255, 255, 255);
    }

    /** The card behind a group of rows. While the list scrolls only its place and height change. */
    void drawGroup(Canvas c, int left, int top, int right, int bottom) {
        int s = c.save();
        c.translate(left, top);
        setBounds(0, 0, right - left, bottom - top);
        draw(c);
        c.restoreToCount(s);
    }

    private static Bitmap shadow;      // the shadow of a group card, once per look: corners, and edges to stretch
    private static float shadowR, shadowDp;
    private static boolean shadowNight;
    private static int shadowOut, shadowCorner;

    /** The same shadow as shade's, from a picture: blurring it anew for every frame of a scroll took most of the frame. */
    private boolean drawShadowPicture(Canvas c) {
        if (shadow == null || shadowR != r || shadowDp != dp || shadowNight != night) {
            shadowOut = (int) Math.ceil(24 * dp);
            shadowCorner = shadowOut + (int) Math.ceil(r + 24 * dp);
            int n = 2 * shadowCorner + 1;
            Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(b);
            RectF shape = new RectF(shadowOut, shadowOut, n - shadowOut, n - shadowOut);
            bc.drawRoundRect(shape, r, r, shade);
            Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
            cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            bc.drawRoundRect(shape, r, r, cut);
            shadow = b;
            shadowR = r;
            shadowDp = dp;
            shadowNight = night;
        }
        int k = shadowCorner, n = shadow.getWidth();
        int x0 = Math.round(box.left) - shadowOut, y0 = Math.round(box.top) - shadowOut;
        int x3 = Math.round(box.right) + shadowOut, y3 = Math.round(box.bottom) + shadowOut;
        if (x3 - x0 < 2 * k || y3 - y0 < 2 * k) {
            return false;   // too small for the corners
        }
        int[] sx = {0, k, k + 1, n}, sy = sx, dx = {x0, x0 + k, x3 - k, x3}, dy = {y0, y0 + k, y3 - k, y3};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (i != 1 || j != 1) {
                    from.set(sx[i], sy[j], sx[i + 1], sy[j + 1]);
                    to.set(dx[i], dy[j], dx[i + 1], dy[j + 1]);
                    c.drawBitmap(shadow, from, to, null);
                }
            }
        }
        return true;
    }

    private final Rect from = new Rect(), to = new Rect();

    @Override
    public void draw(Canvas c) {
        int all = alpha == 255 ? -1 : c.saveLayerAlpha(new RectF(getBounds()), alpha);
        if (!kind.equals("rim")) {
            if (kind.equals("group") && drawShadowPicture(c)) {
                // done
            } else if (Build.VERSION.SDK_INT >= 28) {
                int s = c.save();
                c.clipOutPath(path);
                c.drawRoundRect(box, r, r, shade);
                c.restoreToCount(s);
            }
            c.drawRoundRect(box, r, r, fill);
            if (kind.equals("group")) {
                light(c);
                return;   // never faded: it has no view of its own
            }
            c.drawRoundRect(box, r, r, sheen);
            stroke(c, inner);
        }
        stroke(c, rim);
        if (all != -1) {
            c.restoreToCount(all);
        }
    }

    /**
     * A group card's light. Only its first LIGHT dp change; the rest of the rim is one colour and has no sheen. Drawn in
     * those two parts because a card taller than the screen, painted three times over, was most of the GPU's work.
     */
    private void light(Canvas c) {
        float y = box.top + LIGHT * dp;
        int s = c.save();
        c.clipRect(box.left, box.top, box.right, y);
        c.drawRoundRect(box, r, r, sheen);
        stroke(c, inner);
        stroke(c, rim);
        c.restoreToCount(s);
        if (box.bottom > y) {
            s = c.save();
            c.clipRect(box.left, y, box.right, box.bottom);
            stroke(c, innerRest);
            stroke(c, rimRest);
            c.restoreToCount(s);
        }
    }

    private void stroke(Canvas c, Paint p) {
        float w = p.getStrokeWidth() / 2;
        c.drawRoundRect(box.left + w, box.top + w, box.right - w, box.bottom - w, r - w, r - w, p);
    }

    @Override
    public boolean getPadding(Rect p) {
        int i = Math.round(inset);
        p.set(i, i, i, i);
        return i != 0;
    }

    @Override
    public void getOutline(Outline o) {
        o.setRoundRect(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom), r);
        o.setAlpha(0);   // it draws its own shadow
    }

    @Override
    public void setAlpha(int a) {
        if (a != alpha) {
            alpha = a;
            invalidateSelf();
        }
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter f) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
