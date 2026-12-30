package cc.taskbar.stash;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Right after unlocking: the chest opens, and what's on the first page comes out of it and lands where it is there. The page is ready under it all the while. */
final class Rise extends View {
    private static final int LONG = 760;
    private final MainActivity app;
    private final float x, y, full, dip, pressed;
    private float size;
    private final ValueAnimator clock = ValueAnimator.ofFloat(0, LONG).setDuration(LONG);
    private float now;
    private final List<View> hidden = new ArrayList<>();

    /** With where the chest's lock is in the window, how large it is, how much of the dip for the finger there is, and how far the chest is pressed in. */
    Rise(MainActivity app, float[] chest) {
        super(app);
        this.app = app;
        x = chest[0];
        y = chest[1];
        size = full = chest[2];
        dip = chest[3];
        pressed = chest[4];
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        clock.setInterpolator(null);
        clock.addUpdateListener(a -> {
            now = (float) a.getAnimatedValue();
            // On the page itself they'd be seen twice. Drawn here they aren't touched by that.
            for (View one : cards()) if (!hidden.contains(one)) {
                hidden.add(one);
                one.setAlpha(0);
            }
            invalidate();
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator over) { app.risen(Rise.this); }
        });
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Once the page under it was laid out, as that takes the longest.
        post(() -> { if (isAttachedToWindow()) clock.start(); });
    }

    @Override protected void onDetachedFromWindow() {
        clock.removeAllListeners();
        clock.cancel();
        for (View one : hidden) one.setAlpha(1);
        super.onDetachedFromWindow();
    }

    /** Whoever presses wants to go on. That press isn't for the page yet, which they can't see. */
    @Override public boolean onTouchEvent(MotionEvent touch) {
        if (touch.getActionMasked() == MotionEvent.ACTION_DOWN) post(() -> app.risen(this));
        return true;
    }

    /** Nothing of what's inside is drawn unless it's open, whatever else happens. */
    private List<View> cards() { return Core.open() && app.pages.size() == 1 && app.pages.get(0) instanceof ListPage page ? page.first() : List.of(); }

    private static float part(float now, float from, float to) { return Math.max(0, Math.min(1, (now - from) / (to - from))); }
    private static float out(float t) { return 1 - (1 - t) * (1 - t) * (1 - t); }
    private static float both(float t) { return t * t * (3 - 2 * t); }

    @Override protected void onDraw(Canvas canvas) {
        List<View> all = cards();
        // The lock turns green first, only then does the lid go up.
        float green = part(now, 0, 80), lid = part(now, 70, 440), gone = part(now, 550, LONG);
        size = full * (1 - pressed * (1 - both(part(now, 0, 120))));
        int at = 1 + Math.round(lid * (Real.LAST - 1));
        if (gone < 1) {
            int kept = gone > 0 ? canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * (1 - gone))) : canvas.save();
            Real.room(canvas, getWidth(), getHeight(), x, y, full, out(lid));
            Real.light(canvas, x, y, size, out(lid));
            if (green < 1) {
                Real.chest(app, canvas, 0, x, y, size, 1);
                Real.dip(canvas, x, y, size, dip);
            }
            Real.chest(app, canvas, at, x, y, size, green);
            canvas.restoreToCount(kept);
        }
        for (int i = 0; i < all.size(); i++) card(canvas, all.get(i), i);
        if (gone < 1) {
            int kept = canvas.saveLayerAlpha(x - size / 5, y - size / 5, x + size / 5, y + size / 5, Math.round(255 * green * (1 - gone)));
            // What has landed isn't behind it any more.
            if (!all.isEmpty() && now < 450) Real.lock(app, canvas, at, x, y, size);
            Real.sign(canvas, Sign.CHECK, x, y - .008f * size, .1f * size, 0xFFFFFFFF);
            canvas.restoreToCount(kept);
        }
    }

    private final int[] mine = new int[2], its = new int[2];

    /** One of them on its way: straight up out of the chest first, then to its place. */
    private void card(Canvas canvas, View card, int i) {
        float t = part(now, 160 + i * 35, 600 + i * 30);
        if (t == 0 || card.getWidth() == 0) return;
        getLocationInWindow(mine);
        card.getLocationInWindow(its);
        float left = its[0] - mine[0], top = its[1] - mine[1], wide = card.getWidth(), high = card.getHeight(), rim = y + Real.RIM * size;
        float small = Math.min(.8f, .72f * size / wide), up = part(t, 0, .5f), over = both(part(t, .3f, 1));
        // Above the rim by then, and only as far as there's room.
        float from = rim + high * small * .6f, peak = Math.max(high * small * .5f, rim - high * small * (.62f + .25f * (3 - i)));
        float scale = small + (1 - small) * over, middleX = x + (left + wide / 2 - x) * over, risen = from + (peak - from) * out(up), middleY = risen + (top + high / 2 - risen) * over;
        canvas.save();
        if (t < .42f) canvas.clipRect(0, 0, getWidth(), rim);
        canvas.translate(middleX - wide * scale / 2, middleY - high * scale / 2);
        canvas.scale(scale, scale);
        card.draw(canvas);
        canvas.restore();
    }
}
