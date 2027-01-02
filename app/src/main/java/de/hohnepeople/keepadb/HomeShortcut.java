package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

/**
 * #1465: every action that can be a shortcut on Home, described once: its stable ID, name, icon,
 * when it can be used and what a tap does. The tiles, the editor in the settings and the overview
 * read this list; a new shortcut needs one constant here.
 *
 * <p>The icons keep their one meaning across the app: clock = timer, shield = protection, key =
 * keys and pairing, pulse = diagnostics.
 */
enum HomeShortcut {
    /**
     * H-5: starts the stored duration and names it. While a timer runs it shows the time left and
     * opens the timer page; the deadline stays as it is.
     */
    TIMER("timer", R.string.timer_action_open, R.drawable.ic_home_timer) {
        @Override
        String label(Context context) {
            KeepADBTimer.Status timer = KeepADBTimer.status(context);
            return context.getString(titleRes) + " · " + (timer == null ? duration(context)
                    : context.getString(R.string.home_shortcut_time_left,
                            KeepADBTimerText.remaining(context, timer.remainingMs)));
        }

        @Override
        String action(Context context) {
            KeepADBTimer.Status timer = KeepADBTimer.status(context);
            return timer == null
                    ? context.getString(R.string.home_shortcut_timer_start_spoken, duration(context))
                    : context.getString(R.string.home_shortcut_timer_running_spoken,
                            KeepADBTimerText.remaining(context, timer.remainingMs));
        }

        @Override
        int unavailableReason(Context context) {
            return KeepADBTimer.isActive(context) ? 0 : unreadableReason(context);
        }

        /** A tile that showed a running timer only ever opens the page, even if it just ended. */
        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            Runnable open = () -> openSettings(activity, "timer");
            if (KeepADBTimer.isActive(activity)) return open;
            return () -> {
                if (KeepADBTimer.isActive(activity)) {
                    open.run();
                } else if (!explain(activity)) {
                    KeepADBTimerSection.start(activity,
                            KeepADBPreferences.getTimerDefaultDuration(activity),
                            Boolean.TRUE.equals(KeepADB.isEnabledOrNull(activity, "app")));
                }
            };
        }

        private String duration(Context context) {
            return KeepADBTimerText.duration(context,
                    KeepADBPreferences.getTimerDefaultDuration(context));
        }
    },
    PROTECTION("protection", R.string.protection_title, R.drawable.ic_shield) {
        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return () -> activity.startActivity(ProtectionActivity.intent(activity));
        }
    },
    PAIR_PC("pair_pc", R.string.home_shortcut_pair_pc, R.drawable.ic_key) {
        @Override
        String action(Context context) {
            return context.getString(titleRes);
        }

        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return showConnectHelp;
        }
    },
    DIAGNOSTICS("diagnostics", R.string.home_shortcut_diagnostics, R.drawable.ic_pulse) {
        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return () -> openSettings(activity, "diagnostics");
        }
    },
    WEBHOOK("webhook", R.string.webhook_status_title, R.drawable.ic_widget_sync) {
        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return () -> openSettings(activity, "webhook");
        }
    },
    /** #1467: how the other app on this device is connected, as the setup said it. */
    APP_GUIDE("app_guide", R.string.home_shortcut_app_guide, R.drawable.ic_info) {
        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return () -> activity.startActivity(
                    OnboardingActivity.stepIntent(activity, KeepADBOnboarding.Step.APP_GUIDE));
        }
    },
    AUTOMATION("automation", R.string.settings_automation_title, R.drawable.ic_settings_gear) {
        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return () -> openSettings(activity, "automation");
        }
    },
    COPY_COMMAND("copy_command", R.string.home_shortcut_copy_command, R.drawable.ic_copy) {
        @Override
        String action(Context context) {
            return context.getString(R.string.endpoint_copy_action);
        }

        @Override
        int unavailableReason(Context context) {
            int unreadable = unreadableReason(context);
            if (unreadable != 0) return unreadable;
            if (!Boolean.TRUE.equals(KeepADB.isEnabledOrNull(context, "app"))) {
                return R.string.home_shortcut_copy_off;
            }
            if (KeepADBPrivacy.isAppMasked(context)) return R.string.home_shortcut_copy_hidden;
            return KeepADBEndpointCoordinator.snapshot().hasEndpoint()
                    ? 0 : R.string.home_shortcut_copy_searching;
        }

        @Override
        Runnable command(Activity activity, Runnable showConnectHelp) {
            return () -> {
                if (explain(activity)) return;
                KeepADBEndpointCoordinator.Snapshot endpoint = KeepADBEndpointCoordinator.snapshot();
                KeepADBEndpointText.copyAdbConnect(activity, endpoint.host,
                        KeepADBFixedPortSurfaces.snapshot(activity).port(endpoint.port), "app");
            };
        }
    };

    /** Stored in the preferences, so it never changes. */
    final String id;
    final int titleRes;
    final int iconRes;

    HomeShortcut(String id, int titleRes, int iconRes) {
        this.id = id;
        this.titleRes = titleRes;
        this.iconRes = iconRes;
    }

    /** The short text on the tile, with the current value if the action has one. */
    String label(Context context) {
        return context.getString(titleRes);
    }

    /** What a tap does, in full, for the screen reader. */
    String action(Context context) {
        return context.getString(R.string.home_shortcut_open_spoken, context.getString(titleRes));
    }

    /** Why a tap cannot do it right now, as a sentence without any stored value; 0 if it can. */
    int unavailableReason(Context context) {
        return 0;
    }

    /**
     * What a tap on the tile does, decided by the state the tile shows now. Checks again when it
     * runs, and says why if the action is not possible then. The connect help belongs to the
     * section, which keeps it current and closes it with the screen.
     */
    abstract Runnable command(Activity activity, Runnable showConnectHelp);

    /** Shows why the action is not possible; false if it is. */
    final boolean explain(Activity activity) {
        int reason = unavailableReason(activity);
        if (reason == 0) return false;
        Toast.makeText(activity, reason, Toast.LENGTH_LONG).show();
        return true;
    }

    private static int unreadableReason(Context context) {
        if (!KeepADB.hasPermission(context)) return R.string.home_shortcut_needs_permission;
        return KeepADB.isEnabledOrNull(context, "app") == null
                ? R.string.home_shortcut_unreadable : 0;
    }

    static void openSettings(Activity activity, String destination) {
        activity.startActivity(SettingsActivity.entryIntent(activity, destination));
    }
}
