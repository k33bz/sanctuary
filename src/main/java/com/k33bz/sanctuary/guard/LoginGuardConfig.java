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
     * Names that may only join from an allowed CIDR (case-insensitive). Seeded with the owner and
     * the current bot roster; keep it in sync when bots are renamed (or have the botfarm supervisor
     * write this list — a later phase). The real fix is {@code online-mode=true} with paid accounts.
     */
    public List<String> protectedNames = defaultProtectedNames();

    /**
     * Source networks a protected name may connect from. Defaults: loopback + the LAN the bots and
     * servers live on ({@code 192.168.11.0/24}, verified as the real source IP the server logs — no
     * docker-gateway rewriting). Add your WireGuard subnet / WAN address for remote owner access.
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

    private static List<String> defaultProtectedNames() {
        List<String> l = new ArrayList<>();
        l.add("k33bz");
        // Current bot roster (2026-07-23). Renames must be mirrored here.
        for (String bot : new String[]{"Doc", "Grumpy", "Lunk", "wheat1", "Sugar", "Sawyer", "Forge", "Stew"}) {
            l.add(bot);
        }
        return l;
    }

    private static List<String> defaultAllowedCidrs() {
        List<String> l = new ArrayList<>();
        l.add("127.0.0.0/8");   // loopback (v4)
        l.add("::1/128");       // loopback (v6)
        l.add("192.168.11.0/24"); // the LAN: bots (.183), gmc101 (.120), owner LAN machines
        return l;
    }

    // ---- load / hot-reload -------------------------------------------------

    /** Current config, reloaded from disk when the file changed. Never returns null. */
    public static LoginGuardConfig get() {
        long mtime = -1L;
        try {
            mtime = Files.exists(configFile()) ? Files.getLastModifiedTime(configFile()).toMillis() : 0L;
            LoginGuardConfig c = cached;
            if (c != null && mtime == cachedMtime) {
                return c;
            }
            c = load();
            cached = c;
            cachedMtime = mtime;
            return c;
        } catch (Exception e) {
            // On any error, fall back to the last good config (or the defaults) so a bad edit never
            // locks the server out — the guard is protection, not a foot-gun. The file is left as it
            // is and read again at the next login.
            LoginGuardConfig c = cached;
            if (reportedMtime != mtime || mtime == -1L) {
                reportedMtime = mtime;
                Sanctuary.LOGGER.error("login-guard: {} could not be read; using {} until it is fixed", configFile(),
                        c != null ? "the last good settings" : "the DEFAULT protected names and networks", e);
            }
            return c != null ? c : new LoginGuardConfig();
        }
    }

    /** Writes the defaults only when there is no file; throws when there is one that cannot be read. */
    private static LoginGuardConfig load() throws IOException {
        if (Files.exists(configFile())) {
            return parse(Files.readString(configFile()));
        }
        LoginGuardConfig c = new LoginGuardConfig();
        c.save();
        return c;
    }

    /** Throws on broken or empty JSON. */
    static LoginGuardConfig parse(String json) {
        LoginGuardConfig c = GSON.fromJson(json, LoginGuardConfig.class);
        if (c == null) throw new com.google.gson.JsonSyntaxException("the file is empty");
        if (c.protectedNames == null) c.protectedNames = defaultProtectedNames();
        if (c.allowedCidrs == null) c.allowedCidrs = defaultAllowedCidrs();
        if (c.allowedNamePrefixes == null) c.allowedNamePrefixes = new ArrayList<>();
        if (c.kickMessage == null) c.kickMessage = new LoginGuardConfig().kickMessage;
        return c;
    }

    private void save() {
        try {
            StoreIO.writeAtomic(configFile(), GSON.toJson(this));
        } catch (IOException ignored) {
            // best-effort; a read-only config dir just means no seed file, defaults still apply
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
