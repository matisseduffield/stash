package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import org.json.JSONObject;

/** The colours, letters and pieces every page is made of. */
final class Look {
    static final int INK = 0xFF0B0C0D, BACK = 0xFF16181A, CARD = 0xFF202325, TILE = 0xFF2A2D30, LIT = 0xFF5A5E61, LINE = 0xFF2D3134, TEXT = 0xFFF3F4F5, QUIET = 0xFF9CA1A6, FAINT = 0xFF7F858A,
        BLUE = 0xFF3F82EE, AMBER = 0xFFFFC75C, GREEN = 0xFF34C16B, RED = 0xFFFF8A80, ORANGE = 0xFFF59A22, PURPLE = 0xFF8B7BFF, PINK = 0xFFEB5A8D, GREY = 0xFF6B7280, TEAL = 0xFF12A5B5;
    static final int QUICK = 140, SMOOTH = 220;
    static final PathInterpolator EASE = new PathInterpolator(.2f, .8f, .2f, 1);
    static Typeface medium, bold;
    static float density = 1;

    static void ready(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        if (medium != null) return;
        medium = Typeface.createFromAsset(context.getAssets(), "Inter-Medium.otf");
        bold = Typeface.createFromAsset(context.getAssets(), "Inter-SemiBold.otf");
    }

    static int dp(float n) { return Math.round(n * density); }

    static boolean moves(Context context) { return ValueAnimator.areAnimatorsEnabled(); }

    /** The green tick once something is copied, for a second and a half. With Android's animations off it's there at once, and gone at once. */
    static void tick(View page, java.util.function.Consumer<Float> shown, Runnable over) {
        page.removeCallbacks(over);
        if (!moves(page.getContext())) {
            shown.accept(1f);
            page.postDelayed(over, 1500);
            return;
        }
        ValueAnimator out = ValueAnimator.ofFloat(0, 1, 1, 1, 1, 0).setDuration(1500);
        out.addUpdateListener(a -> shown.accept((float) a.getAnimatedValue()));
        out.start();
    }

