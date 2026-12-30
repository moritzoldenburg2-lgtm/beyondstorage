package de.mts.beyondstorage.neoforge.client.ui.desktop;

/**
 * Top-level desktop applications hosted inside the BeyondOS unified window frame.
 */
public enum DesktopAppId {
    STORAGE("STORAGE", "STG", "Inventory & Crafting"),
    VOLUMES("VOLUMES", "VOL", "Storage Pools & HSM"),
    NETWORK("NETWORK", "NET", "Topology & Patching"),
    ROUTING("ROUTING", "RTR", "VLAN, Subnets & ACL"),
    WIRELESS("WIRELESS", "WIFI", "APs & SSID Bridging"),
    COMPUTE("COMPUTE", "CMP", "Jobs & Compute"),
    TELEMETRY("TELEMETRY", "TEL", "Diagnostics & Trace");

    public static final DesktopAppId[] VALUES = values();

    private final String sidebarLabel;
    private final String compactLabel;
    private final String subtitle;

    DesktopAppId(String sidebarLabel, String compactLabel, String subtitle) {
        this.sidebarLabel = sidebarLabel;
        this.compactLabel = compactLabel;
        this.subtitle = subtitle;
    }

    public String sidebarLabel() {
        return this.sidebarLabel;
    }

    public String compactLabel() {
        return this.compactLabel;
    }

    public String label(boolean compact) {
        return compact ? this.compactLabel : this.sidebarLabel;
    }

    public String subtitle() {
        return this.subtitle;
    }

    public static int count() {
        return VALUES.length;
    }

    public static DesktopAppId fromOrdinal(int ordinal) {
        if (ordinal < 0 || ordinal >= VALUES.length) {
            return STORAGE;
        }
        return VALUES[ordinal];
    }
}
