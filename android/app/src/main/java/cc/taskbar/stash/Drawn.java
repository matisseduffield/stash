package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** The drawings at the top of some pages. */
final class Drawn {
    /** The logos that are kept under those names, for the parts that show other apps. One that isn't there is left out. */
    static List<JSONObject> named(String... names) {
        JSONArray found = Core.ask("named", "names", new JSONArray(List.of(names)));
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) if (!found.isNull(i)) out.add(new JSONObject(java.util.Map.of("name", names[i], "icon", found.optInt(i))));
        return out;
    }

    /** The open chest with someone's own logos over it. Once a backup is saved they go in and it shuts. */
    static final class Into extends FrameLayout {
        private static final float[][] SPOTS = {{-122, 58, -10}, {-61, 24, 7}, {4, 42, -5}, {71, 20, 8}, {131, 56, 10}};
        private final Look.Chest chest;
        private final List<ImageView> logos = new ArrayList<>();

        Into(MainActivity app, List<JSONObject> all) {
            super(app);
            // The lid goes up beyond the chest's own box.
            setClipChildren(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            chest = new Look.Chest(app);
            chest.open = 1.2f;
            chest.light = .55f;
            FrameLayout.LayoutParams at = Look.at(120, 115, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            Look.margins(at, 0, 134, 0, 0);
            addView(chest, at);
            // On a small phone the outer ones come closer.
            float near = Math.min(1, (Look.across(app) - 28 - 46 - 16) / 2 / 131);
            for (int i = 0; i < Math.min(SPOTS.length, all.size()); i++) {
                ImageView one = Look.logo(app, all.get(i), 27, 46, 14, 0xE6131516);
                one.setElevation(Look.dp(6));
                one.setRotation(SPOTS[i][2]);
                FrameLayout.LayoutParams spot = Look.at(46, 46, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                spot.topMargin = Look.dp(SPOTS[i][1]);
                addView(one, spot);
                one.setTranslationX(Look.dp(SPOTS[i][0] * near));
                logos.add(one);
            }
        }

        /** It's kept. */
        void shut() {
            if (!Look.moves(getContext())) return;
            for (int i = 0; i < logos.size(); i++) {
                View one = logos.get(i);
                float home = one.getTranslationX();
                one.animate().cancel();
                one.animate().translationX(0).translationY(Look.dp(166) - one.getTop()).scaleX(.2f).scaleY(.2f).alpha(0).setStartDelay(60L * i).setDuration(360).setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> one.postDelayed(() -> {
                        // And there they are again: it was a copy.
                        one.setTranslationX(home);
                        one.setTranslationY(0);
                        one.animate().scaleX(1).scaleY(1).alpha(1).setStartDelay(0).setDuration(Look.SMOOTH).setInterpolator(Look.EASE);
                    }, 1500));
            }
            ValueAnimator lid = ValueAnimator.ofFloat(1, 0, 0, 0, 0, 1).setDuration(2600);
            lid.setStartDelay(420);
            lid.addUpdateListener(a -> {
                float much = (float) a.getAnimatedValue();
                chest.open = 1.2f * much;
                chest.light = .55f * much;
                chest.invalidate();
            });
            lid.start();
        }
    }

    /** The chest, and what's in it on its way to where the copies go. */
    static final class Sent extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Look.Chest chest;
        private final Bitmap logo;
        private final Sign folder = new Sign(Sign.FOLDER, 52, Look.AMBER), mark;
        private final boolean well;
        private ValueAnimator moving;
        /** Where the brightest dot is, and how large the mark is. */
        private float dot = 3, much = 1;

        Sent(MainActivity app, Bitmap logo, boolean well) {
            super(app);
            this.logo = logo;
            this.well = well;
            mark = new Sign(well ? Sign.CHECK : "M12 5.4 V13 M12 18.2 V18.3", 20, well ? 0xFFFFFFFF : Look.INK, 2.6f);
            chest = new Look.Chest(app);
            chest.lock = well ? Look.GREEN : Look.AMBER;
            int wide = Look.dp(106), high = Look.dp(101);
            chest.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY));
            chest.layout(0, 0, wide, high);
        }

        /** Until it's known whether it's there. */
        void goes() {
            much = 0;
            move(ValueAnimator.ofFloat(-1, 6).setDuration(900), true, a -> dot = a);
        }

        /** It's there, and the mark says so. It grows from its middle. */
        void came() {
            much = 0;
            move(ValueAnimator.ofFloat(0, 1).setDuration(Look.SMOOTH), false, a -> much = a);
        }

        private void move(ValueAnimator by, boolean on, java.util.function.Consumer<Float> to) {
            if (moving != null) moving.cancel();
            invalidate();
            if (!Look.moves(getContext())) {
                much = on ? 0 : 1;
                return;
            }
            moving = by;
            if (on) by.setRepeatCount(ValueAnimator.INFINITE);
            by.setInterpolator(on ? new android.view.animation.LinearInterpolator() : new android.view.animation.OvershootInterpolator(1.6f));
            by.addUpdateListener(a -> {
                to.accept((float) a.getAnimatedValue());
                invalidate();
            });
            by.start();
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (moving != null) moving.cancel();
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = Look.density, wide = getWidth() / d, far = Math.min(1, (wide - 40) / 304), y = 87;
            canvas.scale(d, d);
            // Both sides are as far from the edge, closer together on a small phone.
            canvas.translate(wide / 2, y);
            canvas.scale(far, far);
            canvas.save();
            canvas.translate(-152, -50.5f);
            canvas.scale(1 / d, 1 / d);
            chest.draw(canvas);
            canvas.restore();
            for (int i = 0; i < 5; i++) {
                float near = Math.max(0, 1 - Math.abs(i - dot) / 3.2f);
                paint.setColor(Look.mix(well ? 0x336FE3A0 : 0x33FFC75C, well ? 0xFF6FE3A0 : 0xFFFFC75C, near));
                canvas.drawCircle(-22 + i * 12.5f, 0, 3.4f, paint);
            }
            RectF tile = new RectF(54, -49, 152, 49);
            paint.setColor(0xFF0F1112);
            canvas.drawRoundRect(tile, 28, 28, paint);
            paint.setColor(0xFFFFFFFF);
            if (logo != null) canvas.drawBitmap(logo, null, new RectF(74, -29, 132, 29), paint);
            else sign(canvas, folder, tile.centerX(), 0, 52);
            if (much > 0) {
                canvas.translate(tile.right - 9, tile.bottom - 9);
                canvas.scale(much, much);
                paint.setColor(well ? 0xFF1D4A31 : 0xFF4B3620);
                canvas.drawCircle(0, 0, 21, paint);
                paint.setColor(well ? Look.GREEN : Look.AMBER);
                canvas.drawCircle(0, 0, 17, paint);
                sign(canvas, mark, 0, 0, 20);
            }
        }

        private void sign(Canvas canvas, Sign what, float x, float y, float size) {
            canvas.save();
            canvas.translate(x - size / 2, y - size / 2);
            canvas.scale(1 / Look.density, 1 / Look.density);
            what.setBounds(0, 0, Look.dp(size), Look.dp(size));
            what.draw(canvas);
            canvas.restore();
        }
    }

    /** What filling in looks like: a phone with a login on it, and Stash saying that it was filled in. Switched off the boxes stay empty. */
    static final class Filled extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Bitmap logo;
        private final Look.Chest chest;
        private final boolean on;
        private float much = 1;

        Filled(MainActivity app, boolean on, boolean moves) {
            super(app);
            this.on = on;
            List<JSONObject> found = named("netflix");
            logo = found.isEmpty() ? null : Core.picture(found.get(0).optInt("icon"));
            chest = new Look.Chest(app);
            chest.measure(MeasureSpec.makeMeasureSpec(Look.dp(22), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Look.dp(21), MeasureSpec.EXACTLY));
            chest.layout(0, 0, Look.dp(22), Look.dp(21));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (!moves) return;
            much = 0;
            ValueAnimator comes = ValueAnimator.ofFloat(0, 1).setDuration(900);
            comes.setStartDelay(220);
            comes.setInterpolator(new android.view.animation.LinearInterpolator());
            comes.addUpdateListener(a -> {
                much = (float) a.getAnimatedValue();
                invalidate();
            });
            comes.start();
        }

        /** From 0 to 1 between those two moments, soft at its end. */
        private float when(float from, float to) { return Look.EASE.getInterpolation(Math.max(0, Math.min(1, (much - from) / (to - from)))); }

        @Override protected void onDraw(Canvas canvas) {
            float d = Look.density, wide = getWidth() / d, high = getHeight() / d;
            canvas.scale(d, d);
            float left = wide / 2 - 110, right = left + 220;
            RectF phone = new RectF(left, 30, right, high + 60);
            paint.setColor(0xFF101213);
            canvas.drawRoundRect(phone, 30, 30, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            paint.setColor(0xFF6B7280);
            canvas.drawRoundRect(phone, 30, 30, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
            if (logo != null) canvas.drawBitmap(logo, null, new RectF(wide / 2 - 17, 52, wide / 2 + 17, 86), paint);
            for (int i = 0; i < 2; i++) {
                float top = 102 + i * 47, in = on ? when(.05f + i * .2f, .4f + i * .2f) : 0;
                RectF box = new RectF(left + 18, top, right - 18, top + 38);
                paint.setColor(0xFF25292C);
                canvas.drawRoundRect(box, 11, 11, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.4f);
                paint.setColor(Look.mix(0xFF3A3F44, Look.BLUE, in));
                canvas.drawRoundRect(box, 11, 11, paint);
                paint.setStyle(Paint.Style.FILL);
                if (in == 0) continue;
                paint.setColor(Look.TEXT);
                canvas.save();
                canvas.clipRect(box.left, box.top, box.left + 12 + (box.width() - 12) * in, box.bottom);
                if (i == 0) write(canvas, "alex@example.com", box.left + 12, box.centerY(), 13, Look.medium);
                else for (int j = 0; j < 10; j++) canvas.drawCircle(box.left + 14.5f + j * 8.8f, box.centerY(), 2.4f, paint);
                canvas.restore();
            }
            float up = when(.55f, 1), room = Math.min(292, wide - 40), top = high - 68 + 18 * (1 - up);
            RectF pill = new RectF(wide / 2 - room / 2, top, wide / 2 + room / 2, top + 52);
            int layer = canvas.saveLayerAlpha(pill.left - 24, pill.top - 24, pill.right + 24, pill.bottom + 40, Math.round(255 * up));
            paint.setShadowLayer(14, 0, 8, 0x80000000);
            paint.setColor(0xFFF3F4F5);
            canvas.drawRoundRect(pill, 26, 26, paint);
            paint.clearShadowLayer();
            paint.setColor(Look.INK);
            canvas.drawCircle(pill.left + 27, pill.centerY(), 19, paint);
            canvas.save();
            canvas.translate(pill.left + 16, pill.centerY() - 10.4f);
            canvas.scale(1 / d, 1 / d);
            chest.draw(canvas);
            canvas.restore();
            paint.setColor(0xFF16181A);
            write(canvas, on ? "Filled in by Stash" : "Fill in with Stash", pill.left + 58, pill.centerY(), 15, Look.bold);
            paint.setColor(on ? Look.GREEN : 0xFFC9CDD1);
            float x = pill.right - 30, y = pill.centerY();
            canvas.drawCircle(x, y, 12, paint);
            if (!on) {
                canvas.restoreToCount(layer);
                return;
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2);
            paint.setColor(0xFFFFFFFF);
            canvas.drawLines(new float[] {x - 4.2f, y + .4f, x - 1.3f, y + 3.4f, x - 1.3f, y + 3.4f, x + 4.4f, y - 3}, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(layer);
        }

        private void write(Canvas canvas, String what, float x, float y, float size, android.graphics.Typeface letters) {
            paint.setTypeface(letters);
            paint.setTextSize(size);
            canvas.drawText(what, x, y + size * .364f, paint);
        }
    }

    /** Where to press in Brave or Chrome so that it asks Stash. */
    static final class Steps extends Way {
        private final Bitmap logo;

        Steps(Context context, String browser, Bitmap logo) {
            super(context, new String[] {"Settings", "Autofill", "Another", "Start again"}, "Open " + browser + "'s settings, press \"Autofill services\", choose \"another service\", and start " + browser + " again.");
            this.logo = logo;
        }

        @Override void screen(Canvas canvas, int which, float wide) {
            letters.setTextAlign(Paint.Align.LEFT);
            switch (which) {
                case 0 -> {
                    bar(canvas, 11, 20, wide * .36f);
                    paint.setColor(Look.BLUE);
                    canvas.drawCircle(wide - 18, 20, 12, paint);
                    paint.setColor(0xFFFFFFFF);
                    for (int i = -1; i < 2; i++) canvas.drawCircle(wide - 18, 20 + i * 5, 1.5f, paint);
                    for (int i = 0; i < 4; i++) line(canvas, 52 + i * 22, wide, i);
                }
                case 1 -> {
                    line(canvas, 24, wide, 0);
                    line(canvas, 44, wide, 1);
                    here(canvas, 72, wide, 14);
                    write(canvas, "Autofill", 11.5f, 72, 11, wide - 22);
                    line(canvas, 100, wide, 0);
                    line(canvas, 120, wide, 1);
                }
                case 2 -> {
                    line(canvas, 24, wide, 0);
                    round(canvas, 48, 0xFF5A5E61, false);
                    bar(canvas, 28, 48, (wide - 40) * .8f);
                    here(canvas, 76, wide, 14);
                    round(canvas, 76, 0xFFFFFFFF, true);
                    write(canvas, "Another", 28, 76, 11, wide - 36);
                    line(canvas, 104, wide, 1);
                }
                default -> logo(canvas, logo, wide / 2, 70, 21);
            }
        }

        private void round(Canvas canvas, float y, int colour, boolean on) {
            paint.setColor(colour);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            canvas.drawCircle(17, y, 5.6f, paint);
            paint.setStyle(Paint.Style.FILL);
            if (on) canvas.drawCircle(17, y, 2.6f, paint);
        }
    }

    private Drawn() {}
}
