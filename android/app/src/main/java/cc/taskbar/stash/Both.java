package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** The PC and the phone with Stash open on them, as large as there's room for. Blue until they're linked, green when they're in step and amber when something's in the way. */
final class Both extends View {
    static final int NEW = 0, WELL = 1, TROUBLE = 2;
    /** What it's drawn on, and scaled from. */
    private static final float WIDE = 383, HIGH = 176;
    private static final int[] BACK = {0xFF1A2030, 0xFF17241C, 0xFF2A2318}, GLOW = {0xFF3F82EE, 0xFF34C16B, 0xFFE8932E};
    private static final int[][] WALL = {{0xFF5B7CFF, 0xFF7A4FE0, 0xFFD9568F}, {0xFF3FCB9C, 0xFF2C9A6A, 0xFF1F6E86}, {0xFFFFC05C, 0xFFE0853A, 0xFFB4503C}};
    private static final int[] LOGOS = {0xFF5865F2, 0xFF8E949B, 0xFFE0533D, 0xFF7B4FC9};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int mood;
    /** How far the mark at the corner has grown. */
    private float grown = 1;

    /** With `now`, it has only just become this, and the mark grows from the middle. */
    Both(Context context, int mood, boolean now) {
        super(context);
        this.mood = mood;
        setBackground(Look.round(BACK[mood], 20));
        setClipToOutline(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (!now || !Look.moves(context)) return;
        grown = 0;
        ValueAnimator grow = ValueAnimator.ofFloat(0, 1).setDuration(220);
        grow.setInterpolator(Look.EASE);
        grow.addUpdateListener(at -> {
            grown = (float) at.getAnimatedValue();
            invalidate();
        });
        grow.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        float scale = Math.min(getWidth() / WIDE, getHeight() / HIGH);
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(scale, scale);
        canvas.save();
        canvas.scale(1.75f, 1);
        paint.setShader(new RadialGradient(0, 8, 120, GLOW[mood] & 0xFFFFFF | 0x8C000000, GLOW[mood] & 0xFFFFFF, Shader.TileMode.CLAMP));
        canvas.drawCircle(0, 8, 120, paint);
        paint.setShader(null);
        canvas.restore();
        canvas.translate(-WIDE / 2, -HIGH / 2);
        pc(canvas, 66, 17);
        phone(canvas, 238, 34);
        mark(canvas, 302, 38);
        canvas.restore();
    }

    private void box(Canvas canvas, float x, float y, float wide, float high, float round, int colour) {
        paint.setColor(colour);
        canvas.drawRoundRect(x, y, x + wide, y + high, round, round, paint);
    }

    private void edge(Canvas canvas, float x, float y, float wide, float high, float round, float thick, int colour) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(thick);
        box(canvas, x, y, wide, high, round, colour);
        paint.setStyle(Paint.Style.FILL);
    }

    private void shaded(Canvas canvas, float x, float y, float wide, float high, float round, int colour) {
        paint.setShadowLayer(12, 0, 6, 0x80000000);
        box(canvas, x, y, wide, high, round, colour);
        paint.clearShadowLayer();
    }

    private void pc(Canvas canvas, float x, float y) {
        float wide = 196, high = 119;
        box(canvas, x + 78, y + high - 2, 40, 24, 2, 0xFF3C4146);
        shaded(canvas, x + 57, y + high + 19, 82, 7, 3.5f, 0xFF484D53);
        shaded(canvas, x, y, wide, high, 9, 0xFF0B0C0D);
        edge(canvas, x + .6f, y + .6f, wide - 1.2f, high - 1.2f, 8.4f, 1.2f, 0xFF666C73);
        float l = x + 6, t = y + 6, r = x + wide - 6, b = y + high - 6;
        canvas.save();
        path.rewind();
        path.addRoundRect(l, t, r, b, 4, 4, Path.Direction.CW);
        canvas.clipPath(path);
        paint.setShader(new LinearGradient(l, t, r, b, WALL[mood], new float[] {0, .58f, 1}, Shader.TileMode.CLAMP));
        paint.setColor(0xFFFFFFFF);
        canvas.drawRect(l, t, r, b, paint);
        paint.setShader(null);
        box(canvas, l, b - 11, r - l, 11, 0, 0x8C0E1011);
        for (int i = 0; i < 4; i++) box(canvas, l + 70 + i * 12, b - 8.7f, 6.4f, 6.4f, 2, i == 2 ? 0xFFFFC24B : 0xB3FFFFFF);
        box(canvas, r - 79, b - 95, 74, 81, 4, 0xFF16181A);
        stash(canvas, r - 79, b - 95, 74, 3);
        canvas.restore();
    }

