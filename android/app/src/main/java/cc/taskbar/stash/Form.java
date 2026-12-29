package cc.taskbar.stash;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Finds out which boxes of a page or an app are for the username, the password and the code. Nothing of Android's in here, so it can be tested anywhere. */
final class Form<Id> {
    /** One box somebody could type in, in the order they're on the page. */
    record Box<Id>(Id id, String words, boolean secret, boolean mail, boolean number, boolean focused, String host, boolean safe, String typed) {}

    Id user, password, code;
    /** The page it's on, or nothing if it's an app's own. */
    String host = "";
    String typedUser = "", typedPassword = "";
    /** A page that comes without encryption gets nothing. */
    boolean safe = true;
    /** Without a word on whether it's encrypted, nothing goes in there without asking. */
    boolean sure = true;

    private static final List<String> CODES = List.of("one-time-code", "onetimecode", "one_time", "smsotp", "2faapp", "otp", "totp", "2fa", "mfa", "twofactor", "two-factor", "two_factor", "authenticator", "verification", "verify_code", "securitycode", "passcode");
    private static final List<String> USERS = List.of("username", "user_name", "user-name", "userid", "user_id", "user-id", "login", "email", "e-mail", "emailaddress", "identifier", "account", "signin", "sign_in", "loginfmt");
    private static final List<String> OTHERS = List.of("search", "newsletter", "subscribe", "coupon", "promo", "postcode", "zip", "cc-", "card", "cvc", "cvv", "first", "last-name", "given-name", "family-name", "address-line", "birthday", "comment", "query");
    private static final Set<String> BARE = Set.of("user", "id", "mail", "member");

    static <Id> Form<Id> find(List<Box<Id>> all, boolean asked) {
        Form<Id> out = new Form<>();
        Box<Id> focus = all.stream().filter(Box::focused).findFirst().orElse(null);
        // The page the pressed box belongs to decides. A box from another site inside it is left alone.
        Box<Id> any = focus != null ? focus : all.stream().filter(box -> box.secret).findFirst().orElse(all.isEmpty() ? null : all.get(0));
        if (any == null) return out;
        List<Box<Id>> boxes = all.stream().filter(box -> box.host.equals(any.host)).collect(java.util.stream.Collectors.toList());
        out.host = any.host;
        Box<Id> password = null, user = null, code = null;
        int from = focus == null ? -1 : boxes.indexOf(focus);
        for (int i = 0; i < boxes.size(); i++) {
            Box<Id> box = boxes.get(i);
            if (isCode(box)) {
                if (code == null || box == focus) code = box;
            } else if (box.secret && (password == null || box == focus)) password = box;
        }
        int at = password == null ? -1 : boxes.indexOf(password);
        // With a password there, the name is what's typed just before it.
        for (int i = at - 1; i >= 0 && user == null; i--) if (isUser(boxes.get(i))) user = boxes.get(i);
        for (int i = at - 1; i >= 0 && user == null; i--) if (plain(boxes.get(i))) user = boxes.get(i);
        if (focus != null && focus != password && focus != code && isUser(focus)) user = focus;
        if (user == null && password == null) user = boxes.stream().filter(Form::isUser).findFirst().orElse(null);
        // Someone asked for it themselves, so it's for the box they're in.
        if (asked && focus != null && focus != password && focus != code && focus != user) {
            if (focus.secret) password = focus; else user = focus;
        }
        // A box that's none of these is left in peace: a search, say, on a page with a sign-in somewhere else.
        if (focus != null && focus != user && focus != password && focus != code) return new Form<Id>().on(any.host);
        out.user = id(user);
        out.password = id(password);
        out.code = id(code);
        out.typedUser = user == null ? "" : user.typed;
        out.typedPassword = password == null ? "" : password.typed;
        for (Box<Id> one : java.util.Arrays.asList(user, password, code)) if (one != null && !one.safe) out.safe = false;
        return out;
    }

    boolean empty() { return user == null && password == null && code == null; }

    private Form<Id> on(String host) {
        this.host = host;
        return this;
    }

    private static <Id> Id id(Box<Id> box) { return box == null ? null : box.id; }

    private static boolean has(String words, List<String> any) {
        for (String one : any) if (words.contains(one)) return true;
        return false;
    }

    private static boolean isCode(Box<?> box) {
        String words = box.words.toLowerCase(Locale.ROOT);
        return !words.contains("password") && !words.contains("zip") && !words.contains("post") && has(words, CODES);
    }

    private static boolean plain(Box<?> box) { return !box.secret && !isCode(box) && !has(box.words.toLowerCase(Locale.ROOT), OTHERS); }

    private static boolean isUser(Box<?> box) {
        if (!plain(box)) return false;
        String words = box.words.toLowerCase(Locale.ROOT);
        if (box.mail || has(words, USERS)) return true;
        for (String word : words.split("[^a-z0-9]+")) if (BARE.contains(word)) return true;
        return false;
    }
}
