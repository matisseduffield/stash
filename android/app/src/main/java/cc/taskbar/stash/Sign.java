package cc.taskbar.stash;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.List;

/** Small line drawings on a grid of 24 by 24, the same as on the PC. "o" is a circle, "O" a filled one and "r" a rounded box. */
final class Sign extends Drawable {
    static final String LINES = "M9.600 6.400 H20 M9.600 12 H20 M9.600 17.600 H20 O 5 6.400 1.300 O 5 12 1.300 O 5 17.600 1.300";
    static final String GROUPS = "r 4 4 6.800 6.800 1.800 r 13.200 4 6.800 6.800 1.800 r 4 13.200 6.800 6.800 1.800 r 13.200 13.200 6.800 6.800 1.800",
        SHIELD = "M12 3.600 L19 6.200 V11.400 C19 15.800 16.200 18.900 12 20.600 C7.800 18.900 5 15.800 5 11.400 V6.200 Z M8.800 12 L11.200 14.400 L15.400 9.800",
        PICTURE = "r 3.600 4.600 16.800 14.800 2.600 M4 16.400 L9 11.600 L13.200 15.600 L15.600 13.400 L20 17.200 O 15.400 9 1.500", UP = "M12 15.400 V5 M7.600 9.200 L12 4.800 L16.400 9.200 M5.400 19 H18.600", INFO = "o 12 12 8.400 M12 11.200 V16 O 12 8 1.100", CLOSE = "M7 7 L17 17 M17 7 L7 17";
    static final String SEARCH = "o 10.6 10.6 6.4 M15.4 15.4 L20 20", PLUS = "M12 5 V19 M5 12 H19", BACK = "M14.6 5.6 L8.4 12 L14.6 18.4",
        CLOCK = "o 12 12 8.4 M12 7.4 V12 L15 13.8", KEY = "o 8 15.6 4.2 M11.2 12.6 L19.2 4.6 M16.2 7.6 L19 10.2",
        COPY = "r 9 9 11.6 11.6 3 M5.8 15 C4.3 14.7 3.4 13.7 3.4 12.2 V6.4 C3.4 4.7 4.7 3.4 6.4 3.4 H12.2 C13.7 3.4 14.9 4.3 15 5.9",
        EYE = "M2.3 12 C4.6 7.8 8 5.6 12 5.6 C16 5.6 19.4 7.8 21.7 12 C19.4 16.2 16 18.4 12 18.4 C8 18.4 4.6 16.2 2.3 12 Z O 12 12 3",
        SHUT = "M2.3 9.6 C4.6 13.6 8 15.6 12 15.6 C16 15.6 19.4 13.6 21.7 9.6 M12 15.6 V20 M6.7 13.9 L4.2 17.8 M17.3 13.9 L19.8 17.8",
        PENCIL = "M4.4 19.6 L5.6 14.6 L15.4 4.8 L19.2 8.6 L9.4 18.4 Z M13 7.2 L16.8 11", LOCK = "r 5 10.6 14 9.8 2.8 M8.2 10.6 V7.8 C8.2 2.7 15.8 2.7 15.8 7.8 V10.6",
        FAST = "M5.6 6.4 L11.2 12 L5.6 17.6 M12.8 6.4 L18.4 12 L12.8 17.6",
        CHECK = "M5.5 12.5 L9.8 16.8 L18.7 8", ARROW = "M5 12 H18.5 M13 6.5 L18.5 12 L13 17.5", OUT = "M14 5 H19 V10 M19 5 L11 13 M17 14 V17.6 C17 18.9 15.9 20 14.6 20 H6.4 C5.1 20 4 18.9 4 17.6 V9.4 C4 8.1 5.1 7 6.4 7 H10",
        DOWN = "M12 4.600 V15 M7.600 10.800 L12 15.200 L16.400 10.800 M5.400 19 H18.600", AGAIN = "M19 6 V10.4 H14.6 M18.6 10.2 C17.5 7.3 15 5.4 12 5.4 C8.300 5.4 5.400 8.300 5.400 12 C5.400 15.700 8.300 18.600 12 18.600 C15 18.600 17.500 16.900 18.500 14.200",
        BIN = "M4.6 7 H19.4 M9.4 7 V4.6 H14.6 V7 M6.4 7 L7.2 18 C7.3 19.100 8.200 20 9.300 20 H14.700 C15.800 20 16.700 19.100 16.800 18 L17.600 7 M10.200 11 V16 M13.800 11 V16",
        SCAN = "M4 8.6 V6 C4 4.9 4.9 4 6 4 H8.6 M15.4 4 H18 C19.1 4 20 4.9 20 6 V8.6 M20 15.4 V18 C20 19.1 19.1 20 18 20 H15.4 M8.6 20 H6 C4.9 20 4 19.1 4 18 V15.4 M4 12 H20",
        FOLDER = "M3.600 7.400 C3.600 6.200 4.500 5.400 5.600 5.400 H9.400 L11.600 7.800 H18.400 C19.500 7.800 20.400 8.700 20.400 9.800 V16.800 C20.400 17.900 19.500 18.800 18.400 18.800 H5.600 C4.500 18.800 3.600 17.900 3.600 16.800 Z",
        PHONE = "r 7 3 10 18 2.6 M10.600 17.800 H13.400", PC = "r 3 4.400 18 11.800 2 M8.600 20 H15.400 M12 16.200 V20", TIMER = "o 12 13.400 7 M12 9.800 V13.400 M9.600 3.400 H14.400", FILL = "r 3.600 7.600 16.800 8.800 2.400 M7.200 12 H7.300 M10.400 12 H10.500 M13.600 10 V14",
        FINGER = "M6 8.200 C8 4.700 12.600 3.600 16 6 C18 7.400 19.200 9 19.500 11 C19.800 13.200 19.700 15.400 19.300 17.400 M4.600 11.500 C4.400 13.300 4.600 14.800 4 16.500 M12 7.900 C14.200 7.900 16 9.700 16 11.900 C16 14.900 15.700 17.500 14.700 20.100 M8 12 C8 10.800 8.500 9.700 9.300 9 M8.100 14.800 C8.100 16.800 7.600 18.500 6.800 20 M12 11.900 C12.100 15.100 11.600 17.900 10.200 20.600";
    static final String GEAR = gear();

