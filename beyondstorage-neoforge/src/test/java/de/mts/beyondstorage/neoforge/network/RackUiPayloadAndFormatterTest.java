package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification for {@link UiNumberFormatter}, {@link RackTelemetryPayload},
 * and {@link RackActionPayload} StreamCodec roundtrips and compact wire size.
 */
class RackUiPayloadAndFormatterTest {

    @Test
    void numberFormatterCoversCompactFluidsFeRamAndDurationFormats() {
        // Compact integer suffixes
        assertEquals("0", UiNumberFormatter.formatCompact(0L));
        assertEquals("512", UiNumberFormatter.formatCompact(512L));
        assertEquals("14.2K", UiNumberFormatter.formatCompact(14_200L));
        assertEquals("1.0M", UiNumberFormatter.formatCompact(999_960L));
        assertEquals("4.8M", UiNumberFormatter.formatCompact(4_800_000L));
        assertEquals("16.0B", UiNumberFormatter.formatCompact(16_000_000_000L));
        assertEquals("-2.5K", UiNumberFormatter.formatCompact(-2_500L));

        // Fluid mB -> B
        assertEquals("250 mB", UiNumberFormatter.formatBucketsFromMb(250L));
        assertEquals("16.0 B", UiNumberFormatter.formatBucketsFromMb(16_000L));
        assertEquals("4.1K B", UiNumberFormatter.formatBucketsFromMb(4_096_000L));

        // Energy & UPS pairs
        assertEquals("500 FE", UiNumberFormatter.formatFe(500L));
        assertEquals("12.5 kFE", UiNumberFormatter.formatFe(12_500L));
        assertEquals("5.0 MFE", UiNumberFormatter.formatFe(5_000_000L));
        assertEquals("5.0 / 16.0 MFE", UiNumberFormatter.formatFePair(5_000_000L, 16_000_000L));
        assertEquals("5.0/16M FE", UiNumberFormatter.formatFeShortPair(5_000_000L, 16_000_000L));

        // RAM
        assertEquals("512 MB", UiNumberFormatter.formatRamMb(512L));
        assertEquals("64GB", UiNumberFormatter.formatRamMb(65_536L));
        assertEquals("64 GB", UiNumberFormatter.formatRamMbSpaced(65_536L));

        // Durations in server ticks
        assertEquals("∞", UiNumberFormatter.formatDurationTicks(Long.MAX_VALUE));
        assertEquals("0s", UiNumberFormatter.formatDurationTicks(0L));
        assertEquals("<1s", UiNumberFormatter.formatDurationTicks(10L));
        assertEquals("45s", UiNumberFormatter.formatDurationTicks(900L));
        assertEquals("12m 30s", UiNumberFormatter.formatDurationTicks(15_000L));
        assertEquals("1h 5m", UiNumberFormatter.formatDurationTicks(78_000L));

        // Dot thousands grouping
        assertEquals("600", UiNumberFormatter.formatThousands(600L));
        assertEquals("1.200", UiNumberFormatter.formatThousands(1_200L));
        assertEquals("128.000", UiNumberFormatter.formatThousands(128_000L));
    }

    @Test
    void rackActionPayloadRoundTripsViaRegistryAndFriendlyByteBuf() {
        RackActionPayload place = new RackActionPayload(
                new BlockPos(12, 64, -34),
                RackActionPayload.ACTION_PLACE_FROM_CARRIED,
                5,
                false
        );
        RegistryFriendlyByteBuf regBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        RackActionPayload.STREAM_CODEC.encode(regBuf, place);
        RackActionPayload decodedPlace = RackActionPayload.STREAM_CODEC.decode(regBuf);
        assertEquals(place, decodedPlace);
        regBuf.release();

        RackActionPayload extract = new RackActionPayload(
                new BlockPos(-100, -32, 250),
                RackActionPayload.ACTION_EXTRACT_AT_U,
                15,
                true
        );
        FriendlyByteBuf friendlyBuf = new FriendlyByteBuf(Unpooled.buffer());
        RackActionPayload.encode(friendlyBuf, extract);
        RackActionPayload decodedExtract = RackActionPayload.decode(friendlyBuf);
        assertEquals(extract, decodedExtract);
        friendlyBuf.release();
    }

