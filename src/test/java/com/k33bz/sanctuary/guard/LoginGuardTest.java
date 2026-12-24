package com.k33bz.sanctuary.guard;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-logic checks for the login guard — no Minecraft, no network. Proves the CIDR matcher and the
 * protected-name decision, including the traps that would make IP protection a false sense of
 * security (v4-in-v6, off-by-one prefix boundaries).
 */
class LoginGuardTest {

    private static InetAddress ip(String s) throws Exception {
        return InetAddress.getByName(s);
    }

    // ---- CIDR containment --------------------------------------------------

    @Test
    void lanBlockContainsItsHosts() throws Exception {
        assertTrue(Cidr.contains("192.168.11.0/24", ip("192.168.11.183")), "the bot host is in the LAN");
        assertTrue(Cidr.contains("192.168.11.0/24", ip("192.168.11.120")), "gmc101 is in the LAN");
        assertTrue(Cidr.contains("192.168.11.0/24", ip("192.168.11.1")));
        assertTrue(Cidr.contains("192.168.11.0/24", ip("192.168.11.255")));
    }

    @Test
    void cidrExcludesNeighbours() throws Exception {
        assertFalse(Cidr.contains("192.168.11.0/24", ip("192.168.12.183")), "adjacent /24 is out");
        assertFalse(Cidr.contains("192.168.11.0/24", ip("192.168.10.255")), "one below the block is out");
        assertFalse(Cidr.contains("192.168.11.0/24", ip("10.0.0.5")));
    }

    @Test
    void prefixBoundariesAreExact() throws Exception {
        assertTrue(Cidr.contains("192.168.0.0/23", ip("192.168.1.5")), "/23 spans .0 and .1");
        assertFalse(Cidr.contains("192.168.0.0/23", ip("192.168.2.5")), "/23 stops before .2");
        assertTrue(Cidr.contains("203.0.113.64/26", ip("203.0.113.100")));
        assertFalse(Cidr.contains("203.0.113.64/26", ip("203.0.113.130")), "past the /26 boundary");
    }

    @Test
    void loopbackAndHostMatch() throws Exception {
        assertTrue(Cidr.contains("127.0.0.0/8", ip("127.0.0.1")));
        assertTrue(Cidr.contains("::1/128", ip("::1")));
        assertTrue(Cidr.contains("192.168.11.183", ip("192.168.11.183")), "bare address = exact host");
        assertFalse(Cidr.contains("192.168.11.183", ip("192.168.11.184")));
    }

    @Test
    void v4IsNeverInsideV6AndViceVersa() throws Exception {
        assertFalse(Cidr.contains("::/0", ip("192.168.11.183")), "a v6 catch-all must not swallow v4");
        assertFalse(Cidr.contains("0.0.0.0/0", ip("::1")), "a v4 catch-all must not swallow v6");
    }

    @Test
    void garbageCidrFailsClosed() throws Exception {
        assertFalse(Cidr.contains("not-a-cidr", ip("192.168.11.183")));
        assertFalse(Cidr.contains("192.168.11.0/99", ip("192.168.11.183")), "prefix out of range");
        assertFalse(Cidr.contains("", ip("192.168.11.183")));
    }

    // ---- protected-name + address decision ---------------------------------

    /** A file as 0.8.17 and older wrote it on gmc101: its names and its LAN, spelled out. */
    private static final String GMC101 = "{\"enabled\": true, \"protectedNames\": [\"k33bz\", \"Doc\", \"Grumpy\"],"
            + " \"allowedCidrs\": [\"127.0.0.0/8\", \"::1/128\", \"192.168.11.0/24\"]}";

