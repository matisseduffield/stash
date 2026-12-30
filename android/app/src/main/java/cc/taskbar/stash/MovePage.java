package cc.taskbar.stash;

import android.graphics.Canvas;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** For a phone that doesn't say where it wants the finger: the chest's lock goes to where someone touches the screen. */
final class MovePage extends Page {
    private float down;

    MovePage(MainActivity app) {
        super(app);
        down = Spot.down(app);
        setClipChildren(false);
        addView(new Place(), new LayoutParams(-1, -1));
        LinearLayout all = Look.column(app);
        TextView save = Look.button(app, "Save", true, () -> {
            Spot.own(app, down);
            app.onBackPressed();
            app.again();
        });
        save.setTextSize(15);
        Look.pad(save, 16, 0, 16, 0);
        head(all, "Move the lock", save);
        TextView how = Look.words(app, "Put your finger where your phone asks for it.", 16, Look.QUIET);
        how.setGravity(Gravity.CENTER);
        Look.margins(Look.add(all, how, -1, 0), 32, 14, 32, 0);
        if (Spot.own(app)) {
            TextView back = Look.button(app, "Let my phone decide", false, () -> {
                Spot.own(app, 0);
                app.onBackPressed();
                app.again();
            });
            back.setTextSize(15);
            Look.pad(back, 18, 0, 18, 0);
            LinearLayout.LayoutParams at = Look.add(all, back, 0, 44);
            Look.margins(at, 0, 18, 0, 0);
            at.gravity = Gravity.CENTER_HORIZONTAL;
        }
        addView(all, Look.at(-1, 0, Gravity.TOP));
    }

    private final class Place extends View {
        private final int[] mine = new int[2];

        Place() {
            super(app);
            setContentDescription("The chest. Its lock goes to where you touch.");
        }

        private float tall() { return getHeight() + app.root.getPaddingTop() + app.root.getPaddingBottom(); }

        @Override public boolean onTouchEvent(MotionEvent touch) {
            getLocationInWindow(mine);
            down = Math.max(.45f, Math.min(.96f, (touch.getY() + mine[1]) / tall()));
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            getLocationInWindow(mine);
            canvas.translate(0, -mine[1]);
            float wide = getWidth(), y = down * tall(), size = Math.min(wide * .919f, Look.dp(400)), fits = Math.max(size * .72f, Math.min(size, (tall() + Look.dp(4) - y) / Real.BELOW));
            Real.room(canvas, wide, tall(), wide / 2, y, fits, 0);
            Real.chest(app, canvas, 0, wide / 2, y, fits, 1);
            Real.dip(canvas, wide / 2, y, fits, 1);
        }
    }
}