    /** What a press and holding it do, for who hears Stash instead of seeing it. What it is comes first, from its own words. */
    static void does(View view, String press, String hold) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View of, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(of, info);
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, press));
                if (hold != null) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, hold));
            }
        });
    }

    /** A narrow screen, or larger letters than usual, so not everything fits on one line. */
    static boolean tight(Context context) {
        android.content.res.Configuration now = context.getResources().getConfiguration();
        return now.fontScale > 1 || now.screenWidthDp < 400;
    }

    /** Goes on to another line where it would be cut off, but only on such a screen. */
    static TextView whole(TextView words, int lines) {
        if (!tight(words.getContext())) return words;
        words.setSingleLine(false);
        words.setMaxLines(lines);
        words.setEllipsize(TextUtils.TruncateAt.END);
        return words;
    }

    /** How wide those words are, or the longest line of them, in dp. */
    static float wide(TextView words) {
        float most = 0;
        for (String line : words.getText().toString().split("\n")) most = Math.max(most, words.getPaint().measureText(line));
        return most / density;
    }

    /** How wide the screen is, or Stash's part of it, in dp. */
    static float across(Context context) { return context.getResources().getConfiguration().screenWidthDp; }

    static SharedPreferences settings(Context context) { return context.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    static TextView text(Context context, String what, float size, boolean strong, int colour) {
        TextView out = new TextView(context);
        out.setText(what);
        dress(out, size, strong, colour);
        out.setSingleLine();
        out.setEllipsize(TextUtils.TruncateAt.END);
        return out;
    }

    static TextView words(Context context, String what, float size, int colour) {
        TextView out = text(context, what, size, false, colour);
        out.setSingleLine(false);
        out.setEllipsize(null);
        out.setLineSpacing(0, 1.18f);
        return out;
    }

    private static void dress(TextView view, float size, boolean strong, int colour) {
        view.setTypeface(strong ? bold : medium);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(colour);
        view.setIncludeFontPadding(false);
    }

    /** Somewhere to type. The keyboard is asked not to learn from it, which most keyboards keep to. */
    static EditText field(Context context, String hint, boolean secret) {
        EditText out = new Box(context, secret);
        dress(out, 16, false, TEXT);
        out.setHint(hint);
        out.setHintTextColor(FAINT);
        out.setBackground(null);
        out.setPadding(0, 0, 0, 0);
        out.setSingleLine();
        out.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_DONE);
        out.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        out.setTypeface(medium);
        out.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        // Nothing of it goes to the state Android keeps when it closes an app.
        out.setSaveEnabled(false);
        return out;
    }

    /** What's copied out of a secret one by hand is cleared again too, like everything else that Stash copies. */
    static final class Box extends EditText {
        private final boolean secret;
        Runnable copied = () -> {};
        private String hint;
        private int hinted = 100;

        Box(Context context, boolean secret) {
            super(context);
            this.secret = secret;
        }

        /** Its hint in smaller letters rather than cut off, with large letters on a narrow screen. */
        @Override protected void onMeasure(int width, int height) {
            CharSequence now = getHint();
            if (now != null && MeasureSpec.getMode(width) != MeasureSpec.UNSPECIFIED) {
                String words = now.toString();
                float room = MeasureSpec.getSize(width) - getCompoundPaddingLeft() - getCompoundPaddingRight() - dp(2), needs = getPaint().measureText(words);
                int part = needs <= room || room <= 0 ? 100 : Math.max(50, (int) (100 * room / needs));
                if (part != hinted || !words.equals(hint)) {
                    hinted = part;
                    hint = words;
                    android.text.SpannableString small = new android.text.SpannableString(words);
                    if (part < 100) small.setSpan(new android.text.style.RelativeSizeSpan(part / 100f), 0, words.length(), 0);
                    setHint(small);
                }
            }
            super.onMeasure(width, height);
        }

        @Override public boolean onTextContextMenuItem(int id) {
            if (!secret || id != android.R.id.copy && id != android.R.id.cut) return super.onTextContextMenuItem(id);
            int from = Math.min(getSelectionStart(), getSelectionEnd()), to = Math.max(getSelectionStart(), getSelectionEnd());
            // Not while it can't be seen: Android doesn't offer it then either.
            if (from < 0 || from == to || getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod) return true;
            Clip.copy(getContext(), getText().subSequence(from, to).toString());
            if (id == android.R.id.cut) getText().delete(from, to); else setSelection(to);
            copied.run();
            return true;
        }
    }

    static GradientDrawable round(int colour, float radius) {
        GradientDrawable out = new GradientDrawable();
        out.setColor(colour);
        out.setCornerRadius(dp(radius));
        return out;
    }

    static GradientDrawable slope(int from, int to, float radius) {
        GradientDrawable out = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {from, to});
        out.setCornerRadius(dp(radius));
        return out;
    }

    static ImageView sign(Context context, String what, float size, int colour) {
        ImageView out = new ImageView(context);
        out.setScaleType(ImageView.ScaleType.CENTER);
        out.setImageDrawable(new Sign(what, size, colour));
        return out;
    }

    /** What every line and page has at its side: a white drawing on black, so only logos and what matters have a colour. */
    static ImageView tile(Context context, String what, float size, float radius, int colour) {
        ImageView out = sign(context, what, size, colour);
        out.setBackground(round(INK, radius));
        return out;
    }

    /** A drawing to press, with room around it for a finger. */
    static ImageView button(Context context, String what, float size, int colour, String name, Runnable action) {
        ImageView out = sign(context, what, size, colour);
        out.setContentDescription(name);
        press(out, 14, action);
        return out;
    }

    static TextView button(Context context, String words, boolean main, Runnable action) {
        TextView out = text(context, words, 16, true, main ? 0xFF16181A : TEXT);
        out.setGravity(Gravity.CENTER);
        out.setBackground(round(main ? 0xFFF3F4F5 : TILE, 14));
        press(out, 14, action);
        return out;
    }

    static void press(View view, float radius, Runnable action) {
        view.setClickable(true);
        view.setFocusable(true);
        view.setForeground(new Grow(view, dp(radius)));
        view.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            action.run();
        });
    }

    static LinearLayout column(Context context) {
        LinearLayout out = new LinearLayout(context);
        out.setOrientation(LinearLayout.VERTICAL);
        return out;
    }

    static LinearLayout row(Context context) {
        LinearLayout out = new LinearLayout(context);
        out.setGravity(Gravity.CENTER_VERTICAL);
        return out;
    }

    static LinearLayout card(Context context) {
        LinearLayout out = column(context);
        out.setBackground(round(CARD, 16));
        out.setClipToOutline(true);
        return out;
    }

    /** Adds something `width` by `height` dp, where 0 is as large as it needs to be and -1 all there is. Returns its layout for the margins. */
    static LinearLayout.LayoutParams add(LinearLayout to, View what, float width, float height) {
        LinearLayout.LayoutParams out = new LinearLayout.LayoutParams(size(width), size(height));
        to.addView(what, out);
        return out;
    }

    /** Adds something that takes the room that's left. */
    static void fill(LinearLayout to, View what) {
        boolean down = to.getOrientation() == LinearLayout.VERTICAL;
        to.addView(what, new LinearLayout.LayoutParams(down ? -1 : 0, down ? 0 : -2, 1));
    }

    static FrameLayout.LayoutParams at(float width, float height, int gravity) { return new FrameLayout.LayoutParams(size(width), size(height), gravity); }

    static int size(float n) { return n == 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : n < 0 ? ViewGroup.LayoutParams.MATCH_PARENT : dp(n); }

    static void margins(ViewGroup.MarginLayoutParams of, float left, float top, float right, float bottom) { of.setMargins(dp(left), dp(top), dp(right), dp(bottom)); }

    static void pad(View view, float left, float top, float right, float bottom) { view.setPadding(dp(left), dp(top), dp(right), dp(bottom)); }

    static void rule(LinearLayout card, float left) {
        View line = new View(card.getContext());
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.7f)));
        at.setMargins(dp(left), 0, dp(16), 0);
        card.addView(line, at);
    }

    private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    /** How long ago that was, in words. In unix seconds. All of Stash is in English, so this is too, whatever the phone is in. */
    static String ago(long when) {
        String out = since(when);
        return Character.toUpperCase(out.charAt(0)) + out.substring(1);
    }

    /** The same to go on with after another word, like "Changed". */
    static String since(long when) {
        long gone = Core.now() / 1000 - when;
        // The clocks of two devices are never quite the same.
        if (gone < 90 && gone > -86_400) return "just now";
        if (gone >= 0 && gone < 3600) return many(gone / 60, "minute");
        if (gone >= 0 && gone < 86_400) return many(gone / 3600, "hour");
        java.time.LocalDate day = day(when);
        long days = java.time.temporal.ChronoUnit.DAYS.between(day, day(Core.now() / 1000));
        if (days == 1) return "yesterday";
        if (days > 1 && days < 7) return many(days, "day");
        return day.getDayOfMonth() + " " + MONTHS[day.getMonthValue() - 1] + " " + day.getYear();
    }

    private static String many(long many, String what) { return many + " " + what + (many == 1 ? " ago" : "s ago"); }

    private static java.time.LocalDate day(long when) { return java.time.Instant.ofEpochSecond(when).atZone(java.time.ZoneId.systemDefault()).toLocalDate(); }

    static int mix(int from, int to, float much) {
        float less = 1 - much;
        return Color.argb((int) (Color.alpha(from) * less + Color.alpha(to) * much), (int) (Color.red(from) * less + Color.red(to) * much),
            (int) (Color.green(from) * less + Color.green(to) * much), (int) (Color.blue(from) * less + Color.blue(to) * much));
    }

    static float sp(float n) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, n, android.content.res.Resources.getSystem().getDisplayMetrics()); }

    /** Six numbers read better in two halves. */
    static String spaced(String code) {
        int half = code.length() / 2;
        return code.length() < 6 || code.length() % 2 == 1 ? code : code.substring(0, half) + " " + code.substring(half);
    }

    /** The whole seconds a code still counts, so from 30 down to 1. */
    static long seconds(long period) { return (period * 1000 - Core.now() % (period * 1000) + 999) / 1000; }

    /** How much time a code has left, as a ring that empties around the seconds. It turns into a green tick when the code is copied. */
    static void ring(Canvas canvas, Paint paint, android.text.TextPaint letters, float x, float y, float radius, long period, float copied) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (copied < 1 && period > 0) {
            long gone = Core.now() % (period * 1000);
            float left = 1 - gone / (period * 1000f);
            boolean soon = left * period <= 5;
            int alpha = Math.round(255 * (1 - copied));
            paint.setStrokeWidth(radius * .2f);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(alpha * 26 / 255);
            canvas.drawCircle(x, y, radius, paint);
            paint.setColor(soon ? RED : AMBER);
            paint.setAlpha(alpha);
            canvas.drawArc(x - radius, y - radius, x + radius, y + radius, -90, 360 * left, false, paint);
            String seconds = "" + seconds(period);
            Paint.Align before = letters.getTextAlign();
            letters.setTypeface(bold);
            letters.setTextAlign(Paint.Align.CENTER);
            letters.setTextSize(radius * .88f);
            letters.setTextSize(letters.getTextSize() * Math.min(1, radius * 1.4f / letters.measureText(seconds)));
            letters.setColor(soon ? 0xFFFF9A92 : TEXT);
            letters.setAlpha(alpha);
            canvas.drawText(seconds, x, y + letters.getTextSize() * .364f, letters);
            letters.setTextAlign(before);
        }
        if (copied > 0) {
            // It grows from the middle.
            float r = radius * copied;
            paint.setStrokeWidth(radius * .28f);
            paint.setColor(0xFF7FE0A2);
            canvas.drawLine(x - r * .75f, y + r * .05f, x - r * .2f, y + r * .6f, paint);
            canvas.drawLine(x - r * .2f, y + r * .6f, x + r * .8f, y - r * .55f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    static final java.util.Map<Integer, Integer> TINTS = new java.util.HashMap<>();

    /** The colour of a logo, calm enough to lie behind white letters. White and grey logos get a grey. */
    static int tint(Integer icon, String name) {
        if (icon == null) return new Logo(null, name, 1).colour;
        return TINTS.computeIfAbsent(icon, one -> tint(Core.picture(one)));
    }

    static int tint(android.graphics.Bitmap picture) {
        if (picture == null) return 0xFF454A51;
        double red = 0, green = 0, blue = 0, all = 0;
        float[] hsv = new float[3];
        int step = Math.max(1, picture.getWidth() / 26);
        for (int y = 0; y < picture.getHeight(); y += step) for (int x = 0; x < picture.getWidth(); x += step) {
            int colour = picture.getPixel(x, y);
            Color.colorToHSV(colour, hsv);
            double much = Color.alpha(colour) / 255.0 * hsv[1] * hsv[1] * hsv[2];
            red += Color.red(colour) * much; green += Color.green(colour) * much; blue += Color.blue(colour) * much; all += much;
        }
        if (all < 12) return 0xFF454A51;
        Color.RGBToHSV((int) (red / all), (int) (green / all), (int) (blue / all), hsv);
        hsv[1] = Math.min(hsv[1], .68f);
        // A dark logo needs a darker card to be seen on.
        hsv[2] = Math.max(.24f, Math.min(.5f, hsv[2] * .58f - .06f));
        return Color.HSVToColor(hsv);
    }

    /** A login's logo, or its first letter on a colour when it has none. */
    static Drawable logo(Integer icon, String name, float size) { return new Logo(icon, name, dp(size)); }

    /** A logo on a dark tile of its own. */
    static ImageView logo(Context context, JSONObject of, float size, float box, float radius, int back) {
        ImageView out = new ImageView(context);
        out.setScaleType(ImageView.ScaleType.CENTER);
        out.setImageDrawable(logo(of.isNull("icon") ? null : of.optInt("icon"), of.optString("name"), size));
        out.setBackground(round(back, radius));
        return out;
    }

    /** Up to that many logos, each a little over the one before, with an edge in the colour of what they lie on. */
    /** One logo, or two that belong together: smaller, the second a little lower and over the first. Both are as large as each other as a whole. */
    static FrameLayout pair(Context context, List<JSONObject> all, int back, int edge) {
        FrameLayout out = new FrameLayout(context);
        out.setClipChildren(false);
        if (all.size() == 1) {
            out.addView(logo(context, all.get(0), 26, 42, 13, back), at(42, 42, Gravity.CENTER));
            return out;
        }
        for (int i = 0; i < 2; i++) {
            ImageView one = logo(context, all.get(i), 19, 30, 10, back);
            GradientDrawable around = round(back, 12.5f);
            around.setStroke(dp(2.5f), edge);
            one.setBackground(around);
            FrameLayout.LayoutParams at = at(35, 35, i == 0 ? Gravity.TOP | Gravity.LEFT : Gravity.BOTTOM | Gravity.RIGHT);
            margins(at, i == 0 ? -2.5f : 0, i == 0 ? -2.5f : 0, i == 0 ? 0 : -2.5f, i == 0 ? 0 : -2.5f);
            out.addView(one, at);
        }
        return out;
    }

    static LinearLayout stack(Context context, List<JSONObject> all, int most, float size, float box, float radius, float over, int back, int edge) {
        LinearLayout out = row(context);
        out.setClipChildren(false);
        for (int i = 0; i < Math.min(most, all.size()); i++) {
            ImageView one = logo(context, all.get(i), size, box, radius, back);
            GradientDrawable around = round(back, radius + 3);
            around.setStroke(dp(3), edge);
            one.setBackground(around);
            margins(add(out, one, box + 6, box + 6), i == 0 ? -3 : -over - 6, 0, i == Math.min(most, all.size()) - 1 ? -3 : 0, 0);
        }
        return out;
    }

    /** Light in the middle of a card, getting dark towards its edges. */
    static GradientDrawable shine(int from, int to, float far, float high, float radius) {
        GradientDrawable out = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {from, to});
        out.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        out.setGradientRadius(dp(far));
        out.setGradientCenter(.5f, high);
        out.setCornerRadius(dp(radius));
        return out;
    }

    static final class Logo extends Drawable {
        private static final int[] COLOURS = {0xFF8A3D46, 0xFF3D5C8A, 0xFF3F7A56, 0xFF7A5A34, 0xFF5E4A8A, 0xFF2F7178};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Bitmap picture;
        private final String letter;
        private final int size, colour;

        Logo(Integer icon, String name, int size) {
            this.size = size;
            picture = icon == null ? null : Core.picture(icon);
            String start = name.trim();
            letter = start.isEmpty() ? "?" : new String(Character.toChars(start.codePointAt(0))).toUpperCase(java.util.Locale.ROOT);
            colour = COLOURS[Math.floorMod(start.toLowerCase(java.util.Locale.ROOT).hashCode(), COLOURS.length)];
        }

        @Override public void draw(Canvas canvas) {
            RectF spot = new RectF(0, 0, size, size);
            spot.offset(getBounds().exactCenterX() - size / 2f, getBounds().exactCenterY() - size / 2f);
            if (picture != null) {
                canvas.drawBitmap(picture, null, spot, paint);
                return;
            }
            int before = paint.getAlpha();
            paint.setColor(colour);
            paint.setAlpha(before);
            canvas.drawRoundRect(spot, size * .26f, size * .26f, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(before * 220 / 255);
            paint.setTypeface(bold);
            paint.setTextSize(size * .46f);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(letter, spot.centerX(), spot.centerY() + size * .165f, paint);
            // Or it would be a little paler each time it's drawn.
            paint.setAlpha(before);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Lets what's small to press be pressed a little beside it too, where nothing else is, as a finger is wider than it looks. */
    static void reach(ViewGroup in) { in.setTouchDelegate(new Reach(in)); }

    private static final class Reach extends TouchDelegate {
        private final ViewGroup in;
        private View on;

        Reach(ViewGroup in) {
            super(new Rect(), in);
            this.in = in;
        }

        /** Where a finger finds it: at least 44 by 44. */
        private static Rect around(View one) {
            Rect out = new Rect(one.getLeft(), one.getTop(), one.getRight(), one.getBottom());
            out.inset(-Math.max(0, dp(44) - out.width() + 1) / 2, -Math.max(0, dp(44) - out.height() + 1) / 2);
            return out;
        }

        private View at(float x, float y) {
            for (int i = 0; i < in.getChildCount(); i++) {
                View one = in.getChildAt(i);
                if (one.getVisibility() == View.VISIBLE && one.isClickable() && around(one).contains((int) x, (int) y)) return one;
            }
            return null;
        }

        @Override public boolean onTouchEvent(MotionEvent touch) {
            int what = touch.getActionMasked();
            if (what == MotionEvent.ACTION_DOWN) on = at(touch.getX(), touch.getY());
            if (on == null) return false;
            View one = on;
            if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) on = null;
            MotionEvent there = MotionEvent.obtain(touch);
            // In its middle, or well outside of it once the finger has moved away.
            Rect near = around(one);
            near.inset(-dp(8), -dp(8));
            if (near.contains((int) touch.getX(), (int) touch.getY())) there.setLocation(one.getWidth() / 2f, one.getHeight() / 2f);
            else there.setLocation(-dp(99), -dp(99));
            boolean out = one.dispatchTouchEvent(there);
            there.recycle();
            return out;
        }

        @Override public AccessibilityNodeInfo.TouchDelegateInfo getTouchDelegateInfo() {
            java.util.Map<android.graphics.Region, View> out = new java.util.HashMap<>();
            for (int i = 0; i < in.getChildCount(); i++) if (in.getChildAt(i).getVisibility() == View.VISIBLE && in.getChildAt(i).isClickable()) out.put(new android.graphics.Region(around(in.getChildAt(i))), in.getChildAt(i));
            // Android wants at least one.
            return out.isEmpty() ? super.getTouchDelegateInfo() : new AccessibilityNodeInfo.TouchDelegateInfo(out);
        }
    }

    /** What shows that something is pressed: it grows from the middle. */
    static final class Grow extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final View view;
        private final float radius;
        private float much;
        private ValueAnimator moving;

        Grow(View view, float radius) {
            this.view = view;
            this.radius = radius;
            paint.setColor(0xFFFFFFFF);
        }

        @Override protected boolean onStateChange(int[] state) {
            boolean on = false;
            for (int one : state) on |= one == android.R.attr.state_pressed || one == android.R.attr.state_focused && !view.isInTouchMode();
            float to = on ? 1 : 0;
            if (moving != null) moving.cancel();
            moving = ValueAnimator.ofFloat(much, to).setDuration(QUICK);
            moving.setInterpolator(EASE);
            moving.addUpdateListener(a -> {
                much = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            moving.start();
            return true;
        }

        @Override public boolean isStateful() { return true; }

        @Override public void draw(Canvas canvas) {
            if (much == 0) return;
            RectF spot = new RectF(getBounds());
            float less = (1 - much) * .16f;
            spot.inset(spot.width() * less, spot.height() * less);
            paint.setAlpha(Math.round(much * 20));
            canvas.drawRoundRect(spot, radius, radius, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The chest. `open` is how far its lid is up, and `light` how much comes out of it. */
    static final class Chest extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path lid = new Path(), box = new Path();
        float open, light;
        /** The colour of its lock, if it's not to go by how far it's open. */
        int lock;

        Chest(Context context) {
            super(context);
            lid.moveTo(11, 29.5f); lid.lineTo(11, 25); lid.cubicTo(11, 18.4f, 16.4f, 13, 23, 13); lid.lineTo(41, 13); lid.cubicTo(47.6f, 13, 53, 18.4f, 53, 25); lid.lineTo(53, 29.5f);
            lid.lineTo(39, 29.5f); lid.cubicTo(39, 20.2f, 25, 20.2f, 25, 29.5f); lid.close();
            box.moveTo(11, 33.5f); box.lineTo(25, 33.5f); box.lineTo(25, 36.5f); box.cubicTo(25, 45.8f, 39, 45.8f, 39, 36.5f); box.lineTo(39, 33.5f); box.lineTo(53, 33.5f);
            box.lineTo(53, 46.5f); box.cubicTo(53, 49, 51, 51, 48.5f, 51); box.lineTo(15.5f, 51); box.cubicTo(13, 51, 11, 49, 11, 46.5f); box.close();
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = getWidth() / 46f;
            canvas.scale(scale, scale);
            canvas.translate(-9, -9);
            if (light > 0) {
                paint.setShader(new android.graphics.RadialGradient(0, 0, 30, new int[] {mix(0x00FFE6A0, 0xF0FFE6A0, light), 0x00FFC75C}, null, android.graphics.Shader.TileMode.CLAMP));
                canvas.save();
                canvas.translate(32, 31 - 3 * open);
                canvas.scale(1, .28f + .26f * light);
                canvas.drawCircle(0, 0, 30, paint);
                canvas.restore();
                paint.setShader(null);
            }
            paint.setColor(0xFFF6F6F7);
            canvas.drawPath(box, paint);
            canvas.save();
            // With light in it, it opens like a lid does: from its back, a little askew.
            canvas.translate(0, -(5 + 2 * light) * open);
            canvas.rotate(-7 * light * open, 11, 29);
            canvas.drawPath(lid, paint);
            canvas.restore();
            paint.setColor(lock != 0 ? lock : mix(0xFFFFC24B, GREEN, light > 0 && open < .95f ? 0 : Math.min(1, open)));
            canvas.drawRoundRect(28.2f, 26, 35.8f, 40, 3.8f, 3.8f, paint);
        }
    }

    /** A switch, like the ones on the PC. */
    static final class Toggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean on;
        private float much;

        Toggle(Context context, boolean on) {
            super(context);
            this.on = on;
            much = on ? 1 : 0;
        }

        boolean on() { return on; }

        void turn(boolean to) {
            on = to;
            ValueAnimator moving = ValueAnimator.ofFloat(much, to ? 1 : 0).setDuration(QUICK);
            moving.setInterpolator(EASE);
            moving.addUpdateListener(a -> {
                much = (float) a.getAnimatedValue();
                invalidate();
            });
            moving.start();
        }

        @Override protected void onMeasure(int width, int height) { setMeasuredDimension(dp(46), dp(28)); }

        @Override protected void onDraw(Canvas canvas) {
            float high = getHeight(), half = high / 2;
            paint.setColor(mix(0xFF45494D, BLUE, much));
            canvas.drawRoundRect(0, 0, getWidth(), high, half, half, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(half + (getWidth() - high) * much, half, half - dp(3), paint);
        }
    }

    private Look() {}
}