    private static String gear() {
        StringBuilder out = new StringBuilder("o 12 12 2.9 ");
        double[][] tooth = {{-.30, 7}, {-.17, 9.4}, {.17, 9.4}, {.30, 7}};
        for (int i = 0; i < 32; i++) {
            double angle = i / 4 * Math.PI / 4 - Math.PI / 2 + tooth[i % 4][0], far = tooth[i % 4][1];
            out.append(i == 0 ? 'M' : 'L').append((float) (12 + far * Math.cos(angle))).append(' ').append((float) (12 + far * Math.sin(angle))).append(' ');
        }
        return out.append('Z').toString();
    }

    private final Path lines = new Path(), solid = new Path();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float size;

    Sign(String what, float dp, int colour) { this(what, dp, colour, 1.9f); }

    Sign(String what, float dp, int colour, float thick) {
        size = Look.dp(dp);
        ink.setColor(colour);
        ink.setStrokeWidth(thick);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        read(what);
    }

    private void read(String what) {
        if (what.isEmpty()) return;
        List<String> words = new ArrayList<>();
        for (String word : what.trim().split("\\s+")) {
            if (word.length() > 1 && Character.isLetter(word.charAt(0))) {
                words.add(word.substring(0, 1));
                words.add(word.substring(1));
            } else words.add(word);
        }
        float x = 0, y = 0;
        for (int i = 0; i < words.size(); ) {
            char what1 = words.get(i++).charAt(0);
            int many = switch (what1) { case 'M', 'L' -> 2; case 'H', 'V' -> 1; case 'C' -> 6; case 'o', 'O' -> 3; case 'r' -> 5; default -> 0; };
            float[] n = new float[many];
            for (int j = 0; j < many; j++) n[j] = Float.parseFloat(words.get(i++));
            switch (what1) {
                case 'M' -> lines.moveTo(x = n[0], y = n[1]);
                case 'L' -> lines.lineTo(x = n[0], y = n[1]);
                case 'H' -> lines.lineTo(x = n[0], y);
                case 'V' -> lines.lineTo(x, y = n[0]);
                case 'C' -> lines.cubicTo(n[0], n[1], n[2], n[3], x = n[4], y = n[5]);
                case 'o' -> lines.addCircle(n[0], n[1], n[2], Path.Direction.CW);
                case 'O' -> solid.addCircle(n[0], n[1], n[2], Path.Direction.CW);
                case 'r' -> lines.addRoundRect(new RectF(n[0], n[1], n[0] + n[2], n[1] + n[3]), n[4], n[4], Path.Direction.CW);
                default -> lines.close();
            }
        }
    }

    @Override public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().exactCenterX() - size / 2, getBounds().exactCenterY() - size / 2);
        canvas.scale(size / 24, size / 24);
        ink.setStyle(Paint.Style.STROKE);
        canvas.drawPath(lines, ink);
        ink.setStyle(Paint.Style.FILL);
        canvas.drawPath(solid, ink);
        canvas.restore();
    }

    @Override public int getIntrinsicWidth() { return Math.round(size); }
    @Override public int getIntrinsicHeight() { return Math.round(size); }
    @Override public void setAlpha(int alpha) { ink.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { ink.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
