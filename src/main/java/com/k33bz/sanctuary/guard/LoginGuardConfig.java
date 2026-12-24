package com.k33bz.sanctuary.guard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import com.k33bz.sanctuary.Sanctuary;
import com.k33bz.sanctuary.StoreIO;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reserved-name / allowed-IP guard config, written to {@code config/sanctuary_login_guard.json}.
 *
 * <p>gmc101 runs {@code online-mode=false} for the native bot fleet, so a player's identity is
 * just its name — anyone joining as {@code k33bz} would derive k33bz's offline UUID and be handed
 * k33bz's inventory (and kick the real session). This guard refuses a <b>protected name</b> unless
 * the connection's source IP falls inside an <b>allowed CIDR</b>. Unprotected names are untouched,
 * so the open playtest is unaffected.
 *
 * <p>Hot-reloaded: the file's mtime is checked on each login, so ops can add an IP or a name
 * without a server restart. A cheap read — logins are rare and the file is tiny.
 */
public final class LoginGuardConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static volatile LoginGuardConfig cached;
    private static volatile long cachedMtime = -1L;
    /** The broken version of the file already reported, so each login does not log it again. */
    private static volatile long reportedMtime = -1L;

    private static final Pattern PLAIN_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /** Resolved lazily so class-load never touches the Fabric loader (keeps the logic unit-testable). */
    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("sanctuary_login_guard.json");
    }

    // ---- serialized fields -------------------------------------------------

    /** Master switch. */
    public boolean enabled = true;

    /**
     * Names that may only join from an allowed CIDR (case-insensitive). Empty by default: which names
     * need it differs per server (staff and bots of an offline-mode one). Until 0.8.17 this was
     * seeded with gmc101's own list, which reserved those names on every server that ran the mod.
     * The real fix is {@code online-mode=true} with paid accounts.
     */
    public List<String> protectedNames = new ArrayList<>();

    /**
     * Source networks a protected name may connect from. Default: loopback only. Add the LAN, VPN
     * subnet or WAN address your staff and bots come from, as the server log shows it.
     * <b>Never add a docker bridge range</b> — that would let a mangled-source WAN attempt through.
     */
    public List<String> allowedCidrs = defaultAllowedCidrs();

    /**
     * Refuse names that are not 1-16 letters, digits or underscores. Offline mode lets a modified
     * client join as {@code @a}, which every command that names the player would read as "everyone".
     */
    public boolean rejectUnsafeNames = true;

    /**
     * Prefixes allowed in front of such a name, for {@code rejectUnsafeNames}. A server with Bedrock
     * players through Floodgate needs its username prefix here, usually {@code "."}. One with an
     * {@code @} in it is ignored.
     */
    public List<String> allowedNamePrefixes = new ArrayList<>();

    /** Shown to a rejected connection. */
    public String kickMessage = "That name is reserved. Connect from an authorized network.";

    // ---- defaults ----------------------------------------------------------

    private static List<String> defaultAllowedCidrs() {
        List<String> l = new ArrayList<>();
        l.add("127.0.0.0/8");   // loopback (v4)
        l.add("::1/128");       // loopback (v6)
        return l;
    }

    // ---- load / hot-reload -------------------------------------------------

    /**
     * Current config, reloaded from disk when the file changed. Never returns null. Also called once at
     * server start, so a broken file is reported, and a good one copied, before anyone can log in.
     */
    public static LoginGuardConfig get() {
        return get(configFile());
    }

    static LoginGuardConfig get(Path file) {
        long mtime = -1L;
        try {
            mtime = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0L;
            LoginGuardConfig c = cached;
            if (c != null && mtime == cachedMtime) {
                return c;
            }
            c = load(file);
            cached = c;
            // A file load() has just written is read once more, so deleting it again right away counts.
            cachedMtime = mtime == 0L && Files.exists(file) ? -1L : mtime;
            return c;
        } catch (Exception e) {
            // On any error, fall back to the last good config so a bad edit neither locks the server out
            // nor drops the protection: the one in memory, after a restart its copy on disk. The file is
            // left as it is and read again at the next login.
            LoginGuardConfig c = cached != null ? cached : lastGood(file);
            if (reportedMtime != mtime || mtime == -1L) {
                reportedMtime = mtime;
                Sanctuary.LOGGER.error("login-guard: {} could not be read; using {} until it is fixed", file,
                        c != null ? "the last good settings" : "the DEFAULTS, which reserve NO names", e);
            }
            return c != null ? c : new LoginGuardConfig();
        }
    }

    /** What a restart does to the state in memory; for tests. */
    static void forget() {
        cached = null;
        cachedMtime = -1L;
        reportedMtime = -1L;
    }

    /**
     * Throws when there is a file that cannot be read. Every version that could be read is copied to
     * {@link #copyOf}. A missing file is written again from that copy, so losing it does not silently
     * open the reserved names; only when there is no copy either does it get the defaults.
     */
    static LoginGuardConfig load(Path file) throws IOException {
        if (!Files.notExists(file)) { // not the same as exists(): both are false when nobody can tell
            String json = Files.readString(file);
            LoginGuardConfig c = parse(json);
            write(copyOf(file), json);
            Sanctuary.LOGGER.info("login-guard: {} reserved name(s), {} allowed network(s)",
                    c.protectedNames.size(), c.allowedCidrs.size());
            return c;
        }
        LoginGuardConfig c = lastGood(file);
        if (c != null) {
            Sanctuary.LOGGER.warn("login-guard: {} was missing and is restored from {}; delete both to reset it",
                    file, copyOf(file).getFileName());
        } else if (Files.notExists(copyOf(file))) {
            c = new LoginGuardConfig();
        } else {
            throw new IOException(file + " is missing and its copy cannot be read");
        }
        write(file, GSON.toJson(c));
        return c;
    }

    /** The newest version of the file that could be read, or null when there is none. */
    static LoginGuardConfig lastGood(Path file) {
        try {
            return parse(Files.readString(copyOf(file)));
        } catch (Exception e) {
            return null;
        }
    }

    private static Path copyOf(Path file) {
        return file.resolveSibling(file.getFileName() + ".last-good");
    }

    /** Throws on broken or empty JSON. */
    static LoginGuardConfig parse(String json) {
        LoginGuardConfig c = GSON.fromJson(json, LoginGuardConfig.class);
        if (c == null) throw new com.google.gson.JsonSyntaxException("the file is empty");
        if (c.protectedNames == null) c.protectedNames = new ArrayList<>();
        if (c.allowedCidrs == null) c.allowedCidrs = defaultAllowedCidrs();
        if (c.allowedNamePrefixes == null) c.allowedNamePrefixes = new ArrayList<>();
        if (c.kickMessage == null) c.kickMessage = new LoginGuardConfig().kickMessage;
        return c;
    }

    private static void write(Path file, String json) {
        try {
            StoreIO.writeAtomic(file, json);
        } catch (IOException e) {
            // Best effort: the settings that were read still apply, but a restart may not find them.
            Sanctuary.LOGGER.warn("login-guard: {} could not be written: {}", file, e.toString());
        }
    }

    // ---- decision ----------------------------------------------------------

    /** False for a name to refuse outright: see {@link #rejectUnsafeNames}. */
    public boolean isAcceptableName(String name) {
        if (!rejectUnsafeNames) return true;
        if (name == null) return false;
        if (PLAIN_NAME.matcher(name).matches()) return true;
        for (String p : allowedNamePrefixes) {
            if (p != null && !p.contains("@") && name.startsWith(p)
                    && PLAIN_NAME.matcher(name.substring(p.length())).matches()) return true;
        }
        return false;
    }

    /** True if {@code name} is on the protected list (case-insensitive). */
    public boolean isProtected(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        for (String p : protectedNames) {
            if (p != null && p.toLowerCase(Locale.ROOT).equals(n)) return true;
        }
        return false;
    }

    /** True if {@code addr} falls inside any allowed CIDR. */
    public boolean isAllowedAddress(InetAddress addr) {
        if (addr == null) return false;
        for (String cidr : allowedCidrs) {
            if (Cidr.contains(cidr, addr)) return true;
        }
        return false;
    }
}
