package cc.taskbar.stash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.View;

/** The way to something in another app, as four little phones that show where to press. This one is to a file in Google Drive, in Android's own list of files. */
class Way extends View {
    private static final float INSIDE = 82, HIGH = 148, GAP = 8;
    /** Where Google Drive is in logos.txt, counted from 0. */
    static final int DRIVE = 2478;

    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final TextPaint letters = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF spot = new RectF();
    private final String last;
    private final String[] names;

    /** `last` is what's to be found in My Drive, and `name` what that's called under its picture. */
    Way(Context context, String last, String name) {
        super(context);
        this.last = last;
        names = new String[] {"Three lines", "Drive", "My Drive", name};
        letters.setTypeface(Look.bold);
        setContentDescription("Press the three lines at the top left, then Drive, then My Drive, then " + last + ".");
    }

    Way(Context context, String[] names, String said) {
        super(context);
        last = "";
        this.names = names;
        letters.setTypeface(Look.bold);
        setContentDescription(said);
    }

    /** Two by two on a small screen or with large letters. */
    private static int beside(int width) { return width < Look.dp(300) || Look.sp(1) > Look.density * 1.4f ? 2 : 4; }

    private static float wide(int width) { return (width - (beside(width) - 1) * GAP * Look.density) / beside(width); }

    private static float scale(int width) { return Math.min(1.1f, wide(width) / (INSIDE * Look.density)) * Look.density; }

    private static float under() { return Look.sp(13) + 20 * Look.density; }

    @Override protected void onMeasure(int width, int height) {
        int w = MeasureSpec.getSize(width), rows = 4 / beside(w);
        setMeasuredDimension(w, Math.round(rows * (HIGH * scale(w) + under()) + (rows - 1) * 6 * Look.density));
    }

    @Override protected void onDraw(Canvas canvas) {
        int beside = beside(getWidth());
        float wide = wide(getWidth()), d = scale(getWidth()), high = HIGH * d;
        for (int i = 0; i < 4; i++) {
            float x = i % beside * (wide + GAP * Look.density), y = i / beside * (high + under() + 6 * Look.density);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF0E1011);
            canvas.drawRoundRect(x, y, x + wide, y + high, 15 * d, 15 * d, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.4f * d);
            paint.setColor(0xFF3A3F44);
            canvas.drawRoundRect(x + .7f * d, y + .7f * d, x + wide - .7f * d, y + high - .7f * d, 14.3f * d, 14.3f * d, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(d, d);
            screen(canvas, i, wide / d);
            canvas.restore();
            letters.setTextAlign(Paint.Align.CENTER);
            write(canvas, names[i], x + wide / 2, y + high + 10 * Look.density + Look.sp(13) * .5f, Look.sp(13), wide);
        }
    }

    /** What's on one of the phones, `wide` across. */
    void screen(Canvas canvas, int which, float wide) {
        letters.setTextAlign(Paint.Align.LEFT);
        switch (which) {
            case -1 -> {}
            case 0 -> {
                paint.setColor(Look.BLUE);
                canvas.drawCircle(18, 20, 12, paint);
                paint.setColor(0xFFFFFFFF);
                for (int i = -1; i < 2; i++) canvas.drawRoundRect(12.5f, 19.2f + i * 4, 23.5f, 20.8f + i * 4, .8f, .8f, paint);
                bar(canvas, 38, 20, wide - 54);
                for (int i = 0; i < 4; i++) line(canvas, 52 + i * 22, wide, i);
            }
            case 1 -> {
                line(canvas, 24, wide, 0);
                line(canvas, 44, wide, 1);
                here(canvas, 70, wide, 13);
                // Part of the logo is as blue as what it lies on.
                paint.setColor(0xFFFFFFFF);
                canvas.drawRoundRect(9, 61, 27, 79, 5, 5, paint);
                drive(canvas, 18, 70);
                write(canvas, "Drive", 31.5f, 70, 11, wide - 36);
                line(canvas, 98, wide, 0);
                line(canvas, 118, wide, 1);
            }
            case 2 -> {
                drive(canvas, 16.5f, 20);
                write(canvas, "Drive", 29, 20, 11, wide - 36);
                here(canvas, 52, wide, 13);
                folder(canvas, 16.5f, 52);
                write(canvas, "My Drive", 28, 52, 11, wide - 36);
                for (int i = 0; i < 3; i++) line(canvas, 82 + i * 20, wide, i);
            }
            default -> {
                folder(canvas, 16.5f, 20);
                write(canvas, "My Drive", 28, 20, 11, wide - 36);
                line(canvas, 48, wide, 0);
                // A long name goes on two lines, so it stays readable.
                letters.setTextSize(11);
                int cut = letters.measureText(last) > (wide - 22) * 1.1f ? last.indexOf(' ') : -1;
                float more = cut < 0 ? 0 : 5;
                here(canvas, 74 + more, wide, 13 + more);
                if (cut < 0) write(canvas, last, 11, 74, 11, wide - 22);
                else {
                    write(canvas, last.substring(0, cut), 11, 72.5f, 11, wide - 22);
                    write(canvas, last.substring(cut + 1), 11, 85.5f, 11, wide - 22);
                }
                line(canvas, 102 + 2 * more, wide, 1);
                line(canvas, 122 + 2 * more, wide, 0);
            }
        }
    }

