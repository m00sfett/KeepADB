package de.hohnepeople.keepadb;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Who may switch Wifi-ADB off after the app granted itself the system permission (#962), and
 * the one place that does it.
 *
 * <p>The user switches Wireless debugging on only to pair. Once the permission is there and
 * Keep-Alive is off, it is switched off again. That act needs an owner, because it can become
 * due late: {@code adbd} may run the grant after the connection broke, and the process may die
 * between the grant and the cleanup.
 *
 * <p>The owner is a <em>claim</em>, a small record that survives the process. Its rules:
 * <ul>
 *   <li>It is written only once pairing has succeeded, right before the grant command can be
 *       sent, and synchronously. An attempt that never paired cannot have granted anything and
 *       never holds a claim. If it cannot be written, the grant is not sent.</li>
 *   <li>It belongs to one run of the service, and only the run that is current may record it.
 *       A run settles only its own claim; the next process start may settle whatever claim it
 *       finds.</li>
 *   <li>It is valid for a short time within the same boot, measured on the monotonic clock,
 *       and only if the boot can be identified. Up to Android 16 wireless debugging does not
 *       survive a reboot, so there is nothing to clean up after one. On Android 17 (API 37) it
 *       can stay on across a reboot, but the claim deliberately stays scoped to the same boot:
 *       after a reboot the device cannot attribute the on state to this setup any more, and
 *       Keep-Alive's protection rules and the timer govern it instead (#1261).</li>
 *   <li>A run that found Wifi-ADB already on records none (#982): the user did not switch it on
 *       for this setup. Unless an earlier run of this boot found it off within the last half
 *       hour and nothing was granted since, or that run's claim is still pending: then the
 *       earlier run is why Wifi-ADB is on, and this run takes the cleanup over.</li>
 *   <li>Anything the user does afterwards about Wifi-ADB or Keep-Alive in KeepADB supersedes it:
 *       the claim is dropped and nothing is switched off behind their back.</li>
 *   <li>It is released only when the cleanup is confirmed, superseded, expired or not needed
 *       (Keep-Alive on). A refused write keeps it, so the next entry tries again.</li>
 * </ul>
 *
 * <p>What this cannot do: clean up at the moment a process is killed. That waits for the next
 * start, and only inside the window; after it, a Wifi-ADB that is still on stays on until the
 * user switches it off. A change the user makes in Android's own settings is invisible here; the
 * short window is what bounds that case. Pairing is evidence that a grant may follow, not that
 * this attempt caused the permission: one that arrives from elsewhere inside the window is
 * treated as its own. And a user decision is void in this process at once, but reaches the disk
 * a moment later; a process killed in that moment may find the old claim again.
 *
 * <p>Nothing secret is stored: a random run id, clock values and boot counts.
 */
final class KeepADBSelfPairCleanup {
    /** What {@link #settle} found and did. */
    enum Outcome {
        /** The permission is not granted (yet); a valid claim stays for a late grant. */
        NOT_GRANTED,
        /** Granted; Wifi-ADB was left as it is (Keep-Alive, or not this caller's to switch). */
        LEFT_ON,
        /** Granted; Wifi-ADB was switched off and read back as off. */
        SWITCHED_OFF,
        /** Granted; switching off failed or could not be confirmed. The claim stays. */
        STILL_ON,
        /** The check itself failed; nothing is known and nothing was changed. */
        UNKNOWN
    }

    /** What became of an attempt to record the claim. */
    enum Claim {
        /** Recorded on disk: the run owns the cleanup and may send the grant. */
        HELD,
        /** The user decided about Wifi-ADB or Keep-Alive since the run began: grant, no cleanup. */
        SUPERSEDED,
        /** The run is no longer the current one; its attempt must not go on. */
        OBSOLETE,
        /** The record could not be written; without it a grant could not be cleaned up. */
        FAILED,
        /**
         * Wifi-ADB was already on when the run began and no earlier claim is pending (#982): the
         * user did not switch it on for this setup, so the grant goes ahead and nothing is
         * recorded, and nothing is switched off afterwards.
         */
        NOT_NEEDED
    }

    /** What {@link #settle} found and did, with the owner and decision epoch it acted under. */
    static final class Settlement {
        final Outcome outcome;
        /** The run whose claim was acted on; {@code null} when no claim was touched. */
        final String claimOwner;
        final long epoch;
        /** The claim was Reset App's (#1268): nothing for the setup assistant to report (#1297). */
        final boolean reset;

        Settlement(Outcome outcome, String claimOwner, long epoch) {
            this(outcome, claimOwner, epoch, false);
        }

        Settlement(Outcome outcome, String claimOwner, long epoch, boolean reset) {
            this.outcome = outcome;
            this.claimOwner = claimOwner;
            this.epoch = epoch;
            this.reset = reset;
        }
    }

    /** Long enough to come back to the app after pairing, short enough not to surprise later. */
    static final long WINDOW_MS = 3 * 60 * 1000L;

    private static final String TAG = "KeepADBSelfPair";
    private static final String PREFS_NAME = "keepadb_selfpair";
    private static final String KEY_RESET_OWNER = "reset_claim_owner";
    private static final String KEY_RUN = "claim_run";
    private static final String KEY_ELAPSED = "claim_elapsed";
    private static final String KEY_BOOT = "claim_boot";
    /** When and in which boot a run last found Wifi-ADB off (#982). */
    private static final String KEY_FOUND_OFF_ELAPSED = "found_off_elapsed";
    private static final String KEY_FOUND_OFF_BOOT = "found_off_boot";
    /**
     * #1133: the found-off note belongs to a run that began with the permission already there.
     * Its presence then does not end that setup; only a claim, a user decision or the window does.
     * Kept on disk so a process restart does not lose it.
     */
    private static final String KEY_FOUND_OFF_RESTORE = "found_off_restore";
    /**
     * #1268: the user's last choice from before "Reset App" changed it for its commands. There
     * only while a reset works, and dropped with the claim once the user decides anew. A claim
     * next to it is the reset's: Keep-Alive does not end that one, see {@link #settleDetailed}.
     */
    private static final String KEY_RESET_INTENT = "reset_intent_before";
    /**
     * How long "a run found Wifi-ADB off" carries over to a later run that finds it on (#982):
     * long enough for a cancelled or killed run and a second try, short enough that a Wifi-ADB
     * the user switched on later for other reasons is not taken for this setup's.
     */
    static final long FOUND_OFF_WINDOW_MS = 30 * 60 * 1000L;
    private static final int UNKNOWN_BOOT = -1;
    private static final Object LOCK = new Object();
    /** The run that may record a claim; guarded by LOCK. */
    private static String authorizedRun;
    /** Whether Wifi-ADB was (or may have been) on when {@link #authorizedRun} began; LOCK. */
    private static boolean authorizedRunFoundOn;
    /** The run during which the user decided otherwise; guarded by LOCK. */
    private static String supersededRun;
    /**
     * The run whose attempt is currently working and looks after its own claim; guarded by LOCK.
     * While it is, nobody else settles that claim: the attempt would otherwise report "left as
     * it is" for a cleanup that someone did behind its back.
     */
    private static String managedRun;
    /** Monotonic counter bumped whenever a new run begins or the user decides otherwise; LOCK. */
    private static long decisionEpoch;
    /** Last claim outcome settled for {@link #settledRun} within {@link #settledEpoch}; LOCK. */
    private static String settledRun;
    private static Outcome settledOutcome;
    private static long settledEpoch;
    /** {@link KeepADB#explicitIntentGeneration()} when the user confirmed the last reset; LOCK. */
    private static long resetGeneration;

    /** How often an unresolved claim is looked at again after its attempt has ended. */
    static final long WATCH_INTERVAL_MS = 5_000L;

    /** Runs work off the caller's thread; a seam for tests. */
    interface Deferrer {
        void run(Runnable task);

        void later(long delayMs, Runnable task);
    }

    /** Told when a cleanup happened outside an attempt, so the assistant can still say so. */
    interface Observer {
        void onBackgroundCleanup(Context context, Settlement settlement);
    }

    private static final Deferrer REAL_DEFERRER = new Deferrer() {
        private final ScheduledExecutorService executor =
                Executors.newSingleThreadScheduledExecutor(task -> {
                    Thread thread = new Thread(task, "selfpair-cleanup");
                    thread.setDaemon(true);
                    return thread;
                });

        @Override
        public void run(Runnable task) {
            executor.execute(task);
        }

        @Override
        public void later(long delayMs, Runnable task) {
            executor.schedule(task, delayMs, TimeUnit.MILLISECONDS);
        }
    };

    private static volatile Deferrer deferrer = REAL_DEFERRER;
    private static volatile Observer observer;
    private static final AtomicBoolean RECONCILE_PENDING = new AtomicBoolean();
    private static final AtomicBoolean WATCHING = new AtomicBoolean();

    static void setObserver(Observer next) {
        observer = next;
    }

    static void setDeferrerForTesting(Deferrer next) {
        // #1323: the app start queued a reconcile on the real thread; it must not act on the
        // claims of the test that is about to begin.
        FutureTask<Void> drained = new FutureTask<>(() -> null);
        REAL_DEFERRER.run(drained);
        try {
            drained.get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("the start-up reconcile did not end", e);
        }
        deferrer = next == null ? REAL_DEFERRER : next;
        RECONCILE_PENDING.set(false);
        WATCHING.set(false);
        synchronized (LOCK) {
            authorizedRun = null;
            authorizedRunFoundOn = false;
            supersededRun = null;
            managedRun = null;
            settledRun = null;
            settledOutcome = null;
            settledEpoch = 0;
            decisionEpoch = 0;
        }
    }

    private KeepADBSelfPairCleanup() {}

    /**
     * A new run begins: only it may record a claim from now on. An attempt of an earlier run
     * that is still finishing its pairing gets {@link Claim#OBSOLETE} and cannot take the
     * cleanup away from this one. No attempt is working yet, so any unresolved claim stays
     * watchable until an attempt starts.
     */
    static void authorize(String runId) {
        synchronized (LOCK) {
            authorizeLocked(runId, false);
        }
    }

    /**
     * Same as {@link #authorize(String)}, also naming the state of Wifi-ADB when the run began
     * (#982). {@code foundOn} is true if it was on or could not be read: then the switch is not
     * this run's to make. Two exceptions keep the cleanup: an earlier run found it off within
     * {@link #FOUND_OFF_WINDOW_MS} of this boot and no grant has happened since (the user
     * switched it on for that run's setup, which was cancelled or killed), or an earlier run's
     * claim is still pending (checked in {@link #claim}).
     */
    static void authorize(Context context, String runId, boolean foundOn) {
        synchronized (LOCK) {
            boolean effectivelyOn = foundOn;
            try {
                SharedPreferences prefs = prefs(context);
                boolean restore = granted(context);
                if (foundOn && foundOffRecently(context, prefs)) {
                    effectivelyOn = false;
                    // A restore run inherits the note: its retry must keep it too (#1133).
                    if (restore) prefs.edit().putBoolean(KEY_FOUND_OFF_RESTORE, true).apply();
                }
                // Only an actual off observation starts the window. Inheriting a note must
                // not renew it: repeated retries could otherwise own the switch indefinitely.
                if (!foundOn) {
                    int boot = bootCount(context);
                    if (boot != UNKNOWN_BOOT) {
                        prefs.edit()
                                .putLong(KEY_FOUND_OFF_ELAPSED, SystemClock.elapsedRealtime())
                                .putInt(KEY_FOUND_OFF_BOOT, boot)
                                .putBoolean(KEY_FOUND_OFF_RESTORE, restore)
                                .apply();
                    }
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot read or record the state Wifi-ADB was found in", e);
            }
            authorizeLocked(runId, effectivelyOn);
        }
    }

    private static boolean granted(Context context) {
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static void authorizeLocked(String runId, boolean foundOn) {
        authorizedRun = runId;
        authorizedRunFoundOn = foundOn;
        supersededRun = null;
        managedRun = null;
        settledRun = null;
        settledOutcome = null;
        decisionEpoch++;
    }

    /**
     * An attempt of {@code runId} starts working: keep background reconciliation and the watcher
     * off its claim until the attempt finishes.
     */
    static void manage(String runId) {
        synchronized (LOCK) {
            if (runId != null && runId.equals(authorizedRun)) {
                managedRun = runId;
            }
        }
    }

    /**
     * The attempt or run is no longer actively working on its claim. If one is still unresolved
     * (paired, no permission seen yet), it is looked at again every few seconds until it is
     * settled, superseded or expired: {@code adbd} may run the grant after the connection broke,
     * and nobody else would notice while the process lives.
     */
    static void release(Context context, String runId) {
        synchronized (LOCK) {
            if (runId != null && runId.equals(managedRun)) {
                managedRun = null;
            }
        }
        watch(context.getApplicationContext());
    }

    /** True while no new run or user decision has invalidated {@code epoch}. */
    static long decisionEpoch() {
        synchronized (LOCK) {
            return decisionEpoch;
        }
    }

    static boolean isEpochCurrent(long epoch) {
        synchronized (LOCK) {
            return epoch == decisionEpoch;
        }
    }

    /** #1176: invalidates pending settlement UI epochs when a manual "on" is scheduled, without clearing a held claim. */
    static void invalidateEpoch() {
        synchronized (LOCK) {
            decisionEpoch++;
        }
    }

    /**
     * Records that {@code runId} is about to send the grant command. Blocks until the record is
     * on disk; call it off the main thread.
     */
    static Claim claim(Context context, String runId) {
        return claim(context, runId, false);
    }

    private static Claim claim(Context context, String runId, boolean reset) {
        synchronized (LOCK) {
            if (runId.equals(supersededRun)) {
                return Claim.SUPERSEDED;
            }
            if (!runId.equals(authorizedRun)) {
                return Claim.OBSOLETE;
            }
            try {
                if (authorizedRunFoundOn && !hasValidClaim(context)) {
                    return Claim.NOT_NEEDED;
                }
                int boot = bootCount(context);
                boolean stored = boot != UNKNOWN_BOOT && prefs(context).edit()
                        .putString(KEY_RUN, runId)
                        .putString(KEY_RESET_OWNER, reset ? runId : null)
                        .putLong(KEY_ELAPSED, SystemClock.elapsedRealtime())
                        .putInt(KEY_BOOT, boot)
                        .commit();
                return stored ? Claim.HELD : Claim.FAILED;
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot record the cleanup claim", e);
                return Claim.FAILED;
            }
        }
    }

    /**
     * The user decided something about Wifi-ADB or Keep-Alive: any claim is void, and the run
     * under way may not record one any more.
     *
     * <p>Takes the lock on purpose, although it is called from the main thread: a cleanup that
     * is switching off right now has to finish before the user's own switch is written, or it
     * would undo it. What it can wait for is local (a permission check, preferences, one
     * settings write), never the network. There is no time limit on that wait; making the user's
     * switch part of an asynchronous queue instead would mean rebuilding the app's central
     * toggle path for it, and that was judged the larger risk (maintainer decision, #962). The
     * removal is written asynchronously; within this process the claim is void at once.
     */
    static void supersede(Context context) {
        if (context == null) return;
        synchronized (LOCK) {
            if (authorizedRun != null) {
                supersededRun = authorizedRun;
                authorizedRun = null;
            }
            managedRun = null;
            settledRun = null;
            settledOutcome = null;
            decisionEpoch++;
            try {
                SharedPreferences prefs = prefs(context);
                if (prefs.contains(KEY_RUN) || prefs.contains(KEY_FOUND_OFF_BOOT)
                        || prefs.contains(KEY_RESET_INTENT)) {
                    prefs.edit().clear().apply();
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot drop the cleanup claim", e);
            }
        }
    }

    /**
     * #1268: for its commands, "Reset App" switches Wifi-ADB on ({@code switchOn}) and keeps
     * Keep-Alive from doing so after them ({@code switchOff}, the user's last choice becomes
     * "off"). Whatever becomes of the process, {@link #endReset} or the next start puts both
     * back, unless the user decided anew meanwhile. A setup's cleanup that is still open passes
     * to the reset, so nobody switches Wifi-ADB off under it. Blocks until the record is on disk;
     * {@code false}: nothing was changed, because there is no record or the user decided anew
     * since {@code generation}, the {@link KeepADB#explicitIntentGeneration()} of their tap.
     */
    static boolean beginReset(Context context, String runId, long generation, boolean switchOn,
            boolean switchOff) {
        synchronized (LOCK) {
            return beginReset(context, runId, generation, switchOn, switchOff, decisionEpoch,
                    false) != ResetStart.REFUSED;
        }
    }

    enum ResetStart { REFUSED, EXPIRED, READY, SWITCH_OFF }

    static ResetStart beginReset(Context context, String runId, long generation, boolean switchOn,
            boolean selectedOff, long expectedEpoch, boolean cleanupOnly) {
        synchronized (LOCK) {
            if (decisionEpoch != expectedEpoch || KeepADB.explicitIntentGeneration() != generation) {
                return ResetStart.REFUSED;
            }
            authorizeLocked(runId, false);
            managedRun = runId;
            resetGeneration = generation;
            try {
                if (!prefs(context).edit().putBoolean(KEY_RESET_INTENT,
                        KeepADBPreferences.getLastDesiredOn(context)).commit()) return ResetStart.REFUSED;
                // Decide once under LOCK after the disk write. The same snapshot governs
                // transfer, the final command and the gate before data deletion.
                boolean valid = hasValidClaim(context);
                boolean inherited = valid && resetOwnsClaim(prefs(context));
                if (cleanupOnly && !inherited) return ResetStart.EXPIRED;
                boolean switchOff = selectedOff || switchOn || inherited;
                boolean recorded = !(switchOn || valid)
                        || claim(context, runId, true) == Claim.HELD;
                // The monitor under which a decision of the user is accepted: either it came
                // first and counts, or it comes after these writes and replaces them.
                boolean current;
                synchronized (KeepADB.class) {
                    current = KeepADB.explicitIntentGeneration() == resetGeneration;
                    if (current && recorded) {
                        if (switchOn) {
                            KeepADB.setEnabled(context, true, KeepADB.SOURCE_SELF_PAIRING, null,
                                    result -> onSwitchedOnForReset(context, runId, switchOff));
                        }
                        if (switchOff) KeepADB.recordExplicitIntent(context, false);
                    }
                }
                if (!current) {
                    // #1296: a later process must not act on the record written above.
                    supersede(context);
                    prefs(context).edit().commit(); // waits until the removal is on disk
                    return ResetStart.REFUSED;
                }
                if (!recorded) return ResetStart.REFUSED;
                return switchOff ? ResetStart.SWITCH_OFF : ResetStart.READY;
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot record what the reset has to put back", e);
                return ResetStart.REFUSED;
            }
        }
    }

    /** #1299: right after another toggle the "on" is written late and records itself as intent. */
    private static void onSwitchedOnForReset(Context context, String runId, boolean switchOff) {
        synchronized (LOCK) {
            synchronized (KeepADB.class) {
                if (switchOff && runId.equals(managedRun)
                        && KeepADB.explicitIntentGeneration() == resetGeneration) {
                    KeepADB.recordExplicitIntent(context, false);
                }
            }
        }
    }

    /**
     * The one item of a reset that needs no command; not against a newer decision either, nor
     * after a cancel that came while this waited for the locks (#1294).
     */
    static void switchOffForReset(Context context, BooleanSupplier cancelled) {
        synchronized (LOCK) {
            synchronized (KeepADB.class) {
                if (cancelled.getAsBoolean()
                        || KeepADB.explicitIntentGeneration() != resetGeneration) return;
                KeepADB.setEnabled(context, false, KeepADB.SOURCE_SELF_PAIRING);
            }
        }
    }

    /**
     * Puts back what {@link #beginReset} changed. Returns {@code false} if Wifi-ADB is still on
     * although the reset would have had to switch it off (the permission is gone, for example).
     */
    static boolean endReset(Context context, String runId) {
        boolean putBack;
        synchronized (LOCK) {
            synchronized (KeepADB.class) {
                if (!runId.equals(authorizedRun)) {
                    // Never begun, or the user's decision dropped the record already.
                } else if (KeepADB.explicitIntentGeneration() != resetGeneration) {
                    supersede(context);
                } else {
                    settle(context, runId);
                    restoreResetIntent(context);
                }
            }
            // Before the lock goes: a late "on" must not replace the choice just put back (#1299).
            if (runId.equals(managedRun)) managedRun = null;
            putBack = !runId.equals(prefs(context).getString(KEY_RUN, null))
                    || Boolean.FALSE.equals(
                            KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_SELF_PAIRING));
        }
        release(context, runId);
        return putBack;
    }

    /** At process start too, before anything reads the user's last choice. */
    static void restoreResetIntent(Context context) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            if (!prefs.contains(KEY_RESET_INTENT)) return;
            KeepADB.recordExplicitIntent(context, prefs.getBoolean(KEY_RESET_INTENT, false));
            // An open claim still needs it: switching off records an "off" once more.
            if (!prefs.contains(KEY_RUN)) prefs.edit().remove(KEY_RESET_INTENT).apply();
        }
    }

    /** The timer ended meanwhile: its "off" is newer than what the reset would put back. */
    static void forgetResetIntent(Context context) {
        synchronized (LOCK) {
            SharedPreferences prefs = prefs(context);
            if (prefs.contains(KEY_RESET_INTENT)) prefs.edit().remove(KEY_RESET_INTENT).apply();
        }
    }

    /**
     * At process start, and when the assistant comes to the front: finish what an earlier
     * process or an ended run may have left undone. Returns at once; the work happens on a
     * thread of its own, because it reads preferences and may write a setting.
     */
    static void reconcileAtStart(Context context) {
        final Context app = context.getApplicationContext();
        if (RECONCILE_PENDING.compareAndSet(false, true)) {
            // One at a time: repeated returns to the assistant do not pile up work.
            try {
                deferrer.run(() -> {
                    RECONCILE_PENDING.set(false);
                    background(app);
                });
            } catch (RuntimeException e) {
                RECONCILE_PENDING.set(false);
                Log.w(TAG, "cannot schedule background reconciliation", e);
            }
        }
    }

    /** The reconciliation itself, on the calling thread. Never throws. */
    static Outcome reconcile(Context context) {
        return settle(context, null);
    }

    private static void watch(Context app) {
        if (hasWatchableClaim(app) && WATCHING.compareAndSet(false, true)) {
            try {
                deferrer.later(WATCH_INTERVAL_MS, () -> {
                    WATCHING.set(false);
                    background(app);
                });
            } catch (RuntimeException e) {
                WATCHING.set(false);
                Log.w(TAG, "cannot schedule cleanup watcher", e);
            }
        }
    }

    /** One look outside an attempt: settle what can be settled, say so, and keep watching if needed. */
    private static void background(Context app) {
        Settlement settlement = settleDetailed(app, null);
        Observer current = observer;
        if (current != null && (settlement.outcome == Outcome.SWITCHED_OFF
                || settlement.outcome == Outcome.STILL_ON
                || (settlement.outcome == Outcome.LEFT_ON && settlement.claimOwner != null))) {
            try {
                current.onBackgroundCleanup(app, settlement);
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot report the background cleanup", e);
            }
        }
        watch(app);
    }

    /** A claim that is valid and that no working attempt looks after. */
    private static boolean hasWatchableClaim(Context app) {
        synchronized (LOCK) {
            try {
                SharedPreferences prefs = prefs(app);
                String owner = prefs.getString(KEY_RUN, null);
                return owner != null && !owner.equals(managedRun) && isValid(app, prefs);
            } catch (RuntimeException e) {
                return false;
            }
        }
    }

    /**
     * Checks the permission and, if this caller holds the claim, switches Wifi-ADB off.
     * {@code runId} names the calling run; {@code null} is the process start, which may act on
     * any valid claim. Never throws.
     */
    static Outcome settle(Context context, String runId) {
        return settleDetailed(context, runId).outcome;
    }

    /** Same as {@link #settle}, also returning the claim owner and decision epoch it acted under. */
    static Settlement settleDetailed(Context context, String runId) {
        synchronized (LOCK) {
            try {
                Context app = context.getApplicationContext();
                boolean granted = app.checkSelfPermission(
                        Manifest.permission.WRITE_SECURE_SETTINGS)
                        == PackageManager.PERMISSION_GRANTED;
                SharedPreferences prefs = prefs(app);
                String owner = prefs.getString(KEY_RUN, null);
                if (owner != null && !isValid(app, prefs)) {
                    // Only the claim: a run that found Wifi-ADB off may still be retried (#982).
                    prefs.edit().remove(KEY_RUN).remove(KEY_RESET_OWNER).remove(KEY_ELAPSED).remove(KEY_BOOT)
                            .remove(KEY_RESET_INTENT).apply();
                    owner = null;
                }
                if (!granted) {
                    return new Settlement(Outcome.NOT_GRANTED, null, decisionEpoch);
                }
                // #1133: with the permission there before the run, its presence does not end that
                // run's setup; only a claim it made does. Until then a retry keeps the note.
                boolean restorePending = owner == null
                        && prefs.getBoolean(KEY_FOUND_OFF_RESTORE, false);
                if (prefs.contains(KEY_FOUND_OFF_BOOT) && !restorePending) {
                    // The setup is over: a later run judges Wifi-ADB by what it finds (#982).
                    prefs.edit().remove(KEY_FOUND_OFF_ELAPSED).remove(KEY_FOUND_OFF_BOOT)
                            .remove(KEY_FOUND_OFF_RESTORE).apply();
                }
                if (owner == null || (runId != null && !runId.equals(owner))) {
                    // If a watcher or delayed check already settled this run's claim under the
                    // same decision epoch, carry that result forward to the calling attempt.
                    if (runId != null && runId.equals(settledRun)
                            && settledEpoch == decisionEpoch) {
                        return new Settlement(settledOutcome, null, decisionEpoch);
                    }
                    // No claim, or another run's: the permission is there, the switch is not ours.
                    return new Settlement(Outcome.LEFT_ON, null, decisionEpoch);
                }
                if (runId == null && owner.equals(managedRun)) {
                    // A working attempt looks after this claim and will report what it did with it.
                    return new Settlement(Outcome.LEFT_ON, null, decisionEpoch);
                }
                // #1268: a reset leaves Wifi-ADB as it found it, also with Keep-Alive on.
                boolean reset = prefs.contains(KEY_RESET_INTENT);
                if (!reset && KeepADBPreferences.isKeepAliveEffective(app)) {
                    prefs.edit().clear().apply();
                    return new Settlement(Outcome.LEFT_ON, owner, decisionEpoch);
                }
                KeepADB.ToggleResult result =
                        KeepADB.setEnabled(app, false, KeepADB.SOURCE_SELF_PAIRING);
                if (reset) {
                    KeepADB.recordExplicitIntent(app, prefs.getBoolean(KEY_RESET_INTENT, false));
                }
                Boolean enabled = KeepADB.isEnabledOrNull(app, KeepADB.SOURCE_SELF_PAIRING);
                if (result != null && result.isSuccess() && Boolean.FALSE.equals(enabled)) {
                    prefs.edit().clear().apply();
                    if (owner.equals(authorizedRun)) {
                        settledRun = owner;
                        settledOutcome = Outcome.SWITCHED_OFF;
                        settledEpoch = decisionEpoch;
                    }
                    return new Settlement(Outcome.SWITCHED_OFF, owner, decisionEpoch, reset);
                }
                if (owner.equals(authorizedRun)) {
                    settledRun = owner;
                    settledOutcome = Outcome.STILL_ON;
                    settledEpoch = decisionEpoch;
                }
                return new Settlement(Outcome.STILL_ON, owner, decisionEpoch, reset);
            } catch (RuntimeException e) {
                Log.w(TAG, "self-pairing cleanup failed", e);
                return new Settlement(Outcome.UNKNOWN, null, decisionEpoch);
            }
        }
    }

    /** True while a claim is recorded, valid or not. */
    /** A run of this boot found Wifi-ADB off within {@link #FOUND_OFF_WINDOW_MS}; LOCK held. */
    private static boolean foundOffRecently(Context context, SharedPreferences prefs) {
        int recorded = prefs.getInt(KEY_FOUND_OFF_BOOT, UNKNOWN_BOOT);
        long age = SystemClock.elapsedRealtime()
                - prefs.getLong(KEY_FOUND_OFF_ELAPSED, Long.MIN_VALUE / 2);
        return recorded != UNKNOWN_BOOT && recorded == bootCount(context)
                && age >= 0 && age < FOUND_OFF_WINDOW_MS;
    }

    /** A claim on disk that is still inside its window; caller holds LOCK. */
    private static boolean hasValidClaim(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs.getString(KEY_RUN, null) != null && isValid(context, prefs);
    }

    /** A reset lost its connection before it could undo its own temporary activation. */
    static boolean resetOffPending(Context context) {
        synchronized (LOCK) {
            SharedPreferences record = prefs(context);
            return hasValidClaim(context) && resetOwnsClaim(record);
        }
    }

    private static boolean resetOwnsClaim(SharedPreferences record) {
        return record.getString(KEY_RUN, "").equals(record.getString(KEY_RESET_OWNER, null));
    }

    /** Serialize the new ON intent with cleanup writes, always LOCK before KeepADB.class. */
    static void keepAliveDecision(Context context, boolean enabled) {
        synchronized (LOCK) {
            supersede(context);
            synchronized (KeepADB.class) {
                KeepADB.consumeUserDisabled();
                if (enabled) KeepADB.recordExplicitIntent(context, true);
            }
        }
    }

    static boolean ownsReset(String runId) {
        synchronized (LOCK) {
            return runId.equals(authorizedRun);
        }
    }

    static boolean hasClaim(Context context) {
        synchronized (LOCK) {
            return prefs(context).contains(KEY_RUN);
        }
    }

    private static boolean isValid(Context context, SharedPreferences prefs) {
        long age = SystemClock.elapsedRealtime() - prefs.getLong(KEY_ELAPSED, Long.MIN_VALUE / 2);
        int recorded = prefs.getInt(KEY_BOOT, UNKNOWN_BOOT);
        // An unknown boot proves nothing: after a reboot the monotonic clock starts over and
        // could land inside the window by chance.
        return recorded != UNKNOWN_BOOT && recorded == bootCount(context)
                && age >= 0 && age < WINDOW_MS;
    }

    /** Distinguishes boots where the monotonic clock alone could not. */
    private static int bootCount(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(),
                    Settings.Global.BOOT_COUNT, UNKNOWN_BOOT);
        } catch (RuntimeException e) {
            return UNKNOWN_BOOT;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
