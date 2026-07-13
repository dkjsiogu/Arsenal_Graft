package com.arsenalgraft.client.gui;

/**
 * Gates the developer-only Rift ritual console tab behind a system property, so normal players see
 * only the modification-management tabs. Signal diagnostics remain a player-facing feature unlocked
 * by the Variable Neural Stack modification.
 *
 * <p>Enabled by {@code -Darsenalgraft.riftTerminal=true} or by any of the auto-shot flags, so the
 * headless validation runs — which drive the Rift console and read diagnostics — keep working
 * unchanged.</p>
 */
public final class ArsenalTerminalDebug {

    private static final boolean ENABLED =
            Boolean.getBoolean("arsenalgraft.riftTerminal")
                    || Boolean.getBoolean("arsenalgraft.riftAutoShot")
                    || Boolean.getBoolean("arsenalgraft.mechanicalCoreVisualShot")
                    || Boolean.getBoolean("arsenalgraft.magicCoreVisualShot")
                    || Boolean.getBoolean("arsenalgraft.voidAspectAutoShot");

    private ArsenalTerminalDebug() {
    }

    /** True when the developer Rift console tab should show. */
    public static boolean showDeveloperSurfaces() {
        return ENABLED;
    }
}