    /** The defaults used to be gmc101's list, so real accounts were refused on everyone else's server. */
    @Test
    void nothingIsReservedByDefault() throws Exception {
        LoginGuardConfig c = new LoginGuardConfig();
        assertEquals(List.of(), c.protectedNames);
        assertEquals(List.of("127.0.0.0/8", "::1/128"), c.allowedCidrs);
        assertFalse(c.isAllowedAddress(ip("192.168.11.183")), "no private network is trusted unasked");
        assertTrue(c.isAllowedAddress(ip("127.0.0.1")));
        assertEquals(List.of(), LoginGuardConfig.parse("{\"protectedNames\": null}").protectedNames);
    }

    @Test
    void protectedNameIsCaseInsensitive() {
        LoginGuardConfig c = LoginGuardConfig.parse(GMC101);
        assertTrue(c.isProtected("k33bz"));
        assertTrue(c.isProtected("K33BZ"), "case must not be a bypass");
        assertTrue(c.isProtected("Doc"), "bot names are protected too");
        assertFalse(c.isProtected("randomPlaytester"), "the open playtest is untouched");
        assertFalse(c.isProtected(null));
    }

    @Test
    void reservedNameOnlyFromAllowedNetworks() throws Exception {
        LoginGuardConfig c = LoginGuardConfig.parse(GMC101);
        // The real bot host and the owner's LAN clear the guard.
        assertTrue(c.isAllowedAddress(ip("192.168.11.183")));
        assertTrue(c.isAllowedAddress(ip("127.0.0.1")));
        // An outside address does NOT — this is the hijack that would otherwise steal the inventory.
        assertFalse(c.isAllowedAddress(ip("203.0.113.7")), "a WAN attacker on a reserved name is refused");
        assertFalse(c.isAllowedAddress(ip("192.168.12.50")), "a different VLAN is not implicitly trusted");
    }

    @Test
    void dockerBridgeIsNotImplicitlyTrusted() throws Exception {
        // Guard against the subtle hole: if a WAN connection were ever SNAT'd to a docker gateway,
        // the default allowlist must NOT contain that range.
        LoginGuardConfig c = new LoginGuardConfig();
        assertFalse(c.isAllowedAddress(ip("172.20.0.1")), "docker bridge must never be a default-trusted source");
        assertFalse(c.isAllowedAddress(ip("172.17.0.1")));
    }

    // ---- unsafe names ------------------------------------------------------

    @Test
    void selectorNamesAreRefusedByDefault() {
        LoginGuardConfig c = new LoginGuardConfig();
        for (String bad : new String[]{"@a", "@e", "@p", "@r", "@a[x=1]", "", "a b", ".Steve", "x-y", "a=b", "abcdefghijklmnopq"}) {
            assertFalse(c.isAcceptableName(bad), bad);
        }
        for (String ok : new String[]{"k33bz", "wheat1", "bf_1", "A", "abcdefghijklmnop"}) {
            assertTrue(c.isAcceptableName(ok), ok);
        }
        c.rejectUnsafeNames = false;
        assertTrue(c.isAcceptableName("@a"), "the switch turns the check off");
    }

    @Test
    void bedrockPrefixCanBeAllowed() {
        LoginGuardConfig c = new LoginGuardConfig();
        c.allowedNamePrefixes.add(".");
        assertTrue(c.isAcceptableName(".Steve"));
        assertFalse(c.isAcceptableName("."));
        assertFalse(c.isAcceptableName("..Steve"));
        assertFalse(c.isAcceptableName("@a"));
        c.allowedNamePrefixes.add("@");
        assertFalse(c.isAcceptableName("@a"), "a selector prefix would reopen the hole");
    }

    // ---- the file ----------------------------------------------------------

    /** Loading must fail loudly, so get() keeps the last good config and nothing is written. */
    @Test
    void brokenFileThrowsInsteadOfBecomingDefaults() {
        assertThrows(RuntimeException.class,
                () -> LoginGuardConfig.parse("{\"protectedNames\": [\"mine\"] \"enabled\": true}"));
        assertThrows(RuntimeException.class, () -> LoginGuardConfig.parse(""));
    }

