package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The new version, on a sheet from below with the chest standing on it. Pressed, the button itself becomes the bar, and the chest opens as it fills.
 * Sparks come out of it meanwhile.
 * The same sheet says when something went wrong, and once more when the new one is in.
 */
final class Newer extends FrameLayout {
    private enum How { ASKS, GOES, FAILS, CAME }

    private final MainActivity app;
    private final View shade;
    private Panel panel;
    private Look.Chest chest;
    private TextView title, more, other;
    private Bar bar;
    private How how;
    private ValueAnimator colours, rising;
    private boolean leaving;
    private final long since = android.os.SystemClock.uptimeMillis();
    /** How far it's shown to be, which follows how far it is. */
    private float shown;
    private long last;

    Newer(MainActivity app) {
        super(app);
        this.app = app;
        setFilterTouchesWhenObscured(true);
        setClickable(true);
        // The light, the sparks and the lid go beyond the sheet.
        setClipChildren(false);
        shade = new View(app);
        // What's behind is out of focus too where Android can do that, so it needs less.
        shade.setBackgroundColor(Build.VERSION.SDK_INT >= 31 ? 0xA8090A0B : 0xD0090A0B);
        shade.setOnClickListener(v -> outside());
        shade.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(shade, new LayoutParams(-1, -1));
        build();
        shade.setAlpha(0);
        rise(0, 1, null);
    }

