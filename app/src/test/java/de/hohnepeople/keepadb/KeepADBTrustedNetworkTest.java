package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class KeepADBTrustedNetworkTest {

    /**
     * #492 reversed by #760: only the exact string {@code all_wifi} -- an explicit, persisted choice
     * -- selects the legacy open policy. Anything else, including a corrupted or differently-cased
     * value or a removed key, is the allowlist: a value nobody chose must not stand in for the wide
     * policy. (#492 had it the other way round, when the wide policy was the default.)
     *
     * <p>Note what this does *not* weaken: it changes which networks may trigger an *automatic*
     * re-enable only towards the safe side; an installation that really is on the allowlist still
     * fails closed on every unlisted or unreadable identity, which the tests below pin.
     */
    @Test
    public void onlyTheExactAllWifiValueSelectsTheLegacyOpenPolicy() {
        for (String mode : new String[] { null, "", "unknown", "ALLOWLIST", "ALL_WIFI", "all_wifi ",
                "allowlist" }) {
            FakeContext context = new FakeContext();
            context.getSharedPreferences("keepadb_prefs", 0).edit()
                    .putString("trusted_network_mode", mode).apply();
            assertEquals("Must not read '" + mode + "' as the legacy open policy",
                    KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
            assertTrue(KeepADBTrustedNetwork.isAllowlistMode(context));
            assertFalse(KeepADBTrustedNetwork.isCurrentNetworkTrusted(context));
            assertEquals(KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE,
                    KeepADBTrustedNetwork.getBlockReason(context));
        }
        FakeContext context = new FakeContext();
        context.getSharedPreferences("keepadb_prefs", 0).edit()
                .putString("trusted_network_mode", KeepADBTrustedNetwork.MODE_ALL_WIFI).apply();
        assertEquals(KeepADBTrustedNetwork.MODE_ALL_WIFI, KeepADBTrustedNetwork.getMode(context));
        assertFalse(KeepADBTrustedNetwork.isAllowlistMode(context));
        assertTrue(KeepADBTrustedNetwork.isCurrentNetworkTrusted(context));
    }

    /**
     * #625: every placeholder or masked BSSID fails closed -- also when the very same SSID was
     * verified trusted on the call immediately before, and also once it is verified again
     * afterwards. Pins both halves of the pure-function invariant: a masked reading never
     * inherits trust from an earlier call, and it never spoils a later genuine match either.
     */
    @Test
    public void placeholderBssidsNeverInheritTrustFromAnEarlierVerifiedReading() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        KeepADBNetworkIdentity verified =
                new KeepADBNetworkIdentity("Home", "aa:bb:cc:dd:ee:ff");
        for (String bssid : new String[] { KeepADBNetworkIdentity.REDACTED_BSSID, null, "",
                KeepADBNetworkIdentity.UNSET_BSSID, "unknown", " ",
                KeepADBNetworkIdentity.REDACTED_BSSID + " " }) {
            assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, verified));
            assertFalse("Must reject BSSID right after a verified reading: " + bssid,
                    KeepADBTrustedNetwork.isTrustedForTesting(context,
                            new KeepADBNetworkIdentity("Home", bssid)));
            assertTrue("A rejected reading must not spoil the next genuine match",
                    KeepADBTrustedNetwork.isTrustedForTesting(context, verified));
        }
    }

    /**
     * #625: a masked BSSID is not trusted whatever the SSID reads -- the verified one, an
     * unavailable one, or a different one. There is no SSID-continuity rescue for masked readings.
     */
    @Test
    public void maskedBssidIsNeverTrustedWhateverTheSsidReads() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        KeepADBNetworkIdentity verified =
                new KeepADBNetworkIdentity("Home", "aa:bb:cc:dd:ee:ff");
        for (String ssid : new String[] { "Home", "\"Home\"", null,
                android.net.wifi.WifiManager.UNKNOWN_SSID, "", "\"\"", "Neighbor" }) {
            assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, verified));
            assertFalse("Masked BSSID must fail closed for SSID: " + ssid,
                    KeepADBTrustedNetwork.isTrustedForTesting(context,
                            new KeepADBNetworkIdentity(ssid, KeepADBNetworkIdentity.REDACTED_BSSID)));
        }
    }

    @Test
    public void freshInstallDefaultsToTheAllowlistAndPersistsIt() {
        FakeContext context = new FakeContext();
        // #760 reversed #492's default: a new installation (no stored mode) trusts access points
        // the user listed and nothing else. It is persisted on the first read, like every
        // decision of this migration, so a later change of the default cannot move it.
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
        assertTrue(KeepADBTrustedNetwork.isAllowlistMode(context));
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST,
                context.getSharedPreferences("keepadb_prefs", 0)
                        .getString("trusted_network_mode", null));
        assertFalse("The SSID alternative is a second, separate opt-in",
                KeepADBTrustedNetwork.isSsidMatchingEnabled(context));
        assertFalse("The derived name switch starts off",
                KeepADBTrustedNetwork.isTrustByNameEnabled(context));
    }

    @Test
    public void allowlistModeFailsClosedWithNoKnownIdentity() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        // Without a real WifiInfo, KeepADBNetworkIdentity.current() can't know the network --
        // allowlist mode must fail closed rather than trusting it.
        assertFalse(KeepADBTrustedNetwork.isCurrentNetworkTrusted(context));
        assertEquals(KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE,
                KeepADBTrustedNetwork.getBlockReason(context));
    }

    /**
     * #492, still true under #760: an installation that never wrote a mode but does hold allowlist
     * entries was running restricted under the pre-#492 reading, and stays restricted. The decision
     * is written down explicitly, so a later change of the default cannot move it.
     */
    @Test
    public void upgradeWithExistingEntriesKeepsAllowlistModeAndPersistsIt() {
        FakeContext context = new FakeContext();
        // Simulates the pre-#492 on-disk state: entries, but no mode key and no initialized flag.
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        assertFalse(context.getSharedPreferences("keepadb_prefs", 0)
                .contains("trusted_network_mode"));

        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
        assertEquals("The migrated decision must be persisted, not recomputed on every read",
                KeepADBTrustedNetwork.MODE_ALLOWLIST,
                context.getSharedPreferences("keepadb_prefs", 0)
                        .getString("trusted_network_mode", null));

        // And it must stay put once the user empties the list again -- nothing is recomputed from
        // the entries afterwards.
        KeepADBTrustedNetwork.remove(context,
                KeepADBTrustedNetwork.getEntries(context).get(0).id);
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
    }

    /**
     * #492, the other direction: an explicit opt-out must never be re-migrated into allowlist mode
     * by an entry that gets added afterwards (adding one is possible in either mode, via the
     * per-access-point trust button or the notification's allow action).
     */
    @Test
    public void explicitAllWifiChoiceIsNeverMigratedBackToAllowlist() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        assertEquals(KeepADBTrustedNetwork.MODE_ALL_WIFI, KeepADBTrustedNetwork.getMode(context));
    }

    /**
     * #492/#760: the persisted default is written once and never recomputed. Adding an entry or
     * reading again must not change it, and an explicit switch to the legacy open policy is never
     * migrated back by anything that happens afterwards.
     */
    @Test
    public void modeMigrationIsIdempotent() {
        FakeContext context = new FakeContext();
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
        java.util.Map<String, ?> afterFirstRead =
                context.getSharedPreferences("keepadb_prefs", 0).getAll();
        assertEquals("The default is persisted together with its initialized flag", 2,
                afterFirstRead.size());

        // Reading again rewrites nothing ...
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
        assertEquals(afterFirstRead, context.getSharedPreferences("keepadb_prefs", 0).getAll());
        // ... and entries coming and going afterwards must not turn this into an upgrade.
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
        KeepADBTrustedNetwork.remove(context, KeepADBTrustedNetwork.getEntries(context).get(0).id);
        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));

        FakeContext legacy = new FakeContext();
        KeepADBTrustedNetwork.setMode(legacy, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBTrustedNetwork.addBssid(legacy, "aa:bb:cc:dd:ee:ff", "Home");
        for (int i = 0; i < 3; i++) {
            assertEquals(KeepADBTrustedNetwork.MODE_ALL_WIFI, KeepADBTrustedNetwork.getMode(legacy));
        }
    }

    /**
     * #492: the SSID allowlist matches exactly -- equal after quote stripping, with no case
     * folding, trimming, prefix or substring rule -- and only while its own opt-in is on.
     */
    @Test
    public void ssidMatchingIsExactAndGatedBehindItsOwnOptIn() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addSsid(context, "MeshHome");
        KeepADBNetworkIdentity onListedSsid =
                new KeepADBNetworkIdentity("\"MeshHome\"", "aa:bb:cc:dd:ee:01");

        assertFalse("The list must not act while its opt-in is off",
                KeepADBTrustedNetwork.isTrustedForTesting(context, onListedSsid));

        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, onListedSsid));

        for (String near : new String[] { "meshhome", "MESHHOME", " MeshHome", "MeshHome ",
                "MeshHome2", "Mesh", "" }) {
            assertFalse("Must not match near-miss SSID: '" + near + "'",
                    KeepADBTrustedNetwork.isTrustedForTesting(context,
                            new KeepADBNetworkIdentity(near, "aa:bb:cc:dd:ee:02")));
        }
    }

    /**
     * #492: the point of the SSID list is that one entry covers several access points sharing that
     * name -- measured as real on the test network, where one SSID is broadcast by two BSSIDs.
     * That widening is the trade-off, and it is what this asserts.
     */
    @Test
    public void oneSsidEntryCoversEveryAccessPointSharingThatName() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        KeepADBTrustedNetwork.addSsid(context, "MeshHome");

        for (String bssid : new String[] { "2c:91:ab:0f:13:05", "2c:91:ab:0f:13:04",
                "ff:ee:dd:cc:bb:aa" }) {
            assertTrue("Any access point broadcasting the listed name is trusted: " + bssid,
                    KeepADBTrustedNetwork.isTrustedForTesting(context,
                            new KeepADBNetworkIdentity("MeshHome", bssid)));
        }
    }

    /**
     * #492: the SSID list must never rescue an unreadable reading. This is the property that keeps
     * it from becoming an SSID-only fallback for masked readings -- a masked BSSID means a masked
     * SSID too (measured), and even a hypothetical readable-SSID/masked-BSSID reading must not be
     * matched against the list, not even right after the same SSID was matched readably (#625).
     */
    @Test
    public void ssidMatchingNeverAppliesToAMaskedOrUnknownIdentity() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        KeepADBTrustedNetwork.addSsid(context, "MeshHome");
        KeepADBNetworkIdentity readable = new KeepADBNetworkIdentity("MeshHome", "aa:bb:cc:dd:ee:05");

        for (String bssid : new String[] { KeepADBNetworkIdentity.REDACTED_BSSID,
                KeepADBNetworkIdentity.UNSET_BSSID, null, "" }) {
            assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, readable));
            assertFalse("A listed SSID must not rescue BSSID: " + bssid,
                    KeepADBTrustedNetwork.isTrustedForTesting(context,
                            new KeepADBNetworkIdentity("MeshHome", bssid)));
        }
        // The placeholder SSID must not match a listed entry either, even with a readable BSSID.
        KeepADBTrustedNetwork.addSsid(context, android.net.wifi.WifiManager.UNKNOWN_SSID);
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity(android.net.wifi.WifiManager.UNKNOWN_SSID,
                        "aa:bb:cc:dd:ee:03")));
    }

    /** #492: turning the SSID opt-in off revokes what it allowed, and removing an entry does too. */
    @Test
    public void disablingOrEmptyingTheSsidListRevokesWhatItAllowed() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        KeepADBTrustedNetwork.SsidEntry entry = KeepADBTrustedNetwork.addSsid(context, "MeshHome");
        KeepADBNetworkIdentity identity = new KeepADBNetworkIdentity("MeshHome", "aa:bb:cc:dd:ee:04");
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, identity));

        assertTrue(KeepADBTrustedNetwork.removeSsid(context, entry.id));
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context, identity));
        assertTrue(KeepADBTrustedNetwork.getSsidEntries(context).isEmpty());

        KeepADBTrustedNetwork.addSsid(context, "MeshHome");
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, identity));
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, false);
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context, identity));
    }

    /** #492: SSID entries round-trip and dedup exactly (case-sensitively), like BSSID entries. */
    @Test
    public void ssidEntriesRoundTripAndDedupExactly() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.SsidEntry first = KeepADBTrustedNetwork.addSsid(context, "MeshHome");
        assertEquals(first.id, KeepADBTrustedNetwork.addSsid(context, "MeshHome").id);
        assertEquals(1, KeepADBTrustedNetwork.getSsidEntries(context).size());
        // Two names differing only in case are two different networks.
        KeepADBTrustedNetwork.addSsid(context, "meshhome");
        assertEquals(2, KeepADBTrustedNetwork.getSsidEntries(context).size());
        assertNull(KeepADBTrustedNetwork.addSsid(context, ""));
        assertNull(KeepADBTrustedNetwork.addSsid(context, null));
        assertFalse(KeepADBTrustedNetwork.removeSsid(context, 9999));
        assertEquals(2, KeepADBTrustedNetwork.getSsidEntries(context).size());
    }

    @Test
    public void allWifiModeTrustsEveryNetworkWhenExplicitlySelected() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        assertFalse(KeepADBTrustedNetwork.isAllowlistMode(context));
        // No known network identity is available in a plain JVM test (no real WifiInfo), yet
        // MODE_ALL_WIFI must still trust the network -- this preserves pre-#245 behavior for
        // users who explicitly opt out of the allowlist default.
        assertTrue(KeepADBTrustedNetwork.isCurrentNetworkTrusted(context));
        assertEquals(KeepADBTrustedNetwork.BlockReason.NONE, KeepADBTrustedNetwork.getBlockReason(context));
    }

    @Test
    public void addCurrentNetworkFailsWithoutAKnownIdentity() {
        FakeContext context = new FakeContext();
        assertNull(KeepADBTrustedNetwork.addCurrentNetwork(context, "Home"));
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
    }

    @Test
    public void removeIsANoOpForAnUnknownId() {
        FakeContext context = new FakeContext();
        assertFalse(KeepADBTrustedNetwork.remove(context, 999));
    }

    @Test
    public void findAndRemoveCurrentNetworkFailWithoutAKnownIdentity() {
        FakeContext context = new FakeContext();
        // Same JVM-test limitation as addCurrentNetworkFailsWithoutAKnownIdentity: no real
        // WifiInfo is available, so the current network's identity is always unknown here.
        assertNull(KeepADBTrustedNetwork.findEntryForCurrentNetwork(context));
        assertNull(KeepADBTrustedNetwork.removeCurrentNetwork(context));
    }

    @Test
    public void entriesRoundTripThroughPreferences() {
        FakeContext context = new FakeContext();
        // Exercise the persistence layer directly with a fabricated id list, since a JVM unit
        // test can't produce a real WifiInfo for addCurrentNetwork() to persist through.
        context.getSharedPreferences("keepadb_prefs", 0).edit()
                .putString("trusted_network_ids", "1,2")
                .putString("trusted_network_1_label", "Home")
                .putString("trusted_network_1_bssid", "aa:bb:cc:dd:ee:ff")
                .putString("trusted_network_2_label", "Office")
                .putString("trusted_network_2_bssid", "11:22:33:44:55:66")
                .apply();

        List<KeepADBTrustedNetwork.Entry> entries = KeepADBTrustedNetwork.getEntries(context);
        assertEquals(2, entries.size());
        assertEquals("Home", entries.get(0).label);
        assertEquals("aa:bb:cc:dd:ee:ff", entries.get(0).bssid);

        assertTrue(KeepADBTrustedNetwork.remove(context, 1));
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
        assertEquals("Office", KeepADBTrustedNetwork.getEntries(context).get(0).label);
    }

    @Test
    public void addBssidAddsAnArbitraryEntryIndependentOfTheCurrentNetwork() {
        // #266: addBssid() is how the mesh "add other access points too?" flow adds further
        // BSSIDs of an already-trusted SSID, none of which is necessarily the one currently
        // connected -- so it must work without relying on KeepADBNetworkIdentity.current() at
        // all (unlike addCurrentNetwork(), which is unusable in this JVM test environment).
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.Entry entry = KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:01", "Mesh AP 2");
        assertEquals("aa:bb:cc:dd:ee:01", entry.bssid);
        assertEquals("Mesh AP 2", entry.label);
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    @Test
    public void addBssidIsANoOpForABlankBssid() {
        FakeContext context = new FakeContext();
        assertNull(KeepADBTrustedNetwork.addBssid(context, null, "label"));
        assertNull(KeepADBTrustedNetwork.addBssid(context, "  ", "label"));
        assertTrue(KeepADBTrustedNetwork.getEntries(context).isEmpty());
    }

    @Test
    public void addBssidReturnsTheExistingEntryWithoutDuplicatingIt() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.Entry first = KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:01", "First");
        KeepADBTrustedNetwork.Entry second = KeepADBTrustedNetwork.addBssid(context, "AA:BB:CC:DD:EE:01", "Second");
        assertEquals(first.id, second.id);
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    // #625: KeepADBTrustedNetwork.isTrusted() is a pure function of the identity and the
    // persisted allowlist. The former SSID continuity cache (#270/#313/#353/#354/#355/#620) was
    // removed; the tests below pin that no sequence of earlier calls or policy edits can make a
    // masked or unknown identity trusted, and that trust decisions leave no state behind.

    @Test
    public void maskedIdentityFailsClosedWithoutAnyPriorVerification() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");

        KeepADBNetworkIdentity masked =
                new KeepADBNetworkIdentity("\"Home\"", KeepADBNetworkIdentity.REDACTED_BSSID);
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context, masked));
    }

    /**
     * #625, both trust routes: neither a BSSID match nor an opt-in SSID match on a readable
     * reading may carry over to an immediately following masked reading of the same SSID.
     */
    @Test
    public void maskedIdentityFailsClosedRightAfterEitherTrustRouteMatched() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        KeepADBTrustedNetwork.addSsid(context, "Mesh");

        KeepADBNetworkIdentity viaBssid = new KeepADBNetworkIdentity("\"Home\"", "aa:bb:cc:dd:ee:ff");
        KeepADBNetworkIdentity viaSsid = new KeepADBNetworkIdentity("\"Mesh\"", "11:22:33:44:55:66");
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, viaBssid));
        assertFalse("A BSSID-verified SSID must not rescue a masked reading",
                KeepADBTrustedNetwork.isTrustedForTesting(context,
                        new KeepADBNetworkIdentity("\"Home\"", KeepADBNetworkIdentity.REDACTED_BSSID)));
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, viaSsid));
        assertFalse("An SSID-matched network must not rescue a masked reading",
                KeepADBTrustedNetwork.isTrustedForTesting(context,
                        new KeepADBNetworkIdentity("\"Mesh\"", KeepADBNetworkIdentity.REDACTED_BSSID)));
    }

    /**
     * #625: the events that used to invalidate the cache (mode switch, entry removal, SSID opt-in
     * toggle, observed disconnect) no longer carry any meaning for the trust decision -- a masked
     * reading is rejected before and after each of them, while the genuine match keeps working.
     */
    @Test
    public void maskedIdentityStaysFailClosedAcrossFormerInvalidationEvents() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        KeepADBNetworkIdentity verified = new KeepADBNetworkIdentity("\"Home\"", "aa:bb:cc:dd:ee:ff");
        KeepADBNetworkIdentity masked =
                new KeepADBNetworkIdentity("\"Home\"", KeepADBNetworkIdentity.REDACTED_BSSID);
        Runnable[] events = {
                () -> KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI),
                () -> KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST),
                () -> KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true),
                () -> KeepADBTrustedNetwork.setSsidMatchingEnabled(context, false),
                () -> KeepADBTrustedNetwork.isTrustedForTesting(context,
                        new KeepADBNetworkIdentity(null, KeepADBNetworkIdentity.UNSET_BSSID)),
                () -> KeepADBTrustedNetwork.removeSsid(context,
                        KeepADBTrustedNetwork.addSsid(context, "Other").id),
        };
        for (Runnable event : events) {
            assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, verified));
            assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context, masked));
            event.run();
            assertFalse("A masked reading must stay untrusted after a policy/connection event",
                    KeepADBTrustedNetwork.isTrustedForTesting(context, masked));
        }
    }

    @Test
    public void readableButUnlistedAccessPointSharingATrustedSsidIsNotTrusted() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");

        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity("\"Home\"", "aa:bb:cc:dd:ee:ff")));
        // Without the SSID opt-in, a same-name access point with an unlisted BSSID stays untrusted.
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity("\"Home\"", "11:22:33:44:55:66")));
    }

    @Test
    public void removingTheAllowlistEntryRevokesTrustImmediately() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.Entry entry =
                KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        KeepADBNetworkIdentity verified = new KeepADBNetworkIdentity("\"Home\"", "aa:bb:cc:dd:ee:ff");
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context, verified));

        assertTrue(KeepADBTrustedNetwork.remove(context, entry.id));
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context, verified));
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity("\"Home\"", KeepADBNetworkIdentity.REDACTED_BSSID)));
    }

    /**
     * #625: trust decisions and the UI reads built on them leave no state behind -- neither in the
     * persisted preferences (once the one-time mode migration has run) nor in anything that could
     * change a later answer. The same inputs give the same answers in any order.
     */
    @Test
    public void trustDecisionsLeaveNoStateBehind() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(context, "aa:bb:cc:dd:ee:ff", "Home");
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        KeepADBTrustedNetwork.addSsid(context, "Mesh");
        KeepADBNetworkIdentity[] identities = {
                new KeepADBNetworkIdentity("\"Home\"", "aa:bb:cc:dd:ee:ff"),
                new KeepADBNetworkIdentity("\"Mesh\"", "11:22:33:44:55:66"),
                new KeepADBNetworkIdentity("\"Home\"", KeepADBNetworkIdentity.REDACTED_BSSID),
                new KeepADBNetworkIdentity("\"Mesh\"", KeepADBNetworkIdentity.REDACTED_BSSID),
                new KeepADBNetworkIdentity("\"Home\"", "11:22:33:44:55:77"),
                new KeepADBNetworkIdentity(null, KeepADBNetworkIdentity.UNSET_BSSID),
        };
        boolean[] expected = { true, true, false, false, false, false };
        java.util.Map<String, ?> before =
                context.getSharedPreferences("keepadb_prefs", 0).getAll();

        for (int round = 0; round < 3; round++) {
            for (int i = identities.length - 1; i >= 0; i--) {
                assertEquals("Answer for identity " + i + " must not depend on call history",
                        expected[i], KeepADBTrustedNetwork.isTrustedForTesting(context, identities[i]));
            }
            // UI reads (JVM tests only ever see an unknown current identity).
            assertFalse(KeepADBTrustedNetwork.isCurrentNetworkTrusted(context));
            assertEquals(KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE,
                    KeepADBTrustedNetwork.getBlockReason(context));
            for (int i = 0; i < identities.length; i++) {
                assertEquals("Answer for identity " + i + " must not depend on call history",
                        expected[i], KeepADBTrustedNetwork.isTrustedForTesting(context, identities[i]));
            }
        }
        assertEquals("Trust decisions must not write preferences", before,
                context.getSharedPreferences("keepadb_prefs", 0).getAll());
    }

    @Test
    public void ssidsWithLeadingOrTrailingSpacesArePreservedAcrossSaveAndDerivedTrust() {
        FakeContext context = new FakeContext();
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setTrustByNameEnabled(context, true);

        KeepADBTrustedNetwork.Entry ap =
                KeepADBTrustedNetwork.addBssid(context, "aa:00:00:00:00:01", " Home ", " Home ");
        assertEquals(" Home ", ap.label);
        assertEquals(" Home ", ap.ssid());
        assertTrue("derived name trust must match exact SSID with edge spaces (#1180)",
                KeepADBTrustedNetwork.isTrustedForTesting(context,
                        new KeepADBNetworkIdentity(" Home ", "aa:00:00:00:00:02")));
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity("Home", "aa:00:00:00:00:02")));

        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        KeepADBTrustedNetwork.SsidEntry legacySsid = KeepADBTrustedNetwork.addSsid(context, "Cafe ");
        assertEquals("Cafe ", legacySsid.ssid);
        assertTrue(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity("Cafe ", "aa:00:00:00:00:03")));
        assertFalse(KeepADBTrustedNetwork.isTrustedForTesting(context,
                new KeepADBNetworkIdentity("Cafe", "aa:00:00:00:00:03")));
    }

    @Test
    public void spaceOnlyAndBssidLikeSsidsArePreserved() {
        FakeContext context = new FakeContext();
        assertEquals("   ", KeepADBTrustedNetwork.addSsid(context, "   ").ssid);

        String bssid = "aa:00:00:00:00:01";
        String ssid = " " + bssid + " ";
        KeepADBTrustedNetwork.Entry ap = KeepADBTrustedNetwork.addBssid(context, bssid, ssid, ssid);
        assertEquals(ssid, ap.label);
        assertEquals(ssid, ap.ssid());
    }

    private static final class FakeContext extends android.content.ContextWrapper {
        private final android.content.SharedPreferences preferences = new MemoryPreferences();

        FakeContext() {
            super(null);
        }

        @Override
        public android.content.Context getApplicationContext() {
            return this;
        }

        @Override
        public android.content.SharedPreferences getSharedPreferences(String name, int mode) {
            return preferences;
        }
    }

    private static final class MemoryPreferences implements android.content.SharedPreferences {
        private final java.util.Map<String, Object> values = new java.util.HashMap<>();

        @Override
        public java.util.Map<String, ?> getAll() {
            return new java.util.HashMap<>(values);
        }

        @Override
        public String getString(String key, String defValue) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : defValue;
        }

        @SuppressWarnings("unchecked")
        @Override
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) {
            Object value = values.get(key);
            return value instanceof java.util.Set ? java.util.Set.copyOf((java.util.Set<String>) value) : defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object value = values.get(key);
            return value instanceof Integer ? (Integer) value : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object value = values.get(key);
            return value instanceof Long ? (Long) value : defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object value = values.get(key);
            return value instanceof Float ? (Float) value : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object value = values.get(key);
            return value instanceof Boolean ? (Boolean) value : defValue;
        }

        @Override
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new MemoryEditor();
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {}

        private final class MemoryEditor implements Editor {
            private final java.util.Map<String, Object> updates = new java.util.HashMap<>();
            private final java.util.Set<String> removals = new java.util.HashSet<>();
            private boolean clear;

            @Override
            public Editor putString(String key, String value) {
                updates.put(key, value);
                return this;
            }

            @Override
            public Editor putStringSet(String key, java.util.Set<String> values) {
                updates.put(key, values == null ? null : java.util.Set.copyOf(values));
                return this;
            }

            @Override
            public Editor putInt(String key, int value) {
                updates.put(key, value);
                return this;
            }

            @Override
            public Editor putLong(String key, long value) {
                updates.put(key, value);
                return this;
            }

            @Override
            public Editor putFloat(String key, float value) {
                updates.put(key, value);
                return this;
            }

            @Override
            public Editor putBoolean(String key, boolean value) {
                updates.put(key, value);
                return this;
            }

            @Override
            public Editor remove(String key) {
                removals.add(key);
                return this;
            }

            @Override
            public Editor clear() {
                clear = true;
                return this;
            }

            @Override
            public boolean commit() {
                apply();
                return true;
            }

            @Override
            public void apply() {
                if (clear) values.clear();
                for (String k : removals) values.remove(k);
                values.putAll(updates);
            }
        }
    }
}