    @Test
    void fileFromBeforeTheNameCheckGetsItsDefaults() {
        LoginGuardConfig c = LoginGuardConfig.parse("{\"enabled\": true, \"protectedNames\": [\"mine\"]}");
        assertTrue(c.isProtected("mine"));
        assertTrue(c.rejectUnsafeNames);
        assertFalse(c.isAcceptableName("@a"));
        assertTrue(LoginGuardConfig.parse("{\"allowedNamePrefixes\": null}").isAcceptableName("Steve"));
    }

    /** The config a login sees right after a restart. */
    private static LoginGuardConfig afterRestart(Path f) {
        LoginGuardConfig.forget();
        return LoginGuardConfig.get(f);
    }

    /** With no names built in, a file broken before a restart would otherwise leave every name open. */
    @Test
    void namesStayProtectedWhenTheFileIsBrokenAcrossARestart(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("sanctuary_login_guard.json");
        assertNull(LoginGuardConfig.lastGood(f), "nothing to fall back to yet");
        Files.writeString(f, GMC101);
        assertTrue(afterRestart(f).isProtected("k33bz"));

        String broken = GMC101.replace("[\"k33bz\",", "[\"k33bz\"");
        Files.writeString(f, broken);
        assertThrows(RuntimeException.class, () -> LoginGuardConfig.load(f));
        LoginGuardConfig c = afterRestart(f);
        assertTrue(c.isProtected("k33bz"));
        assertFalse(c.isAllowedAddress(ip("203.0.113.7")));
        assertTrue(c.isAllowedAddress(ip("192.168.11.183")));
        assertEquals(broken, Files.readString(f), "the admin's file is not touched");

        Files.writeString(f, "{\"protectedNames\": [\"other\"]}");
        assertTrue(afterRestart(f).isProtected("other"));
        assertFalse(LoginGuardConfig.lastGood(f).isProtected("k33bz"), "the copy follows the newest good version");
    }

    /** A lost file must not turn into the empty defaults, nor those replace the copy at the next login. */
    @Test
    void namesStayProtectedWhenTheFileGoesMissing(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("sanctuary_login_guard.json");
        Files.writeString(f, GMC101);
        assertTrue(afterRestart(f).isProtected("k33bz"));

        Files.delete(f);
        assertTrue(LoginGuardConfig.get(f).isProtected("k33bz"), "while running");
        assertTrue(LoginGuardConfig.get(f).isProtected("k33bz"), "at the login after that");
        Files.delete(f);
        LoginGuardConfig c = afterRestart(f);
        assertTrue(c.isProtected("k33bz"), "after a restart");
        assertTrue(c.isAllowedAddress(ip("192.168.11.183")));
        assertTrue(LoginGuardConfig.parse(Files.readString(f)).isProtected("k33bz"), "the file is back");

        Files.delete(f);
        Path copy = dir.resolve("sanctuary_login_guard.json.last-good");
        Files.writeString(copy, "{");
        assertTrue(LoginGuardConfig.get(f).isProtected("k33bz"), "an unreadable copy is not 'no copy'");
        assertEquals("{", Files.readString(copy));

        Files.delete(copy);
        assertFalse(LoginGuardConfig.get(f).isProtected("k33bz"), "deleting both is how to reset it");
    }

    @Test
    void deletingBothRightAfterARestoreResetsToo(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("sanctuary_login_guard.json");
        Files.writeString(f, GMC101);
        afterRestart(f);
        Files.delete(f);
        assertTrue(LoginGuardConfig.get(f).isProtected("k33bz"), "restored");
        Files.delete(f);
        Files.delete(dir.resolve("sanctuary_login_guard.json.last-good"));
        assertFalse(LoginGuardConfig.get(f).isProtected("k33bz"));
    }

    @Test
    void withoutFileAndCopyTheDefaultsAreWritten(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("sanctuary_login_guard.json");
        assertEquals(List.of(), afterRestart(f).protectedNames);
        assertEquals(List.of(), afterRestart(f).protectedNames);
        assertTrue(Files.readString(f).contains("protectedNames"));
    }
}
