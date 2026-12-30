package cc.taskbar.stash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;

/**
 * The chest of Stash's logo as a real one: pictures of it from closed to wide open, and the room it stands in. It's always placed by
 * its lock, as that's what has to be at the right spot. Numbers with "of it" are parts of the picture's width, so it can have any size.
 */
final class Real {
    static final int LAST = 16;
    /** The picture is this much taller than wide, and the lock is this far down in it. The closed chest itself begins and ends here, from the lock, as parts of the width. */
    private static final float TALL = 1307f / 1176, LOCK = .692f;
    static final float ABOVE = .5f, BELOW = .34f, BESIDE = .47f;
    /** The rim that what comes out of it is behind. */
    static final float RIM = -.024f;
    private static final Bitmap[] pictures = new Bitmap[LAST + 1];
    private static int asked;
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final RectF box = new RectF();
    private static final Path round = new Path();

    private static Bitmap read(Context context, int at, float much) {
        BitmapFactory.Options how = new BitmapFactory.Options();
        how.inScaled = much < 1;
        how.inDensity = 1000;
        how.inTargetDensity = Math.round(1000 * Math.min(1, much));
        try (InputStream in = context.getAssets().open("chest" + (at < 10 ? "0" : "") + at + ".webp")) {
            Bitmap out = BitmapFactory.decodeStream(in, null, how);
            if (out != null) {
                // It's also drawn far smaller than it is.
                out.setHasMipMap(true);
                out.prepareToDraw();
            }
            return out;
        } catch (IOException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Reads the others while Android asks for the finger. The ones in between are only seen for a blink, so they can be smaller. */
    static void ready(MainActivity context) {
        if (!context.opens()) return;
        int now;
        synchronized (pictures) {
            if (pictures[LAST] != null) return;
            now = ++asked;
        }
        Context app = context.getApplicationContext();
        Thread by = new Thread(() -> {
            // The most needed ones first, for a very quick finger.
            for (int at : new int[] {1, 16, 8, 4, 12, 2, 6, 10, 14, 3, 5, 7, 9, 11, 13, 15}) {
                synchronized (pictures) {
                    if (now != asked) return;
                    if (pictures[at] != null) continue;
                }
                Bitmap one = read(app, at, at == 1 || at == LAST ? 1 : .65f);
                synchronized (pictures) {
                    if (now != asked) return;
                    pictures[at] = one;
                }
            }
        }, "chest");
        by.start();
    }

    /** They're large, so they aren't kept while nobody can see them. */
    static void drop() {
        synchronized (pictures) {
            asked++;
            java.util.Arrays.fill(pictures, null);
        }
    }

    private static Bitmap picture(Context context, int at) {
        synchronized (pictures) {
            for (int off = 0; off <= LAST && at > 0; off++) {
                if (at - off > 0 && pictures[at - off] != null) return pictures[at - off];
                if (at + off <= LAST && pictures[at + off] != null) return pictures[at + off];
            }
            if (pictures[0] == null) pictures[0] = read(context, 0, 1);
            return pictures[0];
        }
    }

    /** The room: a wall with a little light on it, and the floor the chest stands on. */
    static void room(Canvas canvas, float wide, float high, float x, float y, float size, float warm) {
        paint.setAlpha(255);
        float floor = y + .17f * size;
        paint.setColor(Look.BACK);
        canvas.drawRect(0, 0, wide, high, paint);
        paint.setShader(new LinearGradient(0, floor, 0, high, 0xFF101213, 0xFF141617, Shader.TileMode.CLAMP));
        canvas.drawRect(0, floor, wide, high, paint);
        glow(canvas, x, y - .39f * size, .68f * size, .66f * size, Look.mix(0x1CFFFFFF, 0x30FFC75C, warm));
        glow(canvas, x, y + .338f * size, .54f * size, .06f * size, 0xE0000000);
    }

    /** The light that comes out of it. */
    static void light(Canvas canvas, float x, float y, float size, float much) {
        if (much > 0) glow(canvas, x, y - .07f * size, .46f * size, .57f * size, Look.mix(0x00FFC75C, 0x70FFC75C, much));
    }

    private static void glow(Canvas canvas, float x, float y, float wide, float high, int colour) {
        paint.setColor(0xFF000000);
        paint.setShader(new RadialGradient(0, 0, 100, new int[] {colour, Look.mix(colour, colour & 0xFFFFFF, .55f), colour & 0xFFFFFF}, new float[] {0, .45f, 1}, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(wide / 100, high / 100);
        canvas.drawCircle(0, 0, 100, paint);
        canvas.restore();
        paint.setShader(null);
    }

    static void chest(Context context, Canvas canvas, int at, float x, float y, float size, float much) {
        Bitmap one = picture(context, at);
        if (one == null) return;
        paint.setShader(null);
        paint.setColor(Math.round(255 * much) << 24);
        box.set(x - size / 2, y - LOCK * TALL * size, x + size / 2, y + (1 - LOCK) * TALL * size);
        canvas.drawBitmap(one, null, box, paint);
    }

    /** The round lock again, before what's still on its way out. */
    static void lock(Context context, Canvas canvas, int at, float x, float y, float size) {
        round.rewind();
        round.addCircle(x, y - .0105f * size, .117f * size, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(round);
        chest(context, canvas, at, x, y, size, 1);
        canvas.restore();
    }

    /** Where the finger goes: a round dip in the amber lock. */
    static void dip(Canvas canvas, float x, float y, float size, float much) {
        if (much <= 0) return;
        float far = .0978f * size;
        int kept = canvas.saveLayerAlpha(x - size / 8, y - size / 8, x + size / 8, y + size / 8, Math.round(255 * much));
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(0, y - far, 0, y + far, 0xFFB87604, 0xFFD6910F, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, far, paint);
        paint.setShader(new LinearGradient(0, y - far, 0, y + far, 0x66603A00, 0x66FFE3A0, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.004f * size);
        canvas.drawCircle(x, y, far, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        sign(canvas, Sign.FINGER, x, y, .122f * size, 0xFF2E1D02);
        canvas.restoreToCount(kept);
    }

    static void sign(Canvas canvas, String what, float x, float y, float size, int colour) {
        Sign sign = new Sign(what, size / Look.density, colour);
        int half = Math.round(size / 2);
        sign.setBounds(Math.round(x) - half, Math.round(y) - half, Math.round(x) + half, Math.round(y) + half);
        sign.draw(canvas);
    }

    /** A small one, on the pages before there's anything to open. */
    static final class Small extends View {
        Small(Context context) { super(context); }

        /** Where its lock is, and how large the picture is. */
        float[] at() { return new float[] {getWidth() / 2f, (ABOVE + .01f) * size(), size()}; }

        private float size() { return Math.min(getWidth(), getHeight() / (ABOVE + BELOW + .01f)); }

        @Override protected void onDraw(Canvas canvas) {
            float[] at = at();
            chest(getContext(), canvas, 0, at[0], at[1], at[2], 1);
        }
    }

    private Real() {}
}
