package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;

import de.hohnepeople.keepadb.privacy.KeepADBAddressMask;
import de.hohnepeople.keepadb.privacy.KeepADBUrlRedaction;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * #904: the app part of the three privacy switches ({@link
 * KeepADBPreferences#isAppPrivacyEnabled}, {@link KeepADBPreferences#isNotificationPrivacyEnabled},
 * {@link KeepADBPreferences#isWidgetPrivacyEnabled}).
 *
 * <p>The app switch masks Wi-Fi names, BSSIDs, IP addresses, ports and the webhook host on every
 * screen and dialog. Two kinds of surfaces read it differently:
 * <ul>
 *   <li><b>Eye-only surfaces</b> (home screen, Protection page, report history, shared
 *       diagnostics) read the persistent switch alone: they are
 *       passed a plain {@link Context} and {@link #isAppMasked} is true whenever the switch is
 *       on. The eye in the title bars is their only way to unmask.</li>
 *   <li><b>Reveal surfaces</b> (the Networks list, the assistant's network page, the trust
 *       decision, the webhook field) offer a deliberate "Show". They are
 *       passed a context made by {@link #scoped}, and a reveal lifts the mask for <em>that scope
 *       only</em>: it never reaches another surface of the same screen, ends when the scope ends
 *       (page change, dialog dismissed), when the screen stops or is recreated, or when the user
 *       turns the switch on again, and it never changes the stored switch.</li>
 * </ul>
 *
 * <p>On top of that a tap on the eye ({@link KeepADBPrivacyToggle}, #941) sets a <b>screen
 * override</b> (Q9/Q13 of the PR #917 review): "Show on this screen" unmasks every part of the screen,
 * "Hide on this screen" masks every part even while the switch is off. Like a scope reveal it
 * ends when the screen stops or is recreated, when the assistant changes its page, or when one of
 * the switches is changed; it never changes the stored switch. A "Show" of a part still works
 * under a "Hide on this screen". A diagnostics export ignores "Show on this screen": it is
 * redacted whenever the switch is on or the screen is hidden ({@link #isExportRedacted}).
 *
 * <p>Notifications and widgets (and the tile) have no "Show": they read their own switch.
 */
final class KeepADBPrivacy {
    /** The Networks list screen. */
    static final String SCOPE_NETWORK_LIST = "network_list";
    /** The "Trust this network?" dialog. */
    static final String SCOPE_DECISION = "decision";
    /** The page of the setup assistant that shows the current network. */
    static final String SCOPE_ASSISTANT = "assistant";
    /** The webhook URL field (Settings and assistant). */
    static final String SCOPE_WEBHOOK = "webhook";

    private static final Map<Activity, Set<String>> REVEALED =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Screen override of the eye menu: TRUE = hidden on this screen, FALSE = shown on it. */
    private static final Map<Activity, Boolean> SCREEN_OVERRIDE =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** #1183: screen-local sensitive reveals (such as the automation token). */
    private static final Set<Activity> SENSITIVE_REVEALS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    /** #1222: screens whose Recents protection is applied to their windows right now. */
    private static final Set<Activity> PROTECTION_APPLIED =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    /** #1222: the pending release of a screen; a new protection or release replaces it. */
    private static final Map<Activity, Object> RELEASE_PENDING =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** #1221: the shown dialogs of a screen; their windows follow the screen's protection. */
    private static final Map<Activity, Set<Dialog>> DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** Ends every reveal of a screen that stops; registered once by the application. */
    static final Application.ActivityLifecycleCallbacks LIFECYCLE =
            new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityStopped(Activity activity) {
                    concealAll(activity);
                }

                @Override
                public void onActivityDestroyed(Activity activity) {
                    concealAll(activity);
                    PROTECTION_APPLIED.remove(activity);
                    RELEASE_PENDING.remove(activity);
                    DIALOGS.remove(activity);
                }

                @Override
                public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

                @Override
                public void onActivityStarted(Activity activity) {}

                @Override
                public void onActivityResumed(Activity activity) {}

                @Override
                public void onActivityPaused(Activity activity) {}

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            };

    /** A context that remembers the reveal scope its screen part renders under. */
    private static final class ScopedContext extends ContextWrapper {
        final String scope;

        ScopedContext(Activity screen, String scope) {
            super(screen);
            this.scope = scope;
        }
    }

    private KeepADBPrivacy() {}

    /**
     * Whether the names and addresses shown through {@code context} must be masked: the app
     * switch is on and, for a context made by {@link #scoped}, the user has not chosen "Show" for
     * that scope. A plain context (eye-only surface, service) only has the switch.
     */
    static boolean isAppMasked(Context context) {
        if (context == null) return false;
        Activity screen = screenOf(context);
        if (!isScreenMasked(context, screen)) return false;
        ScopedContext scoped = scopedOf(context);
        if (scoped == null) return true;
        return !isRevealed(screen, scoped.scope);
    }

    /**
     * Whether {@code screen} masks before any "Show" of a part: its eye-menu override if it has
     * one, otherwise the stored app switch. This is what the eye icon shows (Q12).
     */
    static boolean isScreenMasked(Activity screen) {
        return isScreenMasked(screen, screen);
    }

    private static boolean isScreenMasked(Context context, Activity screen) {
        Boolean override = screen == null ? null : SCREEN_OVERRIDE.get(screen);
        if (override != null) return override;
        return KeepADBPreferences.isAppPrivacyEnabled(context);
    }

    /** Sets the eye-menu override of {@code screen}: masked or shown until the screen ends. */
    static void setScreenMasked(Activity screen, boolean masked) {
        if (screen == null) return;
        // "Hide on this screen" hides every part, also one revealed before; a "Show" of a part
        // afterwards still works.
        if (masked) REVEALED.remove(screen);
        SCREEN_OVERRIDE.put(screen, masked);
        syncRecentsProtection(screen);
    }

    /** Whether {@code screen} has an eye-menu override or a revealed part. */
    static boolean hasTemporaryState(Activity screen) {
        return screen != null
                && (SCREEN_OVERRIDE.containsKey(screen) || REVEALED.containsKey(screen));
    }

    /**
     * Whether a text that can outlive the screen (a toast) must mask: everything shown through
     * {@code context} masks, or its screen is redacted for exports ({@link #isExportRedacted}).
     * A "Show" ends with the screen, a toast does not, so a reveal never unmasks a toast.
     */
    static boolean isOutlivingTextMasked(Context context) {
        if (isAppMasked(context)) return true;
        Activity screen = screenOf(context);
        return screen != null ? isExportRedacted(screen)
                : context != null && KeepADBPreferences.isAppPrivacyEnabled(context);
    }

    /**
     * Whether something that leaves the app from {@code screen} (the diagnostics share) must be
     * redacted: the stored switch is on or the screen is hidden. "Show on this screen" is about
     * reading on the display and does not unredact an export.
     */
    static boolean isExportRedacted(Activity screen) {
        return KeepADBPreferences.isAppPrivacyEnabled(screen)
                || Boolean.TRUE.equals(SCREEN_OVERRIDE.get(screen));
    }

    /** {@link #isAppMasked} for a reveal scope of {@code screen}. */
    static boolean isMasked(Activity screen, String scope) {
        return isAppMasked(scoped(screen, scope));
    }

    /**
     * The context a reveal surface hands to the display helpers. Without an activity behind
     * {@code context} there is no screen to reveal on, so it is returned unchanged.
     */
    static Context scoped(Context context, String scope) {
        Activity screen = screenOf(context);
        return screen == null ? context : new ScopedContext(screen, scope);
    }

    /** Lifts the mask of {@code scope} on {@code screen}; the caller redraws that part. */
    static void reveal(Activity screen, String scope) {
        if (screen == null || !isScreenMasked(screen)) return;
        synchronized (REVEALED) {
            Set<String> scopes = REVEALED.get(screen);
            if (scopes == null) {
                scopes = new HashSet<>();
                REVEALED.put(screen, scopes);
            }
            scopes.add(scope);
        }
        syncRecentsProtection(screen);
    }

    /** Masks {@code scope} on {@code screen} again (its page or dialog ended). */
    static void conceal(Activity screen, String scope) {
        if (screen == null) return;
        synchronized (REVEALED) {
            Set<String> scopes = REVEALED.get(screen);
            if (scopes == null) return;
            scopes.remove(scope);
            if (scopes.isEmpty()) REVEALED.remove(screen);
        }
        syncRecentsProtection(screen);
    }

    /**
     * Ends every reveal of {@code screen} and its eye-menu override (a switch changed, the page
     * changed, or the screen stopped).
     */
    static void concealAll(Activity screen) {
        if (screen == null) return;
        REVEALED.remove(screen);
        SCREEN_OVERRIDE.remove(screen);
        SENSITIVE_REVEALS.remove(screen);
        syncRecentsProtection(screen);
    }

    /** #1183: marks whether a screen-local sensitive reveal (e.g. automation token) is active. */
    static void setSensitiveRevealActive(Activity screen, boolean active) {
        if (screen == null) return;
        if (active) {
            SENSITIVE_REVEALS.add(screen);
        } else {
            SENSITIVE_REVEALS.remove(screen);
        }
        syncRecentsProtection(screen);
    }

    /** #1183: whether Recents snapshots must be blocked while a sensitive value is shown. */
    static boolean isRecentsProtected(Activity screen) {
        if (screen == null) return false;
        if (SENSITIVE_REVEALS.contains(screen)) return true;
        synchronized (REVEALED) {
            Set<String> scopes = REVEALED.get(screen);
            if (scopes != null && !scopes.isEmpty()) return true;
        }
        return Boolean.FALSE.equals(SCREEN_OVERRIDE.get(screen))
                && KeepADBPreferences.isAppPrivacyEnabled(screen);
    }

    /**
     * Applies {@link #isRecentsProtected} to the screen's windows. Protection starts at once; its
     * release (#1222) waits until the screen has committed two frames, so a Recents snapshot taken
     * while the revealed value may still be on the last shown frame (the screen was just left) is
     * still protected. The second frame covers the time a committed frame takes to reach the
     * display. A stopped screen draws no frame, so the release follows its next visible frames.
     */
    private static void syncRecentsProtection(Activity screen) {
        if (screen == null) return;
        if (isRecentsProtected(screen)) {
            applyProtection(screen, true);
            return;
        }
        if (!PROTECTION_APPLIED.contains(screen)) return;
        Window window = screen.getWindow();
        View decor = window == null ? null : window.peekDecorView();
        if (decor == null || screen.isDestroyed()) {
            onFrameCommitted(screen);
            return;
        }
        if (RELEASE_PENDING.containsKey(screen)) return;
        Object token = new Object();
        RELEASE_PENDING.put(screen, token);
        releaseAfterCommit(screen, decor, token, 2);
    }

    private static void releaseAfterCommit(Activity screen, View decor, Object token, int frames) {
        decor.getViewTreeObserver().registerFrameCommitCallback(() -> {
            // A protection or another release since then owns the screen's state.
            if (RELEASE_PENDING.get(screen) != token) return;
            if (frames > 1) {
                releaseAfterCommit(screen, decor, token, frames - 1);
            } else {
                onFrameCommitted(screen);
            }
        });
        decor.invalidate();
    }

    /** #1222: the masked frames of {@code screen} were committed; releases unneeded protection. */
    static void onFrameCommitted(Activity screen) {
        if (screen == null) return;
        RELEASE_PENDING.remove(screen);
        if (!isRecentsProtected(screen)) applyProtection(screen, false);
    }

    /** Whether the screen's windows carry Recents protection now (lags release by a frame). */
    static boolean isRecentsProtectionApplied(Activity screen) {
        return screen != null && PROTECTION_APPLIED.contains(screen);
    }

    private static void applyProtection(Activity screen, boolean protect) {
        RELEASE_PENDING.remove(screen);
        if (protect) {
            PROTECTION_APPLIED.add(screen);
        } else {
            PROTECTION_APPLIED.remove(screen);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The task snapshot also covers the screen's dialogs; screenshots stay allowed.
            screen.setRecentsScreenshotEnabled(!protect);
            return;
        }
        setSecure(screen.getWindow(), protect);
        synchronized (DIALOGS) {
            Set<Dialog> dialogs = DIALOGS.get(screen);
            if (dialogs != null) {
                for (Dialog dialog : dialogs) setSecure(dialog.getWindow(), protect);
            }
        }
    }

    private static void setSecure(Window window, boolean secure) {
        if (window == null) return;
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    /**
     * #1221: makes a dialog of {@code screen} that can show revealed addresses follow the screen's
     * protection below API 33: the screen's {@code FLAG_SECURE} does not reach its dialog windows.
     * From API 33 on the task-level Recents setting covers them. Call before {@link Dialog#show}. Dialogs are held weakly; a dismissed one
     * only gets a flag on a window nobody sees.
     */
    static void followScreenProtection(Activity screen, Dialog dialog) {
        if (screen == null || dialog == null
                || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return;
        synchronized (DIALOGS) {
            Set<Dialog> dialogs = DIALOGS.get(screen);
            if (dialogs == null) {
                dialogs = Collections.newSetFromMap(new WeakHashMap<>());
                DIALOGS.put(screen, dialogs);
            }
            dialogs.add(dialog);
        }
        setSecure(dialog.getWindow(), PROTECTION_APPLIED.contains(screen));
    }

    /** Whether the user chose "Show" for {@code scope} on {@code screen} and it still holds. */
    static boolean isRevealed(Activity screen, String scope) {
        if (screen == null) return false;
        synchronized (REVEALED) {
            Set<String> scopes = REVEALED.get(screen);
            return scopes != null && scopes.contains(scope);
        }
    }

    /** The shared "Show" button: reveals {@code scope} of the button's screen, then runs {@code redraw}. */
    static void bindShowButton(Button button, String scope, Runnable redraw) {
        button.setOnClickListener(v -> {
            reveal(screenOf(button.getContext()), scope);
            redraw.run();
        });
    }

    static Activity screenOf(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) return (Activity) current;
            current = ((ContextWrapper) current).getBaseContext();
        }
        return null;
    }

    private static ScopedContext scopedOf(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof ScopedContext) return (ScopedContext) current;
            if (current instanceof Activity) return null;
            current = ((ContextWrapper) current).getBaseContext();
        }
        return null;
    }

    /**
     * #483 (#1050: moved here from KeepADBPreferences): the webhook URL as display text, with the stricter host rule applied while the privacy mode is on.
     * Reads the toggle itself so all three render sites cannot drift apart.
     *
     * <p>Never feed the result into a request — it is display text, not a URL.
     */
    static String maskWebhookUrlForDisplay(Context context, String rawUrl) {
        return KeepADBUrlRedaction.forDisplay(rawUrl, isAppMasked(context));
    }

    /**
     * #483: masks a {@code host:port} endpoint for display while the privacy mode is on; returns
     * the value unchanged while it is off.
     */
    static String maskEndpointForDisplay(Context context, String endpoint) {
        return isAppMasked(context)
                ? KeepADBAddressMask.maskEndpointForDisplay(endpoint) : endpoint;
    }

    /** #483: masks a bare host for display while the privacy mode is on. */
    static String maskHostForDisplay(Context context, String host) {
        return isAppMasked(context) ? KeepADBAddressMask.maskHost(host) : host;
    }
}
