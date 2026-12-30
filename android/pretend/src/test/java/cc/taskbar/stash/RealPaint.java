package cc.taskbar.stash;

import android.graphics.Paint;
import android.graphics.RectF;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.io.File;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowPaint;

/** Letters as wide and high as Inter's really are, as nothing can draw here. For what has to fit. */
@Implements(Paint.class)
public class RealPaint extends ShadowPaint {
    /** The kind that words are measured with. Named by itself, or the usual one would stay on from the tests before. */
    @Implements(android.text.TextPaint.class)
    public static class Words extends RealPaint {}

    private static final FontRenderContext PLAIN = new FontRenderContext(null, true, true);
    private static final Font MEDIUM = font("Inter-Medium.otf"), BOLD = font("Inter-SemiBold.otf");

    private static Font font(String name) {
        try {
            return Font.createFont(Font.TRUETYPE_FONT, new File(System.getProperty("trial"), "../app/src/main/assets/" + name)).deriveFont(100f);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static float wide(String what, float size, boolean bold, float spacing) {
        what = what.replace("\u200B", "").replace("\uFEFF", "").replace("\u2060", "");
        return (float) (bold ? BOLD : MEDIUM).getStringBounds(what, PLAIN).getWidth() * size / 100 + spacing * size * what.length();
    }

    private float wide(String what) { return wide(what, getTextSize(), getTypeface() != null && getTypeface() == Look.bold, getLetterSpacing()); }

    @Implementation protected float measureText(String what) { return wide(what); }
    @Implementation protected float measureText(CharSequence what, int from, int to) { return wide(what.subSequence(from, to).toString()); }
    @Implementation protected float measureText(String what, int from, int to) { return wide(what.substring(from, to)); }
    @Implementation protected float measureText(char[] what, int at, int many) { return wide(new String(what, at, many)); }

    @Implementation protected float getRunAdvance(char[] what, int start, int end, int from, int to, boolean rtl, int offset) { return wide(new String(what, start, offset - start)); }
    @Implementation protected float getRunCharacterAdvance(char[] what, int start, int end, int from, int to, boolean rtl, int offset, float[] each, int at) {
        if (each != null) for (int i = start; i < end; i++) each[at + i - start] = wide(new String(what, i, 1));
        return wide(new String(what, start, offset - start));
    }
    @Implementation protected float getRunCharacterAdvance(char[] what, int start, int end, int from, int to, boolean rtl, int offset, float[] each, int at, RectF bounds, Paint.RunInfo info) {
        return getRunCharacterAdvance(what, start, end, from, to, rtl, offset, each, at);
    }
    @Implementation protected float getRunCharacterAdvance(CharSequence what, int start, int end, int from, int to, boolean rtl, int offset, float[] each, int at, RectF bounds, Paint.RunInfo info) {
        return getRunCharacterAdvance(what.toString().toCharArray(), start, end, from, to, rtl, offset, each, at);
    }
    @Implementation protected float getRunCharacterAdvance(CharSequence what, int start, int end, int from, int to, boolean rtl, int offset, float[] each, int at) {
        return getRunCharacterAdvance(what.toString().toCharArray(), start, end, from, to, rtl, offset, each, at);
    }
    @Implementation protected void getFontMetricsInt(CharSequence what, int a, int b, int c, int d, boolean rtl, Paint.FontMetricsInt out) { getFontMetricsInt(out); }
    @Implementation protected void getFontMetricsInt(char[] what, int a, int b, int c, int d, boolean rtl, Paint.FontMetricsInt out) { getFontMetricsInt(out); }
    /** Otherwise a copy has no size. */
    @Implementation protected void set(Paint from) {
        org.robolectric.shadow.api.Shadow.directlyOn(mine, Paint.class, "set", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Paint.class, from));
        setTextSize(from.getTextSize());
        setTypeface(from.getTypeface());
        setLetterSpacing(from.getLetterSpacing());
        setColor(from.getColor());
    }
    @org.robolectric.annotation.RealObject private Paint mine;
    @Implementation protected int getFontMetricsInt(Paint.FontMetricsInt out) {
        float size = getTextSize();
        if (out != null) {
            out.ascent = out.top = Math.round(-.96875f * size);
            out.descent = out.bottom = Math.round(.2412f * size);
            out.leading = 0;
        }
        return Math.round(1.21f * size);
    }
}
