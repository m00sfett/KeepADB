package de.hohnepeople.keepadb;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * #912: keeps a placed widget in step with Wireless Debugging while no KeepADB screen or service is
 * running. The only observers of {@code adb_wifi_enabled} live in {@link KeepADBService} (Keep-Alive
 * on) and {@link MainActivity} (open), so with both gone a change made elsewhere (Developer options,
 * {@code adb shell settings put}) left the widget showing the old state until the app was opened.
 *
 * <p>The platform watches the setting for this app: {@link JobInfo.Builder#addTriggerContentUri} runs
 * the job when the setting changes, in a process that is started for it, and costs nothing while it
 * does not. The job only re-renders the placed widgets from the read-only projection; it sends
 * nothing, starts no discovery and does not poll. A content-triggered job runs once, so it schedules
 * itself again. Both widget providers ({@link KeepADBWidget}, {@link KeepADBOverviewWidget}, #913)
 * schedule it when a widget is placed or the device started (their {@code onUpdate}); it is
 * cancelled when the last widget of either kind is gone.
 *
 * <p><b>After a force-stop.</b> {@code am force-stop} (and "Force stop" in the system settings)
 * deletes the app's scheduled jobs, and {@code onUpdate} does not run again by itself, so a widget
 * that was placed earlier would stay unwatched for good. {@link KeepADBApplication#onCreate} therefore
 * calls {@link #scheduleIfWidgetPlaced} at every process start: cheap (one lookup of the placed
 * widgets, one {@code getPendingJob}), idempotent (an existing job is left alone) and without any
 * network, polling or report.
 *
 * <p>Limit: between a force-stop and the next process start (the user opens the app, taps the
 * widget, the tile or a notification, or the device reboots) no job exists and Android shows the
 * widget's last drawn state; a change of the setting in that window is only drawn at that start.
 */
public class KeepADBWidgetRefreshJob extends JobService {
    static final int JOB_ID = 912;
    /** Bursts of writes (a pulse writes off and on) are coalesced into one render. */
    static final long UPDATE_DELAY_MS = 500L;
    static final long MAX_DELAY_MS = 3000L;

    /** Starts watching the setting; scheduling again replaces the pending job. */
    static void schedule(Context context) {
        Context app = context.getApplicationContext();
        JobScheduler scheduler = app.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(app, KeepADBWidgetRefreshJob.class))
                .addTriggerContentUri(new JobInfo.TriggerContentUri(
                        KeepADBAndroidSettingsGateway.wifiAdbUri(),
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(UPDATE_DELAY_MS)
                .setTriggerContentMaxDelay(MAX_DELAY_MS)
                .build();
        try {
            scheduler.schedule(job);
        } catch (RuntimeException ignored) {
            // A refused schedule leaves the widget as it was before this job existed.
        }
    }

    /**
     * Process start: watches the setting again when at least one widget is placed and no job is
     * pending (a force-stop deleted it). Does nothing without a widget, and never replaces a job
     * that exists.
     */
    static void scheduleIfWidgetPlaced(Context context) {
        try {
            Context app = context.getApplicationContext();
            JobScheduler scheduler = app.getSystemService(JobScheduler.class);
            if (scheduler == null || scheduler.getPendingJob(JOB_ID) != null) return;
            // #913: either kind of widget (control or overview) needs the setting watched.
            // #1068: so does an active profile switch.
            if (KeepADBWidget.anyPlaced(app) || KeepADBProfiles.activeSlot(app) != 0) schedule(app);
        } catch (RuntimeException ignored) {
            // Starting the process must never fail on this; the widget stays as it was.
        }
    }

    static void cancel(Context context) {
        // #1068: an active profile switch still needs the setting watched.
        if (KeepADBProfiles.activeSlot(context) != 0) return;
        JobScheduler scheduler = context.getApplicationContext().getSystemService(JobScheduler.class);
        if (scheduler != null) scheduler.cancel(JOB_ID);
    }

    /**
     * #1160: cancels the job when neither a widget is placed nor a profile switch is active.
     * Safe to call after a profile ends; must not be called under {@link KeepADB}'s monitor.
     */
    static void cancelIfUnneeded(Context context) {
        if (context == null) return;
        try {
            Context app = context.getApplicationContext();
            if (KeepADBWidget.anyPlaced(app) || KeepADBProfiles.activeSlot(app) != 0) return;
            JobScheduler scheduler = app.getSystemService(JobScheduler.class);
            if (scheduler != null) scheduler.cancel(JOB_ID);
        } catch (RuntimeException ignored) {
            // Cancelling an optional observer job must never fail a toggle or reconcile.
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        // #1068: an off made anywhere ends the active profile switch (a preference write only).
        KeepADBProfiles.reconcile(this);
        // #1446: likewise an "on" made anywhere ends the reason of the last off.
        KeepADB.dropSessionEndWhileOn(this);
        // #1445: without the service nobody else sees an off made in Android's settings.
        KeepADBEndpointCoordinator.forgetEndpointWhileOff(this);
        // Read-only: widgets and tiles are drawn from the projection, nothing is sent or discovered.
        KeepADBWidget.refreshAllState(this);
        KeepADBTileService.requestRefresh(this);
        // #1160: re-arm only while a widget is placed or a profile switch is still active.
        if (KeepADBWidget.anyPlaced(this) || KeepADBProfiles.activeSlot(this) != 0) {
            schedule(this);
        }
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
