package de.mts.beyondstorage.core.storage.hsm;

import java.util.Locale;

/**
 * Pure drive-media classification and compact UI summary builder for TrueNAS-style server rows.
 */
public final class DriveMediaSummary {
    public static final byte MEDIA_NONE = 0;
    public static final byte MEDIA_NVME = 1;
    public static final byte MEDIA_SAS = 2;
    public static final byte MEDIA_SATA = 3;
    public static final byte MEDIA_HDD = 4;
    public static final byte MEDIA_MIXED = 5;

    private DriveMediaSummary() {
    }

    public record Summary(byte mediaCode, int totalDrives, String badgeText, String detailText) {
    }

    public static Summary summarize(int nvmeCount, int sasCount, int sataCount, int hddCount) {
        int nvme = Math.max(0, nvmeCount);
        int sas = Math.max(0, sasCount);
        int sata = Math.max(0, sataCount);
        int hdd = Math.max(0, hddCount);
        int total = nvme + sas + sata + hdd;
        if (total == 0) {
            return new Summary(MEDIA_NONE, 0, "0x DRV", "No drives");
        }

        int distinct = 0;
        if (nvme > 0) distinct++;
        if (sas > 0) distinct++;
        if (sata > 0) distinct++;
        if (hdd > 0) distinct++;

        if (distinct == 1) {
            if (nvme > 0) {
                String txt = nvme + "x NVMe";
                return new Summary(MEDIA_NVME, total, txt, txt);
            }
            if (sas > 0) {
                String txt = sas + "x SAS";
                return new Summary(MEDIA_SAS, total, txt, txt);
            }
            if (sata > 0) {
                String txt = sata + "x SATA";
                return new Summary(MEDIA_SATA, total, txt, txt);
            }
            String txt = hdd + "x HDD";
            return new Summary(MEDIA_HDD, total, txt, txt);
        }

        StringBuilder detail = new StringBuilder(40);
        if (nvme > 0) appendPart(detail, nvme, "NVMe");
        if (sas > 0) appendPart(detail, sas, "SAS");
        if (sata > 0) appendPart(detail, sata, "SATA");
        if (hdd > 0) appendPart(detail, hdd, "HDD");
        return new Summary(MEDIA_MIXED, total, "MIXED", detail.toString());
    }

    private static void appendPart(StringBuilder sb, int count, String label) {
        if (!sb.isEmpty()) {
            sb.append(" + ");
        }
        sb.append(count).append("x ").append(label);
    }

    public static byte classifyDriveKey(String itemPath, String formFactor, String storageInterface) {
        String path = (itemPath == null) ? "" : itemPath.toLowerCase(Locale.ROOT);
        String ff = (formFactor == null) ? "" : formFactor.toLowerCase(Locale.ROOT);
        String iface = (storageInterface == null) ? "" : storageInterface.toLowerCase(Locale.ROOT);

        if (ff.contains("nvme") || iface.contains("nvme") || path.contains("nvme")) {
            return MEDIA_NVME;
        }
        if ("sas".equals(iface) || path.contains("sas_ssd") || path.contains("_sas_")) {
            return MEDIA_SAS;
        }
        if (path.contains("sata_ssd") || ("sff".equals(ff) && "sata".equals(iface))) {
            return MEDIA_SATA;
        }
        if (path.contains("hdd") || "lff".equals(ff)) {
            return MEDIA_HDD;
        }
        if ("sata".equals(iface)) {
            return MEDIA_SATA;
        }
        return MEDIA_HDD;
    }

    public static boolean isSsdMedia(byte mediaCode) {
        return mediaCode == MEDIA_SAS || mediaCode == MEDIA_SATA;
    }
}
