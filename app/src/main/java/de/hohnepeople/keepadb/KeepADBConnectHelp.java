package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * #952: "Connect a computer", the short help for the step Android requires before a new computer can
 * connect to Wireless debugging: pairing it once. Opened from the link below the endpoint of the
 * home screen and from the last page of the setup assistant.
 *
 * <p>KeepADB cannot read whether a computer is paired, pairs nothing itself and shows no pairing
 * code, so the help never claims a pairing state: it says what to do, in three steps. The commands
 * are technical text and stay as they are in every language; Android's own screens keep Android's
 * names in quotation marks, KeepADB's switch is called "Wifi-ADB".
 *
 * <p>#1066: while the screen does not hide addresses, the commands carry the real values KeepADB
 * knows (the Wi-Fi IPv4 address in {@code adb pair}, the live endpoint in {@code adb connect});
 * otherwise, or without a value, the placeholders. A copy button next to each command copies
 * exactly the text shown.
 */
final class KeepADBConnectHelp {
    /** Step 2: run once on each computer; the code is entered at its prompt. Not translated. */
    static final String COMMAND_PAIR = "adb pair <ip>:<pairing-port>";
    /** Step 3: the endpoint KeepADB shows (the tap on the address copies this command). Not translated. */
    static final String COMMAND_CONNECT = "adb connect <ip>:<port>";

    /** #1066: the device's Wi-Fi IPv4 address; replaceable in tests. */
    static Function<Context, String> wifiHostSource = KeepADBEndpoint::getWifiIpAddress;

    private KeepADBConnectHelp() {}

    /** The pair command as shown: the Wi-Fi IPv4 address only when known and not hidden. */
    static String pairCommand(Context context) {
        String host = KeepADBPrivacy.isAppMasked(context) ? null : wifiHostSource.apply(context);
        if (host == null || host.isEmpty() || host.contains(":")) return COMMAND_PAIR;
        return "adb pair " + host + ":<pairing-port>";
    }

    /** The connect command as shown: the live endpoint only when known and not hidden. */
    static String connectCommand(Context context) {
        return connectCommand(context, KeepADBFixedPortSurfaces.snapshot(context));
    }

    /** #1069: with the fixed port while {@code fixedPort} is active. */
    static String connectCommand(Context context, KeepADBFixedPortSurfaces.Snapshot fixedPort) {
        if (KeepADBPrivacy.isAppMasked(context)) return COMMAND_CONNECT;
        KeepADBEndpointCoordinator.Snapshot endpoint = KeepADBEndpointCoordinator.snapshot();
        if (endpoint.host == null || endpoint.port <= 0) return COMMAND_CONNECT;
        return KeepADBEndpointText.adbConnectCommand(endpoint.host, fixedPort.port(endpoint.port));
    }

    /** #1069: "TCP (unencrypted)" below the command while the fixed port is active, else empty. */
    static String transportLabel(Context context, KeepADBFixedPortSurfaces.Snapshot fixedPort) {
        return fixedPort.active ? context.getString(R.string.fixed_port_status_label) : "";
    }

