package de.mts.beyondstorage.core;

/**
 * Pure Java bootstrap marker for the Beyond Storage core module.
 *
 * <p>This module must remain completely isolated from Minecraft, NeoForge, Mojang, and FML APIs.
 */
public final class BeyondStorageCore {
    public static final String MOD_ID = "beyondstorage";
    public static final String MOD_NAME = "Beyond Storage";

    private BeyondStorageCore() {
    }

    public static String banner() {
        return MOD_NAME + " (" + MOD_ID + ") core initialized";
    }
}
