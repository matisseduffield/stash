package cc.taskbar.stash;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.security.keystore.StrongBoxUnavailableException;
import android.util.Base64;
import java.security.GeneralSecurityException;
import java.security.ProviderException;
import java.security.KeyStore;
import java.security.UnrecoverableKeyException;
import java.util.Arrays;
import java.util.function.Consumer;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Unlocking with a finger. The master password isn't kept anywhere. What's kept are the two keys of the store, sealed with a key
 * that never leaves the phone's own security chip, and that the chip only uses once for each finger it has recognised. Adding
 * another finger to the phone makes that key worthless, and after a restart or a week the master password is asked for again.
 */
final class Finger {
    private static final String NAME = "stash finger", STORE = "AndroidKeyStore";
    private static final long WEEK = 7 * 86_400_000L;

    static boolean possible(Context context) {
        return context.getSystemService(BiometricManager.class).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
            && context.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    static boolean on(Context context) { return Look.settings(context).contains("finger"); }

    /** Is a finger enough right now? */
    static boolean enough(Context context) {
        SharedPreferences kept = Look.settings(context);
        long typed = kept.getLong("typed", 0), now = Core.now();
        return on(context) && possible(context) && kept.getInt("boot", -1) == boot(context) && now >= typed && now - typed < WEEK;
    }

    private static int boot(Context context) { return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0); }

    /** The master password was just typed. */
    static void typed(Context context) {
        Look.settings(context).edit().putLong("typed", Core.now()).putInt("boot", boot(context)).apply();
    }

    static void off(Context context) {
        Look.settings(context).edit().remove("finger").apply();
        try {
            KeyStore store = KeyStore.getInstance(STORE);
            store.load(null);
            store.deleteEntry(NAME);
        } catch (GeneralSecurityException | java.io.IOException gone) {
            // Without what it sealed it opens nothing.
        }
    }

    /** Seals the keys of the store that's open, once a finger has said so. */
    static void turnOn(Activity activity, Consumer<String> done) {
        Cipher cipher;
        try {
            cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, make());
        } catch (GeneralSecurityException | ProviderException e) {
            done.accept("This phone couldn't make a key for that.");
            return;
        }
        ask(activity, "Unlock Stash with your finger", "Cancel", cipher, (ready, why) -> {
            if (ready == null) {
                off(activity);
                done.accept(why);
                return;
            }
            byte[] keys = null;
            try {
                keys = Core.keys();
                String sealed = Base64.encodeToString(ready.getIV(), Base64.NO_WRAP) + " " + Base64.encodeToString(ready.doFinal(keys), Base64.NO_WRAP);
                Look.settings(activity).edit().putString("finger", sealed).apply();
                done.accept(null);
            } catch (GeneralSecurityException | IllegalStateException e) {
                off(activity);
                done.accept("That didn't work, so it's still off.");
            } finally {
                if (keys != null) Arrays.fill(keys, (byte) 0);
            }
        });
    }

    /** `done` gets whether Stash is open now, and what went wrong if there's something to say. */
    static void unlock(Activity activity, Done done) {
        Cipher cipher;
        byte[] sealed;
        try {
            String[] kept = Look.settings(activity).getString("finger", "").split(" ");
            sealed = Base64.decode(kept[1], Base64.NO_WRAP);
            KeyStore store = KeyStore.getInstance(STORE);
            store.load(null);
            cipher = Cipher.getInstance("AES/GCM/NoPadding");
            SecretKey key = (SecretKey) store.getKey(NAME, null);
            if (key == null) throw new UnrecoverableKeyException();
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(kept[0], Base64.NO_WRAP)));
        } catch (KeyPermanentlyInvalidatedException e) {
            off(activity);
            done.done(false, "The fingers on this phone changed. Type your master password.");
            return;
        } catch (UnrecoverableKeyException e) {
            off(activity);
            done.done(false, "Type your master password this time.");
            return;
        } catch (GeneralSecurityException | java.io.IOException | RuntimeException e) {
            // The chip may only refuse for now, as after the phone was opened with a face. The finger stays on for the next time.
            done.done(false, "Type your master password this time.");
            return;
        }
        ask(activity, "Unlock Stash", "Use password", cipher, (ready, why) -> {
            if (ready == null) {
                done.done(false, why);
                return;
            }
            byte[] keys = null;
            try {
                keys = ready.doFinal(sealed);
                boolean open = Core.unlockKeys(keys);
                // They fit another master password: the one from before it was changed.
                if (!open) off(activity);
                done.done(open, open ? null : "Type your master password this time.");
            } catch (GeneralSecurityException | IllegalStateException e) {
                done.done(false, "Type your master password this time.");
            } finally {
                if (keys != null) Arrays.fill(keys, (byte) 0);
            }
        });
    }

    interface Done { void done(boolean open, String why); }
    private interface Ready { void ready(Cipher cipher, String why); }

    private static SecretKey make() throws GeneralSecurityException {
        KeyGenerator maker = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        for (boolean chip : new boolean[] {true, false}) {
            try {
                maker.init(new KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
                    .setUserAuthenticationRequired(true).setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    .setInvalidatedByBiometricEnrollment(true).setUnlockedDeviceRequired(true).setIsStrongBoxBacked(chip).build());
                return maker.generateKey();
            } catch (StrongBoxUnavailableException none) {
                // Then it's in the other protected part, which every phone has.
            }
        }
        throw new GeneralSecurityException();
    }

    private static void ask(Activity activity, String title, String other, Cipher cipher, Ready answer) {
        new BiometricPrompt.Builder(activity).setTitle(title).setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).setConfirmationRequired(false)
            .setNegativeButton(other, activity.getMainExecutor(), (dialog, which) -> answer.ready(null, null)).build()
            .authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(), activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) { answer.ready(result.getCryptoObject().getCipher(), null); }
                @Override public void onAuthenticationError(int code, CharSequence why) {
                    boolean quiet = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED;
                    answer.ready(null, quiet ? null : why.toString());
                }
            });
    }

    private Finger() {}
}