    private void phone(Canvas canvas, float x, float y) {
        shaded(canvas, x, y, 64, 129, 11, 0xFF0B0C0D);
        box(canvas, x + .7f, y + .7f, 62.6f, 127.6f, 10.4f, 0xFF16181A);
        edge(canvas, x + .7f, y + .7f, 62.6f, 127.6f, 10.4f, 1.4f, 0xFF767C83);
        if (mood == NEW) chest(canvas, x + 32, y + 64, 38); else stash(canvas, x + 2.5f, y + 6, 59, 4);
    }

    /** Stash's page with codes, too small to read. */
    private void stash(Canvas canvas, float x, float y, float wide, int many) {
        float side = wide * .07f, high = wide * .215f, bar = wide * .06f;
        box(canvas, x + side, y + side * 1.1f, wide * .27f, bar, bar / 2, 0xFFFFFFFF);
        box(canvas, x + side + wide * .33f, y + side * 1.1f, wide * .3f, bar, bar / 2, 0xFF6A7075);
        for (int i = 0; i < many; i++) {
            float l = x + side * .8f, t = y + wide * .2f + i * wide * .26f, w = wide - side * 1.6f;
            box(canvas, l, t, w, high, high * .27f, Look.mix(0xFF16181A, LOGOS[i], .5f));
            box(canvas, l + high * .22f, t + high * .22f, high * .56f, high * .56f, high * .17f, LOGOS[i]);
            box(canvas, l + high * 1.05f, t + high * .24f, w * .26f, high * .17f, high * .08f, 0x8CFFFFFF);
            box(canvas, l + high * 1.05f, t + high * .54f, w * .4f, high * .24f, high * .1f, 0xFFFFFFFF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(high * .09f);
            paint.setColor(Look.AMBER);
            float round = high * .23f, cx = l + w - high * .52f, cy = t + high * .5f;
            canvas.drawArc(cx - round, cy - round, cx + round, cy + round, -90, 270, false, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void chest(Canvas canvas, float x, float y, float size) {
        canvas.save();
        canvas.translate(x - size / 2, y - size / 2);
        canvas.scale(size / 64, size / 64);
        // The hole is a little larger than the lock, so there's a gap around it.
        path.rewind();
        path.addRoundRect(11, 13, 53, 51, new float[] {12, 12, 12, 12, 4.5f, 4.5f, 4.5f, 4.5f}, Path.Direction.CW);
        paint.setColor(0xFFF6F6F7);
        canvas.drawPath(path, paint);
        box(canvas, 25, 22.5f, 14, 21, 7, 0xFF16181A);
        paint.setColor(0xFF16181A);
        canvas.drawRect(11, 29.5f, 53, 33.5f, paint);
        box(canvas, 28.2f, 26, 7.6f, 14, 3.8f, 0xFFFFC24B);
        canvas.restore();
    }

    /** A plus, a tick or an exclamation mark on the phone's corner. */
    private void mark(Canvas canvas, float x, float y) {
        if (grown <= 0) return;
        canvas.save();
        canvas.scale(grown, grown, x, y);
        paint.setColor(mood == NEW ? 0xFFF3F4F5 : mood == WELL ? Look.GREEN : Look.AMBER);
        canvas.drawCircle(x, y, 14, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(2.9f);
        paint.setColor(mood == WELL ? 0xFFFFFFFF : 0xFF16181A);
        path.rewind();
        switch (mood) {
            case WELL -> { path.moveTo(x - 5.9f, y + .6f); path.lineTo(x - 1.4f, y + 5); path.lineTo(x + 6.3f, y - 4.5f); }
            case TROUBLE -> { path.moveTo(x, y - 6.2f); path.lineTo(x, y + 1.6f); path.moveTo(x, y + 6.2f); path.lineTo(x, y + 6.3f); }
            default -> { path.moveTo(x, y - 5.9f); path.lineTo(x, y + 5.9f); path.moveTo(x - 5.9f, y); path.lineTo(x + 5.9f, y); }
        }
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }
}