    @Test
    void full16URackTelemetryPayloadRoundTripsAndRemainsCompact() {
        List<RackModuleUiEntry> modules = new ArrayList<>(CoreConstants.RACK_UNITS);
        for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
            byte kind = switch (u % 5) {
                case 0 -> RackModuleKind.SERVER;
                case 1 -> RackModuleKind.SWITCH;
                case 2 -> RackModuleKind.COOLING;
                case 3 -> RackModuleKind.POWER;
                default -> RackModuleKind.ROUTER;
            };
            String tag = switch (kind) {
                case RackModuleKind.SERVER -> "SRV";
                case RackModuleKind.SWITCH -> "SW-B";
                case RackModuleKind.COOLING -> "CLG";
                case RackModuleKind.POWER -> "UPS";
                default -> "RTR";
            };
            modules.add(new RackModuleUiEntry(
                    u,
                    1,
                    kind,
                    kind == RackModuleKind.SERVER ? ServerFrontVariant.STORAGE : ServerFrontVariant.NONE,
                    UiTokens.STATUS_CODE_CYAN,
                    tag,
                    "Module " + u,
                    "1U · 12C · 64GB",
                    120 + u * 10,
                    30 + u,
                    90 + u * 2,
                    kind == RackModuleKind.COOLING ? 250 : 0,
                    kind == RackModuleKind.SWITCH ? 24 : 0,
                    kind == RackModuleKind.SERVER ? 1 : 0,
                    kind == RackModuleKind.SWITCH ? 8_192 : 0,
                    kind == RackModuleKind.SERVER ? 12 : 0,
                    kind == RackModuleKind.SERVER ? 4_400 : 0,
                    kind == RackModuleKind.SERVER ? 65_536L : 0L,
                    kind == RackModuleKind.SERVER ? 4 : 0,
                    kind == RackModuleKind.SERVER ? 12_800L : 0L,
                    kind == RackModuleKind.SERVER ? 4 : 0,
                    kind == RackModuleKind.SERVER ? 8 : 0,
                    kind == RackModuleKind.SERVER ? 67 : 0,
                    kind == RackModuleKind.SERVER ? 42_000L : 0L,
                    kind == RackModuleKind.SERVER ? 64_000L : 0L,
                    kind == RackModuleKind.POWER ? 5_000_000L : 0L,
                    kind == RackModuleKind.POWER ? 16_000_000L : 0L,
                    kind == RackModuleKind.POWER ? 32_000L : 0L
            ));
        }

        RackTelemetryPayload original = new RackTelemetryPayload(
                new BlockPos(10, 70, -25),
                42L,
                7L,
                true,
                CoreConstants.RACK_FULL_MASK,
                true,
                false,
                420,
                780,
                1_640,
                500,
                1_200,
                true,
                CoolingMode.FLUID,
                100,
                modules,
                3,
                18,
                72,
                4,
                10,
                4,
                131_072L,
                6_250L,
                4_800L,
                1_200L,
                15_000_000L,
                48_000_000L,
                false,
                Long.MAX_VALUE,
                1_450_000L,
                4_096_000L,
                16_000L,
                64_000L
        );

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        RackTelemetryPayload.STREAM_CODEC.encode(buf, original);
        int encodedBytes = buf.readableBytes();
        RackTelemetryPayload decoded = RackTelemetryPayload.STREAM_CODEC.decode(buf);
        buf.release();

        assertEquals(original, decoded);
        assertEquals(16, decoded.modules().size());
        assertTrue(encodedBytes < 2_048, "Expected compact 16U telemetry payload (<2048 B), got " + encodedBytes + " B");
    }

    @Test
    void creativePowerFlagRoundTripsInEntryAndTelemetryPayload() {
        RackModuleUiEntry creativeEntry = new RackModuleUiEntry(
                0, 8, RackModuleKind.POWER, ServerFrontVariant.NONE,
                UiTokens.STATUS_CODE_VIOLET, "UPS", "Creative Power Module 8U", "∞ FE/t",
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0L, 0, 0L, 0, 0, 0, 0L, 0L, 0L, 0L, 0L, true
        );
        RackTelemetryPayload original = new RackTelemetryPayload(
                new BlockPos(1, 2, 3), 99L, 4L, true, 0xFF, true, false,
                0, 0, 0, 0, 0, false, CoolingMode.OFF, 100, List.of(creativeEntry),
                1, 0, 0, 0, 0, 0, 0L, 0L, 1_000_000L, 0L, 0L, 0L, false, Long.MAX_VALUE,
                0L, 0L, 0L, 0L, false, 0, -1, true
        );
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        RackTelemetryPayload.STREAM_CODEC.encode(buf, original);
        RackTelemetryPayload decoded = RackTelemetryPayload.STREAM_CODEC.decode(buf);
        buf.release();

        assertEquals(original, decoded);
        assertTrue(decoded.creativePowered());
        assertTrue(decoded.modules().getFirst().creativePower());
        assertEquals(decoded, decoded.withTopLoaderState(0, -1));
        assertTrue(decoded.withTopLoaderState(1, 0).creativePowered());
    }
}
