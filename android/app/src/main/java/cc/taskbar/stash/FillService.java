package cc.taskbar.stash;

import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.app.slice.Slice;
import android.app.slice.SliceSpec;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.Dataset;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.InlinePresentation;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveInfo;
import android.service.autofill.SaveRequest;
import android.text.InputType;
import android.util.Pair;
import android.view.View;
import android.view.ViewStructure;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.view.inputmethod.InlineSuggestionsRequest;
import android.widget.RemoteViews;
import android.widget.inline.InlinePresentationSpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Offers Stash wherever there's something to sign in to. It never hands anything out by itself: what it offers is only a way to
 * open Stash, which asks for a finger, and only what's picked there is filled in.
 */
public final class FillService extends AutofillService {
    /** Only these are believed when they say which page they show. Another app could claim any. */
    private static final Set<String> BROWSERS = Set.of("com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly", "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus", "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.opera.browser", "com.opera.gx", "com.vivaldi.browser",
        "com.duckduckgo.mobile.android", "app.vanadium.browser", "org.chromium.chrome", "org.cromite.cromite");
    /** Starts anywhere, so one from before Stash was ended is never mistaken for a new one. */
    private static int asks = new java.security.SecureRandom().nextInt(1 << 30);

    @Override public void onFillRequest(FillRequest request, CancellationSignal cancel, FillCallback back) {
        List<FillContext> contexts = request.getFillContexts();
        AssistStructure screen = contexts.get(contexts.size() - 1).getStructure();
        String app = screen.getActivityComponent().getPackageName();
        if (app.equals(getPackageName())) {
            back.onSuccess(null);
            return;
        }
        Form<AutofillId> form = read(this, screen, app, (request.getFlags() & FillRequest.FLAG_MANUAL_REQUEST) != 0);
        if (form.empty() || !form.safe) {
            back.onSuccess(null);
            return;
        }
        Intent open = new Intent(this, FillActivity.class).setAction("fill " + ++asks).putExtra("user", form.user).putExtra("password", form.password).putExtra("code", form.code).putExtra("host", form.host).putExtra("app", name(this, app)).putExtra("package", app).putExtra("browser", BROWSERS.contains(app)).putExtra("sure", form.sure);
        IntentSender sender = PendingIntent.getActivity(this, asks, open, PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE).getIntentSender();
        boolean code = form.user == null && form.password == null;
        RemoteViews row = new RemoteViews(getPackageName(), R.layout.fill);
        row.setTextViewText(R.id.name, code ? "Code from Stash" : "Fill in with Stash");
        InlinePresentation inline = inline(request.getInlineSuggestionsRequest(), code ? "Code" : "Stash");
        Dataset.Builder offer = new Dataset.Builder(row);
        if (inline != null) offer.setInlinePresentation(inline);
        for (AutofillId id : ids(form)) offer.setValue(id, null);
        offer.setAuthentication(sender);
        FillResponse.Builder response = new FillResponse.Builder().addDataset(offer.build());
        if (form.password != null) {
            SaveInfo.Builder save = new SaveInfo.Builder(form.user == null ? SaveInfo.SAVE_DATA_TYPE_PASSWORD : SaveInfo.SAVE_DATA_TYPE_PASSWORD | SaveInfo.SAVE_DATA_TYPE_USERNAME, new AutofillId[] {form.password})
                .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE);
            if (form.user != null) save.setOptionalIds(new AutofillId[] {form.user});
            response.setSaveInfo(save.build());
        }
        back.onSuccess(response.build());
    }

    /** What was typed waits in here for the page that keeps it, never in anything handed through Android. */
    static Form<AutofillId> typed;

    @Override public void onSaveRequest(SaveRequest request, SaveCallback back) {
        List<FillContext> contexts = request.getFillContexts();
        Form<AutofillId> found = null;
        String app = "", earlier = "";
        // Some ask for the name on one page and for the password on the next.
        for (FillContext context : contexts) {
            app = context.getStructure().getActivityComponent().getPackageName();
            Form<AutofillId> form = read(this, context.getStructure(), app, false);
            if (!form.typedUser.isEmpty()) earlier = form.typedUser;
            if (!form.typedPassword.isEmpty()) found = form;
        }
        if (found == null || !found.safe) {
            back.onSuccess();
            return;
        }
        if (found.typedUser.isEmpty()) found.typedUser = earlier;
        typed = found;
        Intent open = new Intent(this, FillActivity.class).setAction("save " + ++asks).putExtra("host", found.host).putExtra("app", name(this, app)).putExtra("package", app).putExtra("browser", BROWSERS.contains(app)).putExtra("sure", found.sure);
        back.onSuccess(PendingIntent.getActivity(this, asks, open, PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE).getIntentSender());
    }

    static List<AutofillId> ids(Form<AutofillId> form) {
        List<AutofillId> out = new ArrayList<>();
        for (AutofillId one : new AutofillId[] {form.user, form.password, form.code}) if (one != null && !out.contains(one)) out.add(one);
        return out;
    }

    // ------------------------------------------------------------ reading what's on the screen

    private static Form<AutofillId> read(Context context, AssistStructure screen, String app, boolean asked) {
        List<Form.Box<AutofillId>> boxes = new ArrayList<>();
        Set<String> unsure = new java.util.HashSet<>();
        boolean browser = BROWSERS.contains(app) && vouched(context, app);
        for (int i = 0; i < screen.getWindowNodeCount(); i++) walk(screen.getWindowNodeAt(i).getRootViewNode(), "", true, browser, boxes, unsure);
        Form<AutofillId> out = Form.find(boxes, asked);
        out.sure = !unsure.contains(out.host);
        return out;
    }

    /** Where browsers come from. A file from the internet can have any name, also that of a browser this phone doesn't have. */
    private static final Set<String> SHOPS = Set.of("com.android.vending", "com.sec.android.app.samsungapps", "org.fdroid.fdroid", "org.fdroid.basic", "app.accrescent.client", "app.grapheneos.apps", "com.huawei.appmarket",
        "com.xiaomi.mipicks", "com.heytap.market", "com.oppo.market", "com.amazon.venezia");

    /** Came with the phone, or from a shop that knows whose name it is. From anywhere else it's an app like any other, and doesn't say which page it shows. */
    static boolean vouched(Context context, String app) {
        try {
            PackageManager all = context.getPackageManager();
            if ((all.getApplicationInfo(app, 0).flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) return true;
            String shop = all.getInstallSourceInfo(app).getInstallingPackageName();
            return shop != null && SHOPS.contains(shop) && (all.getApplicationInfo(shop, 0).flags & android.content.pm.ApplicationInfo.FLAG_INSTALLED) != 0;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }

    private static void walk(AssistStructure.ViewNode node, String host, boolean safe, boolean browser, List<Form.Box<AutofillId>> into, Set<String> unsure) {
        if (browser && node.getWebDomain() != null) {
            host = node.getWebDomain();
            safe = !"http".equals(node.getWebScheme());
            if (node.getWebScheme() == null || node.getWebScheme().isEmpty()) unsure.add(host);
        }
        if (node.getAutofillId() != null && node.getAutofillType() == View.AUTOFILL_TYPE_TEXT && node.getVisibility() == View.VISIBLE && node.isEnabled()) {
            Map<String, String> html = html(node);
            StringBuilder words = new StringBuilder();
            if (node.getAutofillHints() != null) for (String hint : node.getAutofillHints()) words.append(hint).append(' ');
            for (String one : new String[] {node.getIdEntry(), node.getHint(), html.get("name"), html.get("id"), html.get("autocomplete"), html.get("label"), html.get("placeholder"), html.get("ua-autofill-hints")}) if (one != null) words.append(one).append(' ');
            int input = node.getInputType(), kind = input & InputType.TYPE_MASK_CLASS, way = input & InputType.TYPE_MASK_VARIATION;
            String type = html.getOrDefault("type", "");
            boolean secret = type.equals("password") || kind == InputType.TYPE_CLASS_TEXT && (way == InputType.TYPE_TEXT_VARIATION_PASSWORD || way == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || way == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                || kind == InputType.TYPE_CLASS_NUMBER && way == InputType.TYPE_NUMBER_VARIATION_PASSWORD || node.getAutofillHints() != null && List.of(node.getAutofillHints()).contains(View.AUTOFILL_HINT_PASSWORD);
            boolean mail = type.equals("email") || kind == InputType.TYPE_CLASS_TEXT && (way == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || way == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
            AutofillValue value = node.getAutofillValue();
            String typed = value != null && value.isText() ? value.getTextValue().toString() : "";
            into.add(new Form.Box<>(node.getAutofillId(), words.toString(), secret, mail, kind == InputType.TYPE_CLASS_NUMBER, node.isFocused(), host, safe, typed));
        }
        for (int i = 0; i < node.getChildCount(); i++) walk(node.getChildAt(i), host, safe, browser, into, unsure);
    }

    private static Map<String, String> html(AssistStructure.ViewNode node) {
        Map<String, String> out = new HashMap<>();
        ViewStructure.HtmlInfo info = node.getHtmlInfo();
        if (info != null && info.getAttributes() != null) for (Pair<String, String> one : info.getAttributes()) if (one.first != null && one.second != null) out.put(one.first.toLowerCase(java.util.Locale.ROOT), one.second);
        return out;
    }

    /** An app is known by its name together with who signed it, so another one that takes the same name later isn't it. */
    static String name(Context context, String app) {
        try {
            Signature[] all = context.getPackageManager().getPackageInfo(app, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo.getApkContentsSigners();
            byte[] sum = MessageDigest.getInstance("SHA-256").digest(all[0].toByteArray());
            StringBuilder out = new StringBuilder(app).append(' ');
            for (byte one : sum) out.append(String.format("%02x", one));
            return out.toString();
        } catch (PackageManager.NameNotFoundException | GeneralSecurityException | RuntimeException e) {
            return "";
        }
    }

    // ------------------------------------------------------------ the keyboard's own row

    private InlinePresentation inline(InlineSuggestionsRequest request, String name) {
        if (request == null || request.getInlinePresentationSpecs().isEmpty() || request.getMaxSuggestionCount() < 1) return null;
        InlinePresentationSpec spec = request.getInlinePresentationSpecs().get(0);
        String version = "androidx.autofill.inline.ui.version:v1";
        Bundle style = spec.getStyle();
        ArrayList<String> versions = style.getStringArrayList("androidx.autofill.inline.ui.version:key");
        if (versions == null || !versions.contains(version)) return null;
        PendingIntent held = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Slice.Builder slice = new Slice.Builder(Uri.parse("inline.slice"), new SliceSpec(version, 1));
        Icon icon = Icon.createWithResource(this, R.mipmap.icon);
        icon.setTintBlendMode(android.graphics.BlendMode.DST);
        slice.addIcon(icon, null, Collections.singletonList("inline_start_icon"));
        slice.addText(name, null, Collections.singletonList("inline_title"));
        slice.addText("Fill in with Stash", null, Collections.singletonList("inline_content_description"));
        slice.addAction(held, new Slice.Builder(slice).addHints(Collections.singletonList("inline_attribution")).build(), null);
        return new InlinePresentation(Objects.requireNonNull(slice.build()), spec, false);
    }
}