    /** The way to a place for a new file in Google Drive. */
    static final class Save extends Way {
        Save(Context context) {
            super(context, new String[] {"Three lines", "Drive", "My Drive", "Save"}, "Press the three lines at the top left, then Drive, then My Drive, then Save.");
        }

        @Override void screen(Canvas canvas, int which, float wide) {
            super.screen(canvas, which == 3 ? -1 : which, wide);
            if (which != 3) return;
            folder(canvas, 16.5f, 20);
            write(canvas, "My Drive", 28, 20, 11, wide - 36);
            for (int i = 0; i < 3; i++) line(canvas, 48 + i * 20, wide, i);
            here(canvas, 126, wide, 13);
            letters.setTextAlign(Paint.Align.CENTER);
            write(canvas, "Save", wide / 2, 126, 11, wide - 22);
        }
    }

    /** The one to press. */
    void here(Canvas canvas, float y, float wide, float half) {
        paint.setColor(Look.BLUE);
        canvas.drawRoundRect(5, y - half, wide - 5, y + half, 8, 8, paint);
    }

    /** Something else in the list. */
    void line(Canvas canvas, float y, float wide, int which) {
        paint.setColor(0xFF2F3337);
        canvas.drawRoundRect(10, y - 6, 22, y + 6, 4, 4, paint);
        bar(canvas, 28, y, (wide - 40) * (which % 2 == 0 ? 1 : .7f));
    }

    void bar(Canvas canvas, float x, float y, float length) {
        paint.setColor(0xFF3A3F44);
        canvas.drawRoundRect(x, y - 3, x + length, y + 3, 3, 3, paint);
    }

    void folder(Canvas canvas, float x, float y) {
        paint.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(x - 6, y - 4.8f, x, y + 2, 1.6f, 1.6f, paint);
        canvas.drawRoundRect(x - 6, y - 3, x + 6, y + 4.8f, 1.6f, 1.6f, paint);
    }

    /** Google Drive's own logo, unchanged as Google asks, from the ones Stash has for logins. */
    private void drive(Canvas canvas, float x, float y) { logo(canvas, Core.picture(DRIVE), x, y, 6.5f); }

    void logo(Canvas canvas, Bitmap logo, float x, float y, float half) {
        if (logo == null) return;
        // It's drawn at a fifth of its size, which is rough without this.
        logo.setHasMipMap(true);
        paint.setColor(0xFFFFFFFF);
        spot.set(x - half, y - half, x + half, y + half);
        canvas.drawBitmap(logo, null, spot, paint);
    }

    /** On the line at `y`, and smaller if there's too little room. */
    void write(Canvas canvas, String what, float x, float y, float size, float room) {
        letters.setColor(0xFFF3F4F5);
        letters.setTextSize(size);
        letters.setTextSize(size * Math.min(1, room / letters.measureText(what)));
        canvas.drawText(what, x, y + letters.getTextSize() * .364f, letters);
    }
}
