package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowScanResult;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.shadows.ShadowWifiInfo;

/**
 * #762: the single "Networks" view, driven through the real activity, its real dialogs and the
 * embedded decision component of #766. What is pinned, each invariant with its other side next to
 * it:
 *
 * <ul>
 *   <li>a trusted access point under a blocked name reads "Blocked" with the reason and never
 *       "Trusted", and reads "Trusted" without the name block;
 *   <li>"Stop trusting" and "Lift block" of an access point end in "Unknown"; lifting a name block
 *       gives the stored trust back;
 *   <li>with the privacy mode on no view and no description holds a Wi-Fi name or an address, and
 *       with it off they do (so the check can fail);
 *   <li>the undecided current network is asked through the embedded #766 component, and the list
 *       has no dialog of its own for that question.
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NetworkListNetworksViewTest {

    private static final String HOME = "Heimnetz";
    private static final String KITCHEN = "aa:bb:cc:11:22:33";
    private static final String HALL = "aa:bb:cc:11:22:44";
    private static final String CAFE = "Cafe Sonne";
    private static final String CAFE_AP = "12:34:56:78:9a:bc";

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private KeepADBFakeSettingsGateway gateway;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                Manifest.permission.WRITE_SECURE_SETTINGS, Manifest.permission.POST_NOTIFICATIONS);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        ShadowToast.reset();
    }

    @After
    public void tearDown() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
    }

    // --- Entry and order ---------------------------------------------------------------------

    @Test
    public void theViewHasItsOwnTitleIntroAndShowsTheCurrentNetworkBeforeTheSavedOnes() {
        connectTo(HOME, KITCHEN);
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);

        NetworkListActivity activity = open();

        TextView title = activity.findViewById(R.id.network_list_title);
        assertEquals(context.getString(R.string.networks_title), title.getText().toString());
        assertTrue(title.isAccessibilityHeading());
        assertEquals(context.getString(R.string.networks_intro),
                ((TextView) activity.findViewById(R.id.network_list_intro)).getText().toString());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.networks_root).getVisibility());

        String all = everythingShown(activity);
        int current = all.indexOf(context.getString(R.string.networks_section_current));
        int saved = all.indexOf(context.getString(R.string.networks_section_saved));
        assertTrue(all, current >= 0 && saved > current);
        assertTrue("Current network is named above the saved ones",
                all.indexOf(KITCHEN.toUpperCase(Locale.ROOT)) < all.indexOf(HALL.toUpperCase(Locale.ROOT)));
    }

    /** #714/#721: the band stands behind the address in the current card and in the saved rows. */
    @Test
    public void theBandStandsBehindTheAddressInTheCurrentCardAndInTheRowsAndOnlyWhenKnown() {
        shadowOf((Application) context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(HOME);
        shadowOf(info).setBSSID(KITCHEN);
        shadowOf(info).setFrequency(5180);
        shadowOf(wifiManager).setConnectionInfo(info);
        shadowOf(wifiManager).setScanResults(java.util.Collections.singletonList(
                ShadowScanResult.newInstance(HOME, HALL, "[WPA2-PSK-CCMP]", -50, 2412)));
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP);

        NetworkListActivity activity = open();

        String five = context.getString(R.string.network_band_5);
        String twoFour = context.getString(R.string.network_band_24);
        String current = texts(currentCard(activity));
        assertTrue(current, current.contains(KITCHEN.toUpperCase(Locale.ROOT) + " (" + five + ")"));
        String hall = texts(rowOf(activity, HALL));
        assertTrue(hall, hall.contains(HALL.toUpperCase(Locale.ROOT) + " (" + twoFour + ")"));
        assertFalse("The row of the other access point does not show this band", hall.contains(five));
        String unmeasured = texts(rowOf(activity, CAFE_AP));
        assertFalse("No measured band: no brackets, no placeholder: " + unmeasured,
                unmeasured.contains("GHz") || unmeasured.contains("("));
    }

    @Test
    public void dialogUsesTheSameBandAsTheRowAndRefreshesAfterResume() {
        shadowOf((Application) context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        connectNothing();
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);
        WifiManager wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        shadowOf(wifi).setScanResults(java.util.Collections.singletonList(
                ShadowScanResult.newInstance(HOME, HALL, "[WPA2-PSK-CCMP]", -50, 2412)));
        org.robolectric.android.controller.ActivityController<NetworkListActivity> controller =
                Robolectric.buildActivity(NetworkListActivity.class, NetworkListActivity.intent(context))
                        .setup();
        try {
            NetworkListActivity activity = controller.get();
            assertRowAndDialogBand(activity, R.string.network_band_24);
            AlertDialog old = ShadowAlertDialog.getLatestAlertDialog();
            controller.pause().stop();
            shadowOf(wifi).setScanResults(java.util.Collections.singletonList(
                    ShadowScanResult.newInstance(HOME, HALL, "[WPA2-PSK-CCMP]", -50, 5180)));
            controller.start().resume();
            ShadowLooper.idleMainLooper();
            assertFalse(old.isShowing());
            assertRowAndDialogBand(activity, R.string.network_band_5);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private void assertRowAndDialogBand(NetworkListActivity activity, int bandLabel) {
        String expected = HALL.toUpperCase(Locale.ROOT) + " (" + context.getString(bandLabel) + ")";
        View row = rowOf(activity, HALL);
        assertTrue(texts(row).contains(expected));
        row.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        String content = texts(dialog.getWindow().getDecorView());
        assertTrue(content, content.contains(expected));
    }

    /** #791 (F2): the tappable current card keeps the panel's inset, the badge stays inside it. */
    @Test
    public void theTappableCurrentCardKeepsItsInnerPaddingInTheTrustedAndTheBlockedState() {
        connectTo(HOME, KITCHEN);
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        View trusted = currentCard(open());
        assertTrue("Trusted card is tappable", trusted.isClickable());
        assertCardInset(trusted);

        KeepADBNetworkBlocklist.blockSsid(context, HOME);
        View blocked = currentCard(open());
        assertTrue("Blocked card is tappable", blocked.isClickable());
        assertCardInset(blocked);
    }

    private void assertCardInset(View card) {
        int min = (int) (12 * context.getResources().getDisplayMetrics().density);
        assertTrue("left padding " + card.getPaddingLeft(), card.getPaddingLeft() >= min);
        assertTrue("top padding " + card.getPaddingTop(), card.getPaddingTop() >= min);
        assertTrue("right padding " + card.getPaddingRight(), card.getPaddingRight() >= min);
        assertTrue("bottom padding " + card.getPaddingBottom(), card.getPaddingBottom() >= min);
    }

    /** #769: the shell closes with the back button and is not reachable from other apps. */
    @Test
    public void theBackButtonClosesTheListAndTheActivityIsNotExported() throws Exception {
        NetworkListActivity activity = open();
        assertEquals(context.getString(R.string.back),
                activity.findViewById(R.id.btn_back).getContentDescription());
        activity.findViewById(R.id.btn_back).performClick();
        assertTrue(activity.isFinishing());

        android.content.pm.ActivityInfo info = context.getPackageManager().getActivityInfo(
                new android.content.ComponentName(context, NetworkListActivity.class), 0);
        assertFalse("Other apps must not be able to open the list", info.exported);
        assertTrue(info.enabled);
    }

    // --- Unreadable current network (#1333) --------------------------------------------------

    @Test
    public void anUnreadableNetworkClaimsAPauseOnlyWhileKeepAliveIsOnAndKeepsTheRemedy() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectToUnreadable();
        String neutral = context.getString(R.string.network_unreadable_permission_missing);
        String paused = context.getString(R.string.network_cause_permission_missing);
        String grant = context.getString(R.string.location_permission_panel_grant_button);

        NetworkListActivity off = open();
        assertTrue(everythingShown(off), everythingShown(off).contains(neutral));
        assertFalse(everythingShown(off).contains(paused));
        assertNotNull(findButton(off.getWindow().getDecorView(), grant));

        KeepADBPreferences.setKeepAliveEnabled(context, true);
        NetworkListActivity on = open();
        assertTrue(everythingShown(on), everythingShown(on).contains(paused));
        assertNotNull(findButton(on.getWindow().getDecorView(), grant));
        assertTrue("showing the page changes no policy", KeepADBTrustedNetwork.isAllowlistMode(context));
    }

    /** Automation switches Keep-Alive behind the open page; nothing is redrawn for it. */
    @Test
    public void anOpenListFollowsKeepAliveInBothDirectionsWithoutARedraw() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        connectToUnreadable();
        NetworkListActivity activity = open();
        View root = activity.getWindow().getDecorView();
        TextView line = findText(root, context.getString(R.string.network_unreadable_permission_missing));
        assertNotNull(line);

        KeepADBPreferences.setKeepAliveEnabled(context, true);
        ShadowLooper.idleMainLooper();
        assertEquals(context.getString(R.string.network_cause_permission_missing),
                line.getText().toString());

        KeepADBPreferences.setKeepAliveEnabled(context, false);
        ShadowLooper.idleMainLooper();
        assertEquals(context.getString(R.string.network_unreadable_permission_missing),
                line.getText().toString());
        assertTrue("the same view, so scroll and dialogs stay", line.isAttachedToWindow());

        // Replaced by a redraw, the old line no longer listens; the new one does.
        activity.onRequestPermissionsResult(OnboardingPermissions.REQUEST_LOCATION,
                new String[0], new int[0]);
        assertFalse(line.isAttachedToWindow());
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        ShadowLooper.idleMainLooper();
        assertEquals(context.getString(R.string.network_unreadable_permission_missing),
                line.getText().toString());
        assertNotNull(findText(root, context.getString(R.string.network_cause_permission_missing)));
    }

    // --- Blocked before trusted ---------------------------------------------------------------

    @Test
    public void aTrustedAccessPointUnderABlockedNameShowsBlockedWithTheReasonAndNeverTrusted() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        String trusted = context.getString(R.string.networks_badge_trusted);
        String blocked = context.getString(R.string.network_badge_blocked);

        View before = rowOf(open(), KITCHEN);
        assertTrue("Control without a name block: trusted: " + description(before),
                statusWords(before).contains(trusted));
        assertFalse(statusWords(before).contains(blocked));

        KeepADBNetworkBlocklist.blockSsid(context, HOME);
        NetworkListActivity activity = open();
        View row = rowOf(activity, KITCHEN);
        String spoken = description(row);
        assertTrue("Blocked is the status: " + spoken, spoken.contains(blocked));
        assertTrue("... with the reason: " + spoken,
                spoken.contains(context.getString(R.string.networks_reason_name_trusted, HOME)));
        assertFalse("Never 'Trusted' as the status of a block: " + spoken,
                statusWords(row).contains(trusted));
        assertTrue(statusWords(row).contains(blocked));
        assertTrue("The group carries the name block",
                everythingShown(activity).contains(context.getString(R.string.networks_badge_name_blocked)));
    }

    @Test
    public void theCurrentNetworkIsBlockedNotTrustedUnderABlockedNameAndTrustedWithoutOne() {
        connectTo(HOME, KITCHEN);
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        String trusted = context.getString(R.string.networks_badge_trusted);
        String blocked = context.getString(R.string.network_badge_blocked);

        View beforeCard = currentCard(open());
        assertTrue(texts(beforeCard), statusWords(beforeCard).contains(trusted));
        assertFalse(texts(beforeCard), statusWords(beforeCard).contains(blocked));

        KeepADBNetworkBlocklist.blockSsid(context, HOME);
        View afterCard = currentCard(open());
        assertTrue(texts(afterCard), statusWords(afterCard).contains(blocked));
        assertFalse("The card of a blocked network never says trusted: " + texts(afterCard),
                statusWords(afterCard).contains(trusted));
        assertTrue(texts(afterCard),
                texts(afterCard).contains(context.getString(R.string.networks_reason_name_trusted, HOME)));
    }

    // --- The way back ------------------------------------------------------------------------

    @Test
    public void stopTrustingAndLiftingABlockBothEndInUnknownAndTheRowIsGone() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);
        NetworkListActivity activity = open();

        rowOf(activity, KITCHEN).performClick();
        press(R.string.networks_action_untrust);
        assertEquals(context.getString(R.string.networks_untrusted_toast), ShadowToast.getTextOfLatestToast());
        assertEquals(KeepADBNetworkList.Status.UNKNOWN, KeepADBNetworkList.statusOf(context, HOME, KITCHEN));
        assertNull("An unknown access point is no saved row", findRow(activity, KITCHEN));
        assertNotNull("The other access point is untouched", findRow(activity, HALL));

        rowOf(activity, HALL).performClick();
        press(R.string.networks_action_block);
        assertEquals(context.getString(R.string.network_decision_blocked_toast),
                ShadowToast.getTextOfLatestToast());
        assertTrue(statusWords(rowOf(activity, HALL)).contains(context.getString(R.string.network_badge_blocked)));

        rowOf(activity, HALL).performClick();
        press(R.string.networks_action_unblock);
        assertEquals(KeepADBNetworkList.Status.UNKNOWN, KeepADBNetworkList.statusOf(context, HOME, HALL));
        assertNull(findRow(activity, HALL));
        assertTrue("Nothing is stored for it any more", KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(KeepADBNetworkBlocklist.isEmpty(context));
        assertTrue("None of this switches Wireless Debugging: " + gateway.writes, gateway.writes.isEmpty());
    }

    @Test
    public void liftingTheNameBlockAsksFirstAndThenGivesTheStoredTrustBack() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        KeepADBNetworkBlocklist.blockSsid(context, HOME);
        NetworkListActivity activity = open();

        rowOf(activity, KITCHEN).performClick();
        press(R.string.networks_action_unblock_name);
        AlertDialog confirm = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(confirm.isShowing());
        assertTrue("Nothing is lifted before the user confirms",
                KeepADBNetworkBlocklist.isSsidBlocked(context, HOME));

        // Cancel first: still blocked. Then confirm.
        confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertTrue(KeepADBNetworkBlocklist.isSsidBlocked(context, HOME));

        rowOf(activity, KITCHEN).performClick();
        press(R.string.networks_action_unblock_name);
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertFalse(KeepADBNetworkBlocklist.isSsidBlocked(context, HOME));
        assertTrue("Trusted again as the stored trust applies",
                statusWords(rowOf(activity, KITCHEN)).contains(context.getString(R.string.networks_badge_trusted)));
    }

    @Test
    public void blockingAWifiNameFromTheGroupBlocksEveryAccessPointOfItAndOffersTheLiftAfterwards() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);
        NetworkListActivity activity = open();

        View header = groupHeader(activity, HOME);
        assertNotNull(header);
        assertTrue("The header is reachable by its own description: " + description(header),
                description(header).contains(HOME));
        header.performClick();
        press(R.string.network_decision_block_name, HOME);

        String blocked = context.getString(R.string.network_badge_blocked);
        assertTrue(statusWords(rowOf(activity, KITCHEN)).contains(blocked));
        assertTrue(statusWords(rowOf(activity, HALL)).contains(blocked));
        assertTrue(KeepADBNetworkBlocklist.isSsidBlocked(context, HOME));

        groupHeader(activity, HOME).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("The lift is offered where the block was set", button(dialog,
                context.getString(R.string.networks_action_unblock_name)));
        assertNull("... and blocking again is not", button(dialog,
                context.getString(R.string.network_decision_block_name, HOME)));
    }

    @Test
    public void aBlockedAddressTrustsAgainOnlyThroughTheExplicitTrustAnswerAndNotWhileTheNameIsBlocked() {
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP);
        connectTo(CAFE, CAFE_AP);
        NetworkListActivity activity = open();

        rowOf(activity, CAFE_AP).performClick();
        press(R.string.network_decision_trust);
        assertTrue(statusWords(rowOf(activity, CAFE_AP)).contains(context.getString(R.string.networks_badge_trusted)));
        assertFalse(KeepADBNetworkBlocklist.isBssidBlocked(context, CAFE_AP));

        // With the name blocked, "Trust" is not offered on a blocked address at all.
        KeepADBNetworkBlocklist.blockBssid(context, KITCHEN);
        connectTo(HOME, KITCHEN);
        KeepADBNetworkBlocklist.blockSsid(context, HOME);
        rowOf(open(), KITCHEN).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNull(button(dialog, context.getString(R.string.network_decision_trust)));
        assertNotNull(button(dialog, context.getString(R.string.networks_action_unblock)));
    }

    /**
     * The dialog of a row offers exactly what changes that row's state: a trusted one can be
     * blocked, no longer trusted, renamed or its name blocked; a blocked one can be lifted (and,
     * where the name allows, trusted). Each button also stays away where it does not apply.
     */
    @Test
    public void theDialogOfARowOffersOnlyWhatAppliesToItsState() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        NetworkListActivity activity = open();

        rowOf(activity, KITCHEN).performClick();
        AlertDialog trusted = ShadowAlertDialog.getLatestAlertDialog();
        for (int label : new int[] {R.string.networks_action_block, R.string.networks_action_untrust,
                R.string.networks_action_rename}) {
            assertNotNull(context.getString(label), button(trusted, context.getString(label)));
        }
        assertNotNull(button(trusted, context.getString(R.string.network_decision_block_name, HOME)));
        assertNotNull(button(trusted, context.getString(android.R.string.cancel)));
        assertNull("Nothing to lift on a trusted one", button(trusted,
                context.getString(R.string.networks_action_unblock)));
        assertNull("Nothing to trust on a trusted one", button(trusted,
                context.getString(R.string.network_decision_trust)));
        // Cancel changes nothing.
        button(trusted, context.getString(android.R.string.cancel)).performClick();
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
        assertTrue(KeepADBNetworkBlocklist.isEmpty(context));

        KeepADBNetworkListActions.blockAccessPoint(context, KITCHEN);
        rowOf(open(), KITCHEN).performClick();
        AlertDialog blocked = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(button(blocked, context.getString(R.string.network_decision_trust)));
        assertNotNull(button(blocked, context.getString(R.string.networks_action_unblock)));
        assertNull("Nothing to block twice", button(blocked, context.getString(R.string.networks_action_block)));
        assertNull(button(blocked, context.getString(R.string.networks_action_untrust)));
    }

    @Test
    public void anOwnNameGivenInTheDialogShowsInTheRowAndKeepsTheAddressBelowIt() {
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, HOME);
        NetworkListActivity activity = open();

        rowOf(activity, KITCHEN).performClick();
        press(R.string.networks_action_rename);
        AlertDialog rename = ShadowAlertDialog.getLatestAlertDialog();
        android.widget.EditText input = (android.widget.EditText) allViews(rename.getWindow().getDecorView())
                .stream().filter(v -> v instanceof android.widget.EditText).findFirst().get();
        input.setText("Kueche");
        rename.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        View row = rowOf(activity, KITCHEN);
        assertTrue(description(row), description(row).startsWith("Kueche"));
        assertTrue("The address stays visible in the row", texts(row).contains(KITCHEN.toUpperCase(Locale.ROOT)));
        assertEquals("The own name is display only: trust and name are untouched", HOME,
                KeepADBTrustedNetwork.getEntries(context).get(0).ssid());
    }

    // --- Names stored with an entry or a block (#796, #802) ----------------------------------------

    /** #796: the row of an entry whose label is only its address, through the real activity. */
    @Test
    public void aTrustedRowWithABssidLabelAndAStoredNameReadsBlockedWhenItsNameIsBlockedAndTrustedWithout() {
        connectNothing();
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, KITCHEN, HOME);
        String trusted = context.getString(R.string.networks_badge_trusted);
        String blocked = context.getString(R.string.network_badge_blocked);

        View before = rowOf(open(), KITCHEN);
        assertTrue("Control without a name block: trusted: " + description(before),
                statusWords(before).contains(trusted));
        assertFalse(statusWords(before).contains(blocked));

        KeepADBNetworkBlocklist.blockSsid(context, HOME);
        NetworkListActivity activity = open();
        View row = rowOf(activity, KITCHEN);
        String spoken = description(row);
        assertTrue("Blocked is the status: " + spoken, statusWords(row).contains(blocked));
        assertFalse("Never 'Trusted' while the name is blocked: " + spoken,
                statusWords(row).contains(trusted));
        assertTrue("... with the reason, the stored trust named as kept: " + spoken,
                spoken.contains(context.getString(R.string.networks_reason_name_trusted, HOME)));
        assertTrue("The group carries the name and its block",
                everythingShown(activity).contains(context.getString(R.string.networks_badge_name_blocked)));
        assertNotNull(groupHeader(activity, HOME));
    }

    /** #802: "Rename" on a blocked access point, from the dialog to the row and back. */
    @Test
    public void aBlockedAccessPointCanBeRenamedAndResetAndTheNameStaysWithTheBlock() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, null);
        NetworkListActivity activity = open();
        String blocked = context.getString(R.string.network_badge_blocked);

        rowOf(activity, CAFE_AP).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("Rename is offered on a blocked access point",
                button(dialog, context.getString(R.string.networks_action_rename)));
        press(R.string.networks_action_rename);
        AlertDialog rename = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(context.getString(R.string.network_ap_rename_title_blocked),
                shadowOf(rename).getTitle().toString());
        android.widget.EditText input = editField(rename);
        assertEquals("No name yet", "", input.getText().toString());
        assertEquals("Nothing to reset yet", View.GONE,
                rename.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
        input.setText("Ecke");
        rename.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        View row = rowOf(activity, CAFE_AP);
        assertTrue(description(row), description(row).startsWith("Ecke"));
        assertTrue("The address stays visible in the row", texts(row).contains(CAFE_AP.toUpperCase(Locale.ROOT)));
        assertTrue("Still blocked: " + description(row), statusWords(row).contains(blocked));
        assertEquals("Ecke", KeepADBNetworkBlocklist.getBlockedAccessPoint(context, CAFE_AP).customName);
        assertEquals("The Wi-Fi name is not touched", CAFE,
                KeepADBNetworkBlocklist.getBlockedAccessPoint(context, CAFE_AP).ssid);
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());

        // The name is offered again, pre-filled, with Reset.
        row.performClick();
        press(R.string.networks_action_rename);
        AlertDialog again = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Ecke", editField(again).getText().toString());
        assertEquals("Reset is offered once there is a name", View.VISIBLE,
                again.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
        again.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        ShadowLooper.idleMainLooper();
        assertNull(KeepADBNetworkBlocklist.getBlockedAccessPoint(context, CAFE_AP).customName);
        assertFalse("Back to the address as the title: " + description(rowOf(activity, CAFE_AP)),
                description(rowOf(activity, CAFE_AP)).startsWith("Ecke"));

        // Cancel changes nothing.
        rowOf(activity, CAFE_AP).performClick();
        press(R.string.networks_action_rename);
        AlertDialog cancelled = ShadowAlertDialog.getLatestAlertDialog();
        editField(cancelled).setText("Verworfen");
        cancelled.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertNull(KeepADBNetworkBlocklist.getBlockedAccessPoint(context, CAFE_AP).customName);
    }

    @Test
    public void renamingABlockedAccessPointWhoseBlockWasLiftedMeanwhileStoresNothing() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, null);
        NetworkListActivity activity = open();
        rowOf(activity, CAFE_AP).performClick();
        press(R.string.networks_action_rename);
        AlertDialog rename = ShadowAlertDialog.getLatestAlertDialog();
        editField(rename).setText("Spaet");

        KeepADBNetworkBlocklist.unblockBssid(context, CAFE_AP);
        rename.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertTrue("No block, so no name to resurrect", context.getSharedPreferences("keepadb_prefs",
                Context.MODE_PRIVATE).getAll().keySet().stream()
                .noneMatch(key -> key.startsWith("blocked_bssid_")));
        assertFalse(KeepADBNetworkBlocklist.isBssidBlocked(context, CAFE_AP));
    }

    @Test
    public void noFreeIdAfterBlockLiftedWithDialogOpenDoesNotRestoreTheOldBlock() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, "Ecke");
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putInt(KeepADBTrustedNetwork.KEY_NEXT_ID, KeepADBTrustedNetwork.MAX_NEXT_ID).commit();
        NetworkListActivity activity = open();
        rowOf(activity, CAFE_AP).performClick();
        KeepADBNetworkBlocklist.unblockBssid(context, CAFE_AP);

        press(R.string.network_decision_trust);

        assertFalse(KeepADBNetworkBlocklist.isBssidBlocked(context, CAFE_AP));
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertEquals(context.getString(R.string.network_ap_allow_no_capacity_toast),
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void noFreeIdRestoresTheBlockAndExplainsCapacity() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, "Ecke");
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putInt(KeepADBTrustedNetwork.KEY_NEXT_ID, KeepADBTrustedNetwork.MAX_NEXT_ID).commit();
        NetworkListActivity activity = open();

        rowOf(activity, CAFE_AP).performClick();
        press(R.string.network_decision_trust);

        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
        assertTrue(KeepADBNetworkBlocklist.isBssidBlocked(context, CAFE_AP));
        assertEquals("Ecke", KeepADBNetworkBlocklist.getBlockedAccessPoint(context, CAFE_AP).customName);
        assertEquals(context.getString(R.string.network_ap_allow_no_capacity_toast),
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void trustingARenamedBlockedAccessPointKeepsItsOwnNameAndItsWifiName() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, "Ecke");
        NetworkListActivity activity = open();

        rowOf(activity, CAFE_AP).performClick();
        press(R.string.network_decision_trust);

        View row = rowOf(activity, CAFE_AP);
        assertTrue(description(row), description(row).startsWith("Ecke"));
        assertTrue(statusWords(row).contains(context.getString(R.string.networks_badge_trusted)));
        KeepADBTrustedNetwork.Entry entry = KeepADBTrustedNetwork.getEntries(context).get(0);
        assertEquals("Ecke", entry.customName);
        assertEquals(CAFE, entry.savedSsid);
        assertEquals(CAFE_AP, entry.label);
        assertFalse(KeepADBNetworkBlocklist.isBssidBlocked(context, CAFE_AP));
    }

    /** What the stored Wi-Fi name of a block changes in the dialog: the name actions become reachable. */
    @Test
    public void aBlockedRowWithAStoredNameOffersTheNameBlockLiftAndNoTrustWhileItsNameIsBlocked() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, null);

        rowOf(open(), CAFE_AP).performClick();
        AlertDialog plain = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("Control: trust is offered while the name is not blocked",
                button(plain, context.getString(R.string.network_decision_trust)));
        assertNull(button(plain, context.getString(R.string.networks_action_unblock_name)));

        KeepADBNetworkBlocklist.blockSsid(context, CAFE);
        NetworkListActivity activity = open();
        View row = rowOf(activity, CAFE_AP);
        assertTrue("The address block stays the reason: " + description(row),
                description(row).contains(context.getString(R.string.networks_reason_access_point)));
        row.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNull("No trust while the name is blocked",
                button(dialog, context.getString(R.string.network_decision_trust)));
        assertNotNull(button(dialog, context.getString(R.string.networks_action_unblock_name)));
        assertNotNull(button(dialog, context.getString(R.string.networks_action_unblock)));
    }

    @Test
    public void blockingATrustedRowFromTheListKeepsItsOwnNameAndNameWithTheBlock() {
        connectNothing();
        KeepADBTrustedNetwork.Entry entry = KeepADBTrustedNetwork.addBssid(context, KITCHEN, KITCHEN, HOME);
        KeepADBTrustedNetwork.setCustomName(context, entry.id, "Kueche");
        NetworkListActivity activity = open();

        rowOf(activity, KITCHEN).performClick();
        press(R.string.networks_action_block);

        View row = rowOf(activity, KITCHEN);
        assertTrue(description(row), description(row).startsWith("Kueche"));
        assertTrue(statusWords(row).contains(context.getString(R.string.network_badge_blocked)));
        KeepADBNetworkBlocklist.BlockedAccessPoint block = KeepADBNetworkBlocklist.getBlockedAccessPoint(context, KITCHEN);
        assertEquals("Kueche", block.customName);
        assertEquals(HOME, block.ssid);
        assertNotNull("Filed under the name it had", groupHeader(activity, HOME));
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
    }

    /** The privacy limits stay: no stored name and no own name of a block in any view while it is on. */
    @Test
    public void privacyModeHidesTheStoredAndTheOwnNamesOfBlockedAndTrustedRowsAndOffShowsThem() {
        connectNothing();
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP, CAFE, "Ecke");
        KeepADBTrustedNetwork.addBssid(context, KITCHEN, KITCHEN, HOME);
        String[] secrets = {CAFE, HOME, "Ecke", CAFE_AP, CAFE_AP.toUpperCase(Locale.ROOT),
                KITCHEN.toUpperCase(Locale.ROOT)};

        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        String visible = everythingShown(open());
        for (String secret : secrets) {
            assertTrue("Control: with privacy off '" + secret + "' is shown: " + visible,
                    visible.toLowerCase(Locale.ROOT).contains(secret.toLowerCase(Locale.ROOT)));
        }

        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        org.robolectric.android.controller.ActivityController<NetworkListActivity> controller =
                Robolectric.buildActivity(NetworkListActivity.class, NetworkListActivity.intent(context))
                        .setup();
        NetworkListActivity activity = controller.get();
        ShadowLooper.idleMainLooper();
        String hidden = everythingShown(activity).toLowerCase(Locale.ROOT);
        for (String secret : secrets) {
            assertFalse("Privacy mode must hide '" + secret + "': " + hidden,
                    hidden.contains(secret.toLowerCase(Locale.ROOT)));
        }
        assertNull("The embedded decision is not even built",
                findDecision(activity));
        assertTrue(hidden.contains(context.getString(R.string.networks_hidden_title).toLowerCase(Locale.ROOT)));

        // #904: the placeholder's "Show" reveals this screen only; the switch itself stays on.
        findButton(activity.getWindow().getDecorView(), context.getString(R.string.networks_hidden_show))
                .performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(KeepADBPreferences.isAppPrivacyEnabled(context));
        assertTrue(everythingShown(activity).contains(CAFE));

        // Leaving the screen ends the reveal: it comes back masked.
        controller.pause().stop();
        controller.start().resume();
        ShadowLooper.idleMainLooper();
        String again = everythingShown(activity).toLowerCase(Locale.ROOT);
        for (String secret : secrets) {
            assertFalse("After leaving the screen '" + secret + "' is hidden again: " + again,
                    again.contains(secret.toLowerCase(Locale.ROOT)));
        }
        controller.pause().stop().destroy();
    }

    // --- Recently asked (#949) ---------------------------------------------------------------

    private static final String STORE = "Markt WLAN";
    private static final String STORE_AP = "de:ad:be:ef:00:01";

    private void recordPrompt(String ssid, String bssid, long at) {
        KeepADBBlockedNetworkHistory.record(context, new KeepADBNetworkIdentity(ssid, bssid), at);
    }

    @Test
    public void recentlyAskedNetworksStandBetweenCurrentAndSavedNewestFirstAndTheSettingsComeLast() {
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        connectTo(HOME, KITCHEN);
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);
        long now = System.currentTimeMillis();
        recordPrompt(CAFE, CAFE_AP, now - 3_600_000L);
        recordPrompt(STORE, STORE_AP, now - 60_000L);

        String all = everythingShown(open());

        int current = all.indexOf(context.getString(R.string.networks_section_current));
        int recent = all.indexOf(context.getString(R.string.networks_section_recent));
        int saved = all.indexOf(context.getString(R.string.networks_section_saved));
        int settings = all.indexOf(context.getString(R.string.protection_title));
        int glossary = all.indexOf(context.getString(R.string.networks_glossary_toggle));
        assertTrue(all, current >= 0 && recent > current && saved > recent);
        assertTrue("Settings and glossary follow the networks: " + all,
                settings > saved && glossary > settings
                        && all.indexOf(context.getString(R.string.networks_level,
                                KeepADBForceNotice.levelLabel(context))) > settings);
        int store = all.indexOf(STORE);
        int cafe = all.indexOf(CAFE);
        assertTrue("Newest first: " + all, store > recent && cafe > store && cafe < saved);
        assertTrue(all, all.contains(STORE_AP.toUpperCase(Locale.ROOT)));
    }

    @Test
    public void decidedAndCurrentAccessPointsAreNotRecentlyAskedAndWithoutEntriesThereIsNoSection() {
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        connectTo(STORE, STORE_AP);
        long now = System.currentTimeMillis();
        recordPrompt(STORE, STORE_AP, now);
        recordPrompt(CAFE, CAFE_AP, now);
        recordPrompt(HOME, HALL, now);
        KeepADBNetworkBlocklist.blockBssid(context, CAFE_AP);
        KeepADBTrustedNetwork.addBssid(context, HALL, HOME);

        String all = everythingShown(open());

        assertFalse("Nothing left to ask: " + all,
                all.contains(context.getString(R.string.networks_section_recent)));
        // Control: the current one is still asked, in its own card.
        assertNotNull(findDecision(open()));
    }

    @Test
    public void decideOpensTheDecisionForThatAccessPointAndRemoveDropsTheRecordOnly() {
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        connectNothing();
        recordPrompt(STORE, STORE_AP, System.currentTimeMillis());
        NetworkListActivity activity = open();
        View root = activity.getWindow().getDecorView();

        Button decide = findButton(root, context.getString(R.string.networks_recent_decide));
        assertNotNull(texts(root), decide);
        assertEquals(context.getString(R.string.networks_recent_decide_a11y,
                        STORE + ", " + STORE_AP.toUpperCase(Locale.ROOT)),
                decide.getContentDescription().toString());
        decide.performClick();
        Intent intent = shadowOf(activity).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(NetworkDecisionActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(STORE_AP, intent.getStringExtra(KeepADBNetworkTrustPrompt.EXTRA_BSSID));
        assertEquals("Opening the question decides nothing",
                KeepADBNetworkDecision.Status.PENDING,
                KeepADBNetworkDecision.resolve(context, STORE_AP).status);

        findButton(root, context.getString(R.string.networks_recent_remove)).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(KeepADBBlockedNetworkHistory.getEntries(context).isEmpty());
        assertFalse(KeepADBNetworkBlocklist.isBssidBlocked(context, STORE_AP));
        assertFalse(everythingShown(activity).contains(STORE));
    }

    /** #799/#949: a focus request for a recently asked access point marks its row. */
    @Test
    public void aFocusRequestForARecentlyAskedAccessPointHighlightsItsRow() {
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        connectNothing();
        recordPrompt(STORE, STORE_AP, System.currentTimeMillis());
        recordPrompt(CAFE, CAFE_AP, System.currentTimeMillis());

        NetworkListActivity activity = Robolectric.buildActivity(NetworkListActivity.class,
                NetworkListActivity.intent(context, STORE_AP)).setup().get();
        ShadowLooper.idleMainLooper();

        View selected = null;
        for (View view : allViews(activity.getWindow().getDecorView())) {
            if (view.isSelected() && view instanceof LinearLayout) selected = view;
        }
        assertNotNull("The row of the requested access point is marked", selected);
        String row = texts(selected);
        assertTrue(row, row.contains(STORE));
        assertFalse(row, row.contains(CAFE));
    }

    @Test
    public void privacyModeHidesRecentlyAskedNetworksAndOffShowsThem() {
        connectNothing();
        recordPrompt(STORE, STORE_AP, System.currentTimeMillis());

        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        assertTrue("Control", everythingShown(open()).contains(STORE));

        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        String hidden = everythingShown(open()).toLowerCase(Locale.ROOT);
        assertFalse(hidden, hidden.contains(STORE.toLowerCase(Locale.ROOT)));
        assertFalse(hidden, hidden.contains(STORE_AP));
        assertFalse(hidden, hidden.contains(
                context.getString(R.string.networks_section_recent).toLowerCase(Locale.ROOT)));
    }

    // --- Helpers -----------------------------------------------------------------------------

    private NetworkListActivity open() {
        NetworkListActivity activity = Robolectric.buildActivity(NetworkListActivity.class,
                NetworkListActivity.intent(context)).setup().get();
        ShadowLooper.idleMainLooper();
        return activity;
    }

    private void connectTo(String ssid, String bssid) {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(ssid);
        shadowOf(info).setBSSID(bssid);
        shadowOf(wifiManager).setConnectionInfo(info);
    }

    private void connectToUnreadable() {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = ShadowWifiInfo.newInstance();
        shadowOf(info).setSSID(WifiManager.UNKNOWN_SSID);
        shadowOf(info).setBSSID(KeepADBNetworkIdentity.REDACTED_BSSID);
        shadowOf(wifiManager).setConnectionInfo(info);
    }

    private void connectNothing() {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        shadowOf(wifiManager).setConnectionInfo(null);
    }

    /** Presses a button of the latest dialog by its label; every button closes it first. */
    private void press(int labelRes, Object... args) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull("A dialog is open", dialog);
        String label = context.getString(labelRes, args);
        Button button = button(dialog, label);
        assertNotNull("Button '" + label + "' in " + texts(dialog.getWindow().getDecorView()), button);
        button.performClick();
        ShadowLooper.idleMainLooper();
    }

    private static android.widget.EditText editField(AlertDialog dialog) {
        for (View view : allViews(dialog.getWindow().getDecorView())) {
            if (view instanceof android.widget.EditText) return (android.widget.EditText) view;
        }
        throw new AssertionError("No input field in " + texts(dialog.getWindow().getDecorView()));
    }

    private static Button button(AlertDialog dialog, String label) {
        return findButton(dialog.getWindow().getDecorView(), label);
    }

    private static Button buttonIn(View root, String label) {
        return findButton(root, label);
    }

    private static Button findButton(View root, String label) {
        for (View view : allViews(root)) {
            if (view instanceof Button && label.contentEquals(((Button) view).getText())) {
                return (Button) view;
            }
        }
        return null;
    }

    private static TextView findText(View root, String text) {
        for (View view : allViews(root)) {
            if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) {
                return (TextView) view;
            }
        }
        return null;
    }

    private static Switch findSwitch(Activity activity) {
        for (View view : allViews(activity.getWindow().getDecorView())) {
            if (view instanceof Switch) return (Switch) view;
        }
        return null;
    }

    private static NetworkDecisionView findDecision(Activity activity) {
        for (View view : allViews(activity.getWindow().getDecorView())) {
            if (view instanceof NetworkDecisionView) return (NetworkDecisionView) view;
        }
        return null;
    }

    /** The saved row whose spoken line contains {@code bssid}, or null. */
    private static View findRow(Activity activity, String bssid) {
        for (View view : allViews(activity.getWindow().getDecorView())) {
            if (view.isClickable() && view.getContentDescription() != null
                    && view.getContentDescription().toString().toLowerCase(Locale.ROOT)
                            .contains(bssid.toLowerCase(Locale.ROOT))) {
                return view;
            }
        }
        return null;
    }

    private static View rowOf(Activity activity, String bssid) {
        View row = findRow(activity, bssid);
        assertNotNull("Row of " + bssid + " in " + everythingShown(activity), row);
        return row;
    }

    private static View groupHeader(Activity activity, String ssid) {
        for (View view : allViews(activity.getWindow().getDecorView())) {
            if (view.isClickable() && view.getContentDescription() != null
                    && view.getContentDescription().toString().contains(ssid)
                    && view instanceof LinearLayout && ((LinearLayout) view).getMinimumHeight() > 0
                    && !isRowDescription(view.getContentDescription().toString())) {
                return view;
            }
        }
        return null;
    }

    private static boolean isRowDescription(String description) {
        return description.toLowerCase(Locale.ROOT).matches(".*[0-9a-f]{2}:[0-9a-f]{2}:[0-9a-f]{2}.*");
    }

    /** The card below the "current network" heading: the first panel after it. */
    private static View currentCard(Activity activity) {
        ViewGroup root = activity.findViewById(R.id.networks_root);
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof TextView && ((TextView) child).getText().toString()
                    .equalsIgnoreCase(RuntimeEnvironment.getApplication()
                            .getString(R.string.networks_section_current))) {
                return root.getChildAt(i + 1);
            }
        }
        throw new AssertionError("No current network section: " + everythingShown(activity));
    }

    /**
     * The status words a row or card shows: every text that is exactly one word of the status
     * vocabulary and every part of the spoken line. A sentence that merely mentions a status
     * ("Trusted again once ...") is no status.
     */
    private static List<String> statusWords(View root) {
        List<String> words = new ArrayList<>();
        for (View view : allViews(root)) {
            if (view instanceof TextView) words.add(((TextView) view).getText().toString());
            if (view.getContentDescription() != null) {
                for (String part : view.getContentDescription().toString().split(", ")) words.add(part);
            }
        }
        return words;
    }

    private static String description(View view) {
        CharSequence description = view.getContentDescription();
        return description == null ? "" : description.toString();
    }

    private static String texts(View root) {
        StringBuilder out = new StringBuilder();
        collect(root, out);
        return out.toString();
    }

    private static String everythingShown(Activity activity) {
        return texts(activity.getWindow().getDecorView());
    }

    /** Every text and every description a view can carry: what a screen reader or the eye reaches. */
    private static void collect(View view, StringBuilder out) {
        if (view instanceof TextView) {
            out.append(((TextView) view).getText()).append('\n');
            if (((TextView) view).getHint() != null) out.append(((TextView) view).getHint()).append('\n');
        }
        if (view.getContentDescription() != null) out.append(view.getContentDescription()).append('\n');
        if (view.getStateDescription() != null) out.append(view.getStateDescription()).append('\n');
        if (view.getTooltipText() != null) out.append(view.getTooltipText()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }

    private static List<View> allViews(View root) {
        List<View> views = new ArrayList<>();
        views.add(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) views.addAll(allViews(group.getChildAt(i)));
        }
        return views;
    }
}