    /**
     * Shows the help as a dialog: its three steps scroll, so the content also fits at a large font
     * scale, and the buttons are "Open developer options" and "Close".
     */
    static AlertDialog show(Activity activity) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(R.string.connect_help_title)
                .setView(buildContent(activity))
                .setPositiveButton(R.string.connect_help_open_settings,
                        (d, which) -> openDeveloperOptions(activity))
                .setNegativeButton(R.string.onboarding_close, null);
        // #1467 (E-1): only the user knows; opening the help says nothing about a pairing.
        if (SetupShortcutOffer.awaitsPairing(activity)) {
            builder.setNeutralButton(R.string.purpose_offer_confirm,
                    (d, which) -> SetupShortcutOffer.confirmPaired(activity));
        }
        AlertDialog dialog = builder.create();
        KeepADBPrivacy.followScreenProtection(activity, dialog);
        dialog.show();
        return dialog;
    }

    /** The three steps with their commands, in a scroll view. */
    static View buildContent(Context context) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        // #905: a custom view gets no dialog inset of its own; the title's 24 dp keep it aligned.
        int inset = dp(context, 24);
        content.setPadding(inset, dp(context, 8), inset, 0);

        boolean tv = TelevisionUi.isTelevision(context);
        content.addView(step(context, 1, context.getString(tv
                ? R.string.tv_connect_help_step_device : R.string.connect_help_step_phone)));
        content.addView(step(context, 2, context.getString(tv
                ? R.string.tv_connect_help_step_pair : R.string.connect_help_step_pair)));
        content.addView(command(context, KeepADBConnectHelp::pairCommand, "adb pair",
                R.string.connect_help_copy_pair));
        content.addView(step(context, 3, context.getString(tv
                ? R.string.tv_connect_help_step_connect : R.string.connect_help_step_connect)));
        content.addView(connectBlock(context));
        content.addView(expiryNote(context));

        ScrollView scroll = new ScrollView(context);
        if (tv) scroll.setFocusable(true);
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /**
     * Android's developer options, where "Wireless debugging" and its pairing live. A device that
     * has no such screen gets the neutral "no app found" toast of the other system links.
     */
    static void openDeveloperOptions(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, R.string.settings_no_browser_found, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * #1119: Android forgets a computer after the pairing timeout without a connection; a shown
     * endpoint with "failed to connect" then means: pair again (step 2). The days come from the
     * system setting; an unreadable setting gives no note (empty), never an assumed duration.
     */
    static String expiryText(Context context) {
        Long timeout = KeepADBPairingTimeout.read(context);
        if (timeout != null && timeout == 0L) {
            return context.getString(R.string.connect_help_expiry_never);
        }
        if (!KeepADBPairingTimeout.expires(timeout)) return "";
        return context.getString(R.string.connect_help_expiry,
                KeepADBPairingTimeout.duration(context.getResources(), timeout));
    }

    private static TextView expiryNote(Context context) {
        TextView view = new TextView(context);
        String text = expiryText(context);
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        // night_muted reaches only 3.7:1 on the dialog's gray; the smaller size keeps it secondary.
        view.setTextColor(context.getColor(R.color.night_text));
        view.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        view.setLineSpacing(dp(context, 3), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 12);
        view.setLayoutParams(params);
        return view;
    }

    private static TextView step(Context context, int number, String text) {
        TextView view = new TextView(context);
        view.setText(number + ". " + text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setTextColor(context.getColor(R.color.night_text));
        view.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        view.setLineSpacing(dp(context, 3), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 12);
        view.setLayoutParams(params);
        return view;
    }

    /**
     * #1066: rebuilds the command texts of a dialog that is showing, for instance after the screen
     * hides addresses again on its return to the front (a "Show on this screen" ends there).
     */
    static void refresh(AlertDialog dialog) {
        if (dialog == null || !dialog.isShowing() || dialog.getWindow() == null) return;
        refreshCommands(dialog.getWindow().getDecorView(), dialog.getContext());
    }

    @SuppressWarnings("unchecked")
    private static void refreshCommands(View view, Context context) {
        if (view instanceof TextView && view.getTag() instanceof Function) {
            ((TextView) view).setText(((Function<Context, String>) view.getTag()).apply(context));
        }
        if (view.getTag() instanceof Consumer) {
            ((Consumer<Context>) view.getTag()).accept(context);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                refreshCommands(group.getChildAt(i), context);
            }
        }
    }

    /** A command and, at its end, a button that copies exactly the text shown at that moment. */
    private static View command(Context context, Function<Context, String> source, String clipLabel,
            int copyDescriptionRes) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(context, 4);
        row.setLayoutParams(rowParams);
        // A null source: the caller draws the text itself (see connectBlock).
        TextView command = commandText(context, source == null ? "" : source.apply(context));
        command.setTag(source);
        row.addView(command, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (TelevisionUi.isTelevision(context)) return row;
        ImageButton copy = new ImageButton(context);
        copy.setImageResource(R.drawable.ic_copy);
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        copy.setBackgroundResource(ripple.resourceId);
        copy.setContentDescription(context.getString(copyDescriptionRes));
        copy.setOnClickListener(v -> KeepADBClipboard.copy(context, clipLabel, command.getText(),
                KeepADBEndpointText.isCopySensitive(context), R.string.onboarding_copy_done));
        int size = dp(context, 48);
        row.addView(copy, new LinearLayout.LayoutParams(size, size));
        return row;
    }

    /**
     * #1069: the connect command and, below it, the transport label. One fixed-port snapshot per
     * draw sets both, so the command and its label never describe different states.
     */
    private static View connectBlock(Context context) {
        LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.VERTICAL);
        View row = command(context, null, KeepADBEndpointText.ADB_CONNECT_LABEL,
                R.string.endpoint_copy_action);
        TextView command = (TextView) ((ViewGroup) row).getChildAt(0);
        TextView label = new TextView(context);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setTextColor(context.getColor(R.color.night_muted));
        label.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        block.addView(row);
        block.addView(label);
        Consumer<Context> draw = ctx -> {
            KeepADBFixedPortSurfaces.Snapshot fixedPort = KeepADBFixedPortSurfaces.snapshot(ctx);
            command.setText(connectCommand(ctx, fixedPort));
            String text = transportLabel(ctx, fixedPort);
            label.setText(text);
            label.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        };
        draw.accept(context);
        block.setTag(draw);
        return block;
    }

    private static TextView commandText(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setTextColor(context.getColor(R.color.text_yellow));
        // #1066 review: no text selection. Its system Copy would bypass the sensitive-clip flag;
        // the copy button next to the command is the one way to copy it.
        // A command reads left to right in every language, also in a right-to-left layout.
        view.setTextDirection(View.TEXT_DIRECTION_LTR);
        return view;
    }

    private static int dp(Context context, int value) {
        return KeepADBUiKit.dp(context, value);
    }
}
