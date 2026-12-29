package cc.taskbar.stash;

import java.util.List;

/** Runs without Android: `java -ea -cp ... cc.taskbar.stash.FormTest`. */
public final class FormTest {
    static Form.Box<String> box(String id, String words, String kind) { return box(id, words, kind, "github.com"); }
    static Form.Box<String> box(String id, String words, String kind, String host) {
        return new Form.Box<>(id, words, kind.contains("p"), kind.contains("m"), kind.contains("n"), kind.contains("f"), host, !kind.contains("h"), "typed " + id);
    }
    static int done;
    static void is(String what, Form<String> form, String user, String password, String code) {
        String got = form.user + " " + form.password + " " + form.code, want = user + " " + password + " " + code;
        if (!got.equals(want)) throw new AssertionError(what + ": " + got + " instead of " + want);
        done++;
    }

    public static void main(String[] none) {
        is("a sign-in", Form.find(List.of(box("s", "search q", ""), box("u", "login_field username", "f"), box("p", "password current-password", "p")), false), "u", "p", null);
        is("names that say nothing", Form.find(List.of(box("a", "f1", ""), box("b", "f2", "pf")), false), "a", "b", null);
        is("the name first, the password later", Form.find(List.of(box("i", "identifierId username", "mf")), false), "i", null, null);
        is("only the password", Form.find(List.of(box("p", "Passwd", "pf")), false), null, "p", null);
        is("a code", Form.find(List.of(box("c", "app_totp one-time-code", "nf")), false), null, null, "c");
        is("a code that looks like a password", Form.find(List.of(box("c", "otp", "pf")), false), null, null, "c");
        is("all three", Form.find(List.of(box("u", "email", "m"), box("p", "password", "pf"), box("c", "2fa code", "n")), false), "u", "p", "c");
        is("a search", Form.find(List.of(box("s", "search query", "f")), false), null, null, null);
        is("a search beside a sign-in", Form.find(List.of(box("s", "search", "f"), box("u", "user", ""), box("p", "password", "p")), false), null, null, null);
        is("a search, asked for by hand", Form.find(List.of(box("s", "search", "f")), true), "s", null, null);
        is("a newsletter", Form.find(List.of(box("n", "newsletter email", "mf")), false), null, null, null);
        is("a card", Form.find(List.of(box("n", "cc-number card", "nf"), box("v", "cvc", "nf")), false), null, null, null);
        is("a postcode", Form.find(List.of(box("z", "zip postcode verification", "nf")), false), null, null, null);
        Form<String> frame = Form.find(List.of(box("u", "username", "f"), box("p", "password", "p", "evil.example")), false);
        is("another site's box inside the page", frame, "u", null, null);
        is("nothing at all", Form.find(List.of(), true), null, null, null);
        Form<String> bare = Form.find(List.of(box("u", "username", "fh"), box("p", "password", "ph")), false);
        if (bare.safe) throw new AssertionError("a page without encryption");
        Form<String> typed = Form.find(List.of(box("u", "username", ""), box("p", "password", "p")), false);
        if (!typed.typedUser.equals("typed u") || !typed.typedPassword.equals("typed p") || !typed.host.equals("github.com")) throw new AssertionError("what was typed");
        System.out.println((done + 2) + " passed");
    }
}