    /** Up from below, or down again. What's behind it goes out of focus meanwhile. */
    private void rise(float from, float to, Runnable then) {
        if (rising != null) rising.cancel();
        rising = ValueAnimator.ofFloat(from, to).setDuration(to > 0 ? 340 : Look.SMOOTH);
        rising.setInterpolator(Look.EASE);
        rising.addUpdateListener(a -> up((float) a.getAnimatedValue()));
        rising.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { if (then != null) then.run(); }
        });
        up(from);
        rising.start();
    }

    private float up;

    private void up(float much) {
        up = much;
        shade.setAlpha(much);
        panel.setTranslationY((1 - much) * (panel.getHeight() == 0 ? Look.dp(620) : panel.getHeight()));
        if (Build.VERSION.SDK_INT >= 31) app.root.setRenderEffect(much < .05f ? null : android.graphics.RenderEffect.createBlurEffect(Look.dp(5) * much, Look.dp(5) * much, Shader.TileMode.CLAMP));
    }

    void leave() {
        leaving = true;
        rise(up, 0, () -> { if (getParent() != null) ((ViewGroup) getParent()).removeView(this); });
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (rising != null) rising.cancel();
        if (colours != null) colours.cancel();
        if (Build.VERSION.SDK_INT >= 31 && !app.asks()) app.root.setRenderEffect(null);
    }

    /** One that's on its way out takes no more presses, and one that just came none yet: that finger was meant for what lay under it. */
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent touch) { return leaving || android.os.SystemClock.uptimeMillis() - since < 400 || super.dispatchTouchEvent(touch); }

    @Override protected void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        Look.ready(app);
        removeView(panel);
        build();
        up(up);
    }

    private void build() {
        float high = getResources().getConfiguration().screenHeightDp, size = high < 480 ? 64 : high < 700 ? 104 : 136;
        panel = new Panel(size, size * .62f);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setClickable(true);
        panel.setAccessibilityPaneTitle("New version");
        chest = new Look.Chest(app);
        chest.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Its lid needs room to go up.
        Look.margins(Look.add(panel, chest, size, size * 44 / 46), 0, 10, 0, high < 480 ? 8 : 26);
        title = Look.words(app, "", 26, Look.TEXT);
        title.setTypeface(Look.bold);
        title.setGravity(Gravity.CENTER);
        title.setAccessibilityHeading(true);
        title.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        Look.add(panel, title, -1, 0);
        more = Look.words(app, "", 15.5f, Look.QUIET);
        more.setGravity(Gravity.CENTER);
        Look.margins(Look.add(panel, more, -1, 0), 0, 8, 0, high < 480 ? 14 : 30);
        bar = new Bar();
        Look.add(panel, bar, -1, Math.max(58, Look.sp(17) / Look.density * 2.4f));
        // Only words, and nothing behind them when pressed either. A finger still finds it: it's far larger than it looks.
        other = Look.text(app, "", 13.5f, false, Look.QUIET);
        other.setGravity(Gravity.CENTER);
        other.setClickable(true);
        other.setFocusable(true);
        other.setOnClickListener(v -> second());
        Look.margins(Look.add(panel, other, 160, Math.max(44, Look.sp(13.5f) / Look.density * 2)), 0, 5, 0, 0);
        // As high as the edge of the screen, with what's Android's own kept free.
        Look.pad(panel, 24, 0, 24, 6);
        panel.setPadding(panel.getPaddingLeft(), 0, panel.getPaddingRight(), panel.getPaddingBottom() + app.root.getPaddingBottom());
        LayoutParams at = new LayoutParams(Look.across(app) > 520 ? Look.dp(480) : -1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.topMargin = app.root.getPaddingTop();
        addView(panel, at);
        how = null;
        again();
    }

    /** Something changed about it. */
    void again() {
        How now = Renew.going() ? How.GOES : Renew.wrong() != null ? How.FAILS : Renew.came(app) ? How.CAME : How.ASKS;
        String found = Renew.found(app);
        if (now == How.ASKS && found == null) {
            app.asked(false);
            return;
        }
        other.setVisibility(now == How.CAME ? GONE : now == How.GOES && !Renew.stops() ? INVISIBLE : VISIBLE);
        if (now == how) return;
        How before = how;
        how = now;
        int size = Renew.size(app);
        String name = now == How.CAME ? SettingsPage.version(app) : found;
        say(before != null, switch (now) {
            case ASKS -> "A new Stash is here";
            case GOES -> "Updating Stash";
            case FAILS -> "That didn't work";
            case CAME -> "You're up to date";
        }, switch (now) {
            case ASKS -> SettingsPage.version(app) + "  \u2192  " + name + (size == 0 ? "" : "  \u00B7  " + size + " MB");
            case GOES -> "It closes for a moment at the end";
            case FAILS -> Renew.wrong() + " Nothing has changed.";
            case CAME -> "This is Stash " + name;
        });
        // An arrow is nothing to listen to.
        more.setContentDescription(now == How.ASKS ? "From " + SettingsPage.version(app) + " to " + name + (size == 0 ? "" : ", " + size + " megabytes") : null);
        other.setText(now == How.GOES ? "Stop" : "Maybe later");
        if (now == How.GOES) {
            shown = 0;
            last = 0;
        }
        colour(now == How.CAME ? Look.GREEN : now == How.FAILS ? Look.AMBER : Look.BLUE, before != null);
        // Closed first, so it can be seen to open.
        if (now == How.CAME) {
            chest.open = 0;
            ValueAnimator opens = ValueAnimator.ofFloat(0, 1).setDuration(520);
            opens.setStartDelay(260);
            opens.setInterpolator(new android.view.animation.OvershootInterpolator(1.6f));
            opens.addUpdateListener(a -> open((float) a.getAnimatedValue()));
            opens.start();
        } else if (now != How.GOES) shut();
        bar.to(now, before != null);
    }

    private void open(float much) {
        chest.open = much;
        chest.light = Math.max(0, Math.min(1, much));
        chest.invalidate();
        panel.invalidate();
    }

    private void shut() {
        ValueAnimator shuts = ValueAnimator.ofFloat(chest.open, 0).setDuration(Look.SMOOTH);
        shuts.addUpdateListener(a -> { if (how != How.GOES) open((float) a.getAnimatedValue()); });
        shuts.start();
    }

    private void say(boolean moves, String first, String second) {
        TextView[] all = {title, more};
        String[] what = {first, second};
        for (int i = 0; i < 2; i++) {
            TextView one = all[i];
            String to = what[i];
            one.animate().cancel();
            one.setText(to);
            if (!moves) continue;
            one.setAlpha(0);
            one.animate().alpha(1).setDuration(Look.SMOOTH);
        }
    }

    private void colour(int to, boolean moves) {
        if (colours != null) colours.cancel();
        if (!moves) {
            panel.glow(to);
            return;
        }
        int from = panel.glow;
        colours = ValueAnimator.ofFloat(0, 1).setDuration(Look.SMOOTH);
        colours.addUpdateListener(a -> panel.glow(Look.mix(from, to, (float) a.getAnimatedValue())));
        colours.start();
    }

    private void press() {
        switch (how) {
            case ASKS, FAILS -> Renew.now(app);
            case CAME -> done();
            default -> {}
        }
    }

    private void second() {
        if (how == How.GOES) Renew.stop(); else outside();
    }

    private void done() {
        Renew.seen(app);
        app.asked(false);
    }

    /** Back, or a press beside it. While it's going it goes on without being seen, and comes back for the end. */
    void outside() {
        if (leaving) return;
        if (how == How.CAME) done();
        else if (how != How.GOES) {
            app.asked(false);
            Renew.later(app);
        } else if (Renew.stops()) app.asked(false);
    }

    /** The sheet itself, with a light behind the chest. */
    private final class Panel extends LinearLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float chest, down;
        private int glow = Look.BLUE;
        private final long since = android.os.SystemClock.uptimeMillis();

        Panel(float chest, float down) {
            super(app);
            this.chest = chest;
            this.down = down;
            setWillNotDraw(false);
            setClipChildren(false);
            setClipToPadding(false);
        }

        void glow(int colour) {
            glow = colour;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float top = Look.dp(down), round = Look.dp(32), wide = getWidth();
            RectF all = new RectF(0, top, wide, getHeight() + round);
            light(canvas, .46f);
            paint.setShader(new LinearGradient(0, top, 0, top + Look.dp(150), 0xFF25292D, 0xFF1B1D1F, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(all, round, round, paint);
            canvas.save();
            canvas.clipRect(0, top, wide, getHeight());
            light(canvas, .3f);
            canvas.restore();
            sparks(canvas);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, Look.dp(.8f)));
            paint.setShader(new LinearGradient(0, top, 0, top + round, 0x30FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(all, round, round, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
        }

        /** Gold ones, out of the chest and up, for as long as it's open. */
        private void sparks(Canvas canvas) {
            float open = Math.min(1, Newer.this.chest.light);
            if (open < .05f || !Look.moves(app)) return;
            float time = (android.os.SystemClock.uptimeMillis() - since) / 1000f, x = getWidth() / 2f, y = Look.dp(10 + chest * .42f), wide = Look.dp(chest);
            for (int i = 0; i < 16; i++) {
                float speed = .34f + i * 7 % 5 * .06f, at = (time * speed + i * .618f) % 1, side = (i * .381f % 1 - .5f) * 2;
                float shine = (float) Math.sin(at * Math.PI) * open;
                paint.setColor(i % 3 == 0 ? 0xFFFFFFFF : 0xFFFFD27A);
                paint.setAlpha(Math.round(225 * shine));
                canvas.drawCircle(x + side * wide * (.34f + .42f * at) + (float) Math.sin(time * 1.7f + i) * Look.dp(3), y - at * wide * (.62f + i % 4 * .12f), Look.dp(1) + Look.dp(2) * (i % 3) / 2.5f * shine, paint);
            }
            paint.setAlpha(255);
            if (isAttachedToWindow()) postInvalidateOnAnimation();
        }

        private void light(Canvas canvas, float much) {
            float x = getWidth() / 2f, y = Look.dp(down), far = Look.dp(chest * 1.45f);
            int full = glow & 0xFFFFFF | Math.round(255 * much) << 24;
            paint.setShader(new RadialGradient(x, y, far, new int[] {full, Look.mix(full, glow & 0xFFFFFF, .62f), glow & 0xFFFFFF}, new float[] {0, .5f, 1}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, far, paint);
            paint.setShader(null);
        }
    }

    /** The button. Pressed, its blue draws back to the left and fills up again as the bar. */
    private final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint letters = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Path inside = new Path();
        /** From a button, 0, to a bar, 1. */
        private float much;
        private int from = Look.BLUE, to = Look.BLUE;
        private String words = "Update";
        private ValueAnimator turning;
        private int told = -1;

        Bar() {
            super(app);
            letters.setTypeface(Look.bold);
            letters.setColor(0xFFFFFFFF);
            Look.press(this, 18, Newer.this::press);
            setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View of, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(of, info);
                    info.setClassName(how == How.GOES ? "android.widget.ProgressBar" : "android.widget.Button");
                }
            });
        }

        void to(How now, boolean moves) {
            boolean goes = now == How.GOES;
            if (!goes) words = now == How.ASKS ? "Update" : now == How.FAILS ? "Try again" : "Done";
            setContentDescription(goes ? Renew.doing() : words);
            setClickable(!goes);
            told = -1;
            int colour = now == How.CAME ? Look.GREEN : Look.BLUE;
            if (turning != null) turning.cancel();
            float start = much, end = goes ? 1 : 0;
            from = moves ? to : colour;
            to = colour;
            if (!moves) {
                much = end;
                invalidate();
                return;
            }
            turning = ValueAnimator.ofFloat(0, 1).setDuration(320);
            turning.setInterpolator(Look.EASE);
            turning.addUpdateListener(a -> {
                much = start + (end - start) * (float) a.getAnimatedValue();
                invalidate();
            });
            turning.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            float wide = getWidth(), high = getHeight(), round = Look.dp(18);
            if (how == How.GOES) step();
            // What it lies in, seen as soon as the blue draws back.
            paint.setColor(0xFF0E0F11);
            canvas.drawRoundRect(0, 0, wide, high, round, round, paint);
            float edge = Look.dp(4) * much, least = high - 2 * edge;
            float full = edge + least + (wide - 2 * edge - least) * (1 - much * (1 - shown)) - least * much * Math.max(0, 1 - shown * 12);
            inside.rewind();
            inside.addRoundRect(edge, edge, full, high - edge, round - edge, round - edge, Path.Direction.CW);
            int colour = Look.mix(from, to, turning == null ? 1 : turning.getAnimatedFraction());
            paint.setColor(0xFFFFFFFF);
            // Upright as a button, along its length as a bar.
            paint.setShader(new LinearGradient(0, 0, full * much, high * (1 - much) + .1f, Look.mix(Look.mix(colour, 0xFFFFFFFF, .11f), Look.mix(colour, 0xFF000000, .1f), much), Look.mix(Look.mix(colour, 0xFF000000, .09f), Look.mix(colour, 0xFFFFFFFF, .28f), much), Shader.TileMode.CLAMP));
            canvas.drawPath(inside, paint);
            paint.setShader(null);
            canvas.save();
            canvas.clipPath(inside);
            paint.setColor(0x38FFFFFF);
            canvas.drawRect(0, edge, wide, edge + Math.max(1, Look.dp(1)), paint);
            canvas.restore();
            letters.setTextSize(Look.sp(17));
            float base = high / 2 + letters.getTextSize() * .364f, off = Math.max(0, 1 - much * 2), on = Math.max(0, much * 2 - 1);
            if (off > 0) {
                boolean tick = words.equals("Done");
                float room = tick ? Look.dp(30) : 0, x = (wide - letters.measureText(words) - room) / 2;
                letters.setAlpha(Math.round(255 * off));
                canvas.drawText(words, x + room, base, letters);
                if (tick) {
                    paint.setColor(Color.argb(Math.round(255 * off), 255, 255, 255));
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(Look.dp(2.4f));
                    float y = high / 2, one = Look.dp(1);
                    canvas.drawLine(x + one, y + one, x + 6 * one, y + 6 * one, paint);
                    canvas.drawLine(x + 6 * one, y + 6 * one, x + 16 * one, y - 5 * one, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            if (on > 0) {
                String part = Math.round(shown * 100) + "%", doing = Renew.doing();
                float side = Look.dp(20), room = wide - 2 * side - letters.measureText("100%") - Look.dp(12);
                letters.setTextSize(letters.getTextSize() * Math.min(1, room / Math.max(1, letters.measureText(doing))));
                letters.setAlpha(Math.round(255 * on));
                letters.setShadowLayer(Look.dp(2), 0, Look.dp(1), 0x70000000);
                canvas.drawText(doing, side, base, letters);
                letters.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(part, wide - side, base, letters);
                letters.setTextAlign(Paint.Align.LEFT);
                letters.clearShadowLayer();
            }
        }

        /** Follows how far it is. Android's own part at the end takes a few seconds and says nothing, so there it slows down instead of standing still. */
        private void step() {
            long now = android.os.SystemClock.uptimeMillis();
            boolean end = !Renew.stops();
            float where = end ? .985f : Renew.part(), wait = end ? 2200 : 220;
            if (last != 0) shown += (where - shown) * (1 - (float) Math.exp((last - now) / wait));
            last = now;
            open(shown * .8f);
            int tens = (int) (shown * 10);
            if (tens != told) {
                told = tens;
                setContentDescription(Renew.doing() + ", " + tens * 10 + " percent");
            }
            postInvalidateOnAnimation();
        }
    }
}
