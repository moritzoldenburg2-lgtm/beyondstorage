package de.mts.beyondstorage.neoforge.hsm;

import de.mts.beyondstorage.core.rack.ServerIdentity;
import de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.ServerNodeView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure FML-free search, sort, quick-select, and Shift+Click range selection logic for the
 * TrueNAS-style {@code 5 TREE} storage pool &amp; bulk manager.
 */
public final class HsmTreeFilterAndSort {
    private HsmTreeFilterAndSort() {
    }

    public enum SortMode {
        NAME("NAME"),
        MEDIA("MEDIA"),
        TIER("TIER"),
        FILL_PCT("FILL%"),
        FORM("FORM"),
        RACK("RACK");

        private final String label;

        SortMode(String label) {
            this.label = label;
        }

        public String label() {
            return this.label;
        }

        public SortMode next() {
            SortMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum QuickSelect {
        ALL,
        NONE,
        NVME,
        SSD,
        HDD
    }

    public static String displayNameOf(ServerNodeView s) {
        if (s == null) {
            return "Server";
        }
        if (!s.customName().isBlank()) {
            return s.customName();
        }
        if (!s.label().isBlank()) {
            return s.label();
        }
        return "Server " + Math.max(1, s.heightU()) + "U";
    }

    public static String shortIdOf(ServerNodeView s) {
        if (s == null) {
            return "S-00";
        }
        if (!s.shortId().isBlank()) {
            return s.shortId();
        }
        return ServerIdentity.formatShortServerId(s.rackId(), s.baseU(), s.serverModuleId());
    }

    public static String locationTagOf(ServerNodeView s) {
        return "[" + Math.max(1, s.heightU()) + "U | " + shortIdOf(s) + "]";
    }

    public static String mediaBadgeOf(ServerNodeView s) {
        if (s == null) {
            return "0x DRV";
        }
        if (!s.mediaSummary().isBlank()) {
            return s.mediaSummary();
        }
        return s.driveCount() + "x DRV";
    }

    public static String roleBadgeOf(ServerNodeView s) {
        if (s == null) {
            return "AUTO";
        }
        if (!s.manualOverride()) {
            return "AUTO";
        }
        StorageLayerRole role = StorageLayerRole.fromCode(s.roleCode());
        if (role == null) {
            return "AUTO";
        }
        return switch (role) {
            case HOT_CACHE -> "HOT";
            case WARM_ACTIVE -> "WARM";
            case COLD_BULK -> "COLD";
        };
    }

    public static int fillPercentOf(ServerNodeView s) {
        if (s == null || s.capacity() <= 0L) {
            return 0;
        }
        return (int) Math.clamp(Math.round(((double) s.used() * 100.0) / (double) s.capacity()), 0L, 100L);
    }

    public static boolean matchesQuery(ServerNodeView s, String rawQuery) {
        if (s == null) {
            return false;
        }
        if (rawQuery == null || rawQuery.isBlank()) {
            return true;
        }
        String q = rawQuery.trim().toLowerCase(Locale.ROOT);
        if (displayNameOf(s).toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.customName().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (shortIdOf(s).toLowerCase(Locale.ROOT).contains(q)) return true;
        if ((s.heightU() + "u").contains(q)) return true;
        if (mediaBadgeOf(s).toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.mediaDetail().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (roleBadgeOf(s).toLowerCase(Locale.ROOT).contains(q)) return true;
        return ("r" + s.rackId()).contains(q) || ("u" + s.baseU()).contains(q);
    }

    public static List<ServerNodeView> filterAndSort(
            List<ServerNodeView> nodes,
            String rawQuery,
            SortMode sortMode,
            boolean ascending
    ) {
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        List<ServerNodeView> result = new ArrayList<>(nodes.size());
        for (ServerNodeView node : nodes) {
            if (matchesQuery(node, rawQuery)) {
                result.add(node);
            }
        }
        SortMode mode = (sortMode == null) ? SortMode.NAME : sortMode;
        Comparator<ServerNodeView> cmp = switch (mode) {
            case NAME -> Comparator.comparing(
                    (ServerNodeView s) -> displayNameOf(s).toLowerCase(Locale.ROOT),
                    String::compareTo
            );
            case MEDIA -> Comparator.comparingInt(HsmTreeFilterAndSort::mediaSortRank)
                    .thenComparing(s -> mediaBadgeOf(s).toLowerCase(Locale.ROOT));
            case TIER -> Comparator.comparingInt((ServerNodeView s) -> s.roleCode() & 0xFF);
            case FILL_PCT -> Comparator.comparingDouble((ServerNodeView s) ->
                    s.capacity() > 0L ? ((double) s.used() / (double) s.capacity()) : 0.0);
            case FORM -> Comparator.comparingInt(ServerNodeView::heightU);
            case RACK -> Comparator.comparingLong(ServerNodeView::rackId)
                    .thenComparingInt(ServerNodeView::baseU);
        };
        if (!ascending) {
            cmp = cmp.reversed();
        }
        cmp = cmp.thenComparingLong(ServerNodeView::serverModuleId);
        result.sort(cmp);
        return result;
    }

    public static Set<Long> applyQuickSelect(List<ServerNodeView> visibleNodes, QuickSelect mode) {
        Set<Long> out = new LinkedHashSet<>();
        if (visibleNodes == null || visibleNodes.isEmpty() || mode == null || mode == QuickSelect.NONE) {
            return out;
        }
        for (ServerNodeView s : visibleNodes) {
            boolean match = switch (mode) {
                case ALL -> true;
                case NVME -> s.mediaCode() == DriveMediaSummary.MEDIA_NVME;
                case SSD -> DriveMediaSummary.isSsdMedia(s.mediaCode());
                case HDD -> s.mediaCode() == DriveMediaSummary.MEDIA_HDD;
                case NONE -> false;
            };
            if (match && s.serverModuleId() > 0L) {
                out.add(s.serverModuleId());
            }
        }
        return out;
    }

    public static Set<Long> applyRangeSelect(
            List<ServerNodeView> orderedVisible,
            Set<Long> currentSelection,
            long anchorServerId,
            long clickedServerId
    ) {
        Set<Long> out = new LinkedHashSet<>();
        if (currentSelection != null) {
            out.addAll(currentSelection);
        }
        if (orderedVisible == null || orderedVisible.isEmpty()) {
            if (clickedServerId > 0L) {
                out.add(clickedServerId);
            }
            return out;
        }
        int anchorIdx = -1;
        int clickedIdx = -1;
        for (int i = 0; i < orderedVisible.size(); i++) {
            long id = orderedVisible.get(i).serverModuleId();
            if (id == anchorServerId) anchorIdx = i;
            if (id == clickedServerId) clickedIdx = i;
        }
        if (anchorIdx < 0 || clickedIdx < 0) {
            if (clickedServerId > 0L) {
                out.add(clickedServerId);
            }
            return out;
        }
        int lo = Math.min(anchorIdx, clickedIdx);
        int hi = Math.max(anchorIdx, clickedIdx);
        for (int i = lo; i <= hi; i++) {
            long id = orderedVisible.get(i).serverModuleId();
            if (id > 0L) {
                out.add(id);
            }
        }
        return out;
    }

    private static int mediaSortRank(ServerNodeView s) {
        return switch (s.mediaCode()) {
            case DriveMediaSummary.MEDIA_NVME -> 0;
            case DriveMediaSummary.MEDIA_SAS -> 1;
            case DriveMediaSummary.MEDIA_SATA -> 2;
            case DriveMediaSummary.MEDIA_MIXED -> 3;
            case DriveMediaSummary.MEDIA_HDD -> 4;
            default -> 5;
        };
    }
}
