package de.mts.beyondstorage.neoforge.client.model;

import de.mts.beyondstorage.neoforge.client.model.FrontModuleStitcher.FrontStrip;
import de.mts.beyondstorage.neoforge.client.model.FrontModuleStitcher.FrontStripKind;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link FrontModuleStitcher} covering contiguous fan merging, mixed layouts,
 * blank fallbacks, height clamping, and raw byte encoding roundtrips.
 */
class FrontModuleStitcherTest {
    private static final Identifier FAN = id("front_fan");
    private static final Identifier BLANK = id("front_blank");
    private static final Identifier LFF = id("front_bay_lff");
    private static final Identifier SFF = id("front_bay_sff");
    private static final Identifier NVME = id("front_bay_nvme");

    @Test
    void mergesContiguousFanRuns1UThrough4U() {
        assertEquals(
                List.of(new FrontStrip(0, 1, FrontStripKind.FAN_1U)),
                FrontModuleStitcher.stitch(1, List.of(FAN))
        );
        assertEquals(
                List.of(new FrontStrip(0, 2, FrontStripKind.FAN_2U)),
                FrontModuleStitcher.stitch(2, Collections.nCopies(2, FAN))
        );
        assertEquals(
                List.of(new FrontStrip(0, 3, FrontStripKind.FAN_3U)),
                FrontModuleStitcher.stitch(3, Collections.nCopies(3, FAN))
        );
        assertEquals(
                List.of(new FrontStrip(0, 4, FrontStripKind.FAN_4U)),
                FrontModuleStitcher.stitch(4, Collections.nCopies(4, FAN))
        );
    }

    @Test
    void stitchesMixedLayoutsInBottomToTopOrder() {
        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.BAY_NVME),
                        new FrontStrip(1, 2, FrontStripKind.FAN_2U),
                        new FrontStrip(3, 1, FrontStripKind.BLANK)
                ),
                FrontModuleStitcher.stitch(4, List.of(NVME, FAN, FAN, BLANK))
        );

        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.FAN_1U),
                        new FrontStrip(1, 1, FrontStripKind.BAY_LFF),
                        new FrontStrip(2, 2, FrontStripKind.FAN_2U)
                ),
                FrontModuleStitcher.stitch(4, List.of(FAN, LFF, FAN, FAN))
        );

        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.BAY_SFF),
                        new FrontStrip(1, 1, FrontStripKind.BAY_LFF),
                        new FrontStrip(2, 1, FrontStripKind.BAY_NVME)
                ),
                FrontModuleStitcher.stitch(3, List.of(SFF, LFF, NVME))
        );
    }

    @Test
    void fallsBackToBlankForMissingShorterNullAirAndUnknownEntries() {
        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.BLANK),
                        new FrontStrip(1, 1, FrontStripKind.BLANK),
                        new FrontStrip(2, 1, FrontStripKind.BLANK),
                        new FrontStrip(3, 1, FrontStripKind.BLANK)
                ),
                FrontModuleStitcher.stitch(4, null)
        );

        List<Identifier> mixedInvalid = Arrays.asList(
                null,
                Identifier.fromNamespaceAndPath("minecraft", "air"),
                id("empty"),
                Identifier.fromNamespaceAndPath("other", "front_fan")
        );
        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.BLANK),
                        new FrontStrip(1, 1, FrontStripKind.BLANK),
                        new FrontStrip(2, 1, FrontStripKind.BLANK),
                        new FrontStrip(3, 1, FrontStripKind.BLANK)
                ),
                FrontModuleStitcher.stitch(4, mixedInvalid)
        );

        // Shorter list fills trailing rows with BLANK
        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.FAN_1U),
                        new FrontStrip(1, 1, FrontStripKind.BLANK),
                        new FrontStrip(2, 1, FrontStripKind.BLANK)
                ),
                FrontModuleStitcher.stitch(3, List.of(FAN))
        );

        // Clamps heightU into 1..4
        assertEquals(
                List.of(new FrontStrip(0, 1, FrontStripKind.BAY_LFF)),
                FrontModuleStitcher.stitch(0, List.of(LFF, FAN))
        );
        assertEquals(
                List.of(new FrontStrip(0, 4, FrontStripKind.FAN_4U)),
                FrontModuleStitcher.stitch(8, Collections.nCopies(8, FAN))
        );
    }

    @Test
    void encodesAndStitchesRoundTripForListAndByteArray() {
        List<Identifier> layout = List.of(NVME, FAN, FAN, BLANK);
        List<Byte> encoded = FrontModuleStitcher.encodeRawKinds(4, layout);
        assertEquals(
                List.of(
                        FrontModuleStitcher.RAW_BAY_NVME,
                        FrontModuleStitcher.RAW_FAN,
                        FrontModuleStitcher.RAW_FAN,
                        FrontModuleStitcher.RAW_BLANK
                ),
                encoded
        );

        List<FrontStrip> expected = List.of(
                new FrontStrip(0, 1, FrontStripKind.BAY_NVME),
                new FrontStrip(1, 2, FrontStripKind.FAN_2U),
                new FrontStrip(3, 1, FrontStripKind.BLANK)
        );
        assertEquals(expected, FrontModuleStitcher.stitchEncoded(4, encoded));

        byte[] rawBytes = {
                FrontModuleStitcher.RAW_BAY_NVME,
                FrontModuleStitcher.RAW_FAN,
                FrontModuleStitcher.RAW_FAN,
                FrontModuleStitcher.RAW_BLANK
        };
        assertEquals(expected, FrontModuleStitcher.stitchEncoded(4, rawBytes));

        // Null array / list with null element behave as BLANK
        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.BLANK),
                        new FrontStrip(1, 1, FrontStripKind.BLANK)
                ),
                FrontModuleStitcher.stitchEncoded(2, (byte[]) null)
        );
        assertEquals(
                List.of(
                        new FrontStrip(0, 1, FrontStripKind.FAN_1U),
                        new FrontStrip(1, 1, FrontStripKind.BLANK)
                ),
                FrontModuleStitcher.stitchEncoded(2, Arrays.asList(FrontModuleStitcher.RAW_FAN, null))
        );

        // Direct encodeModuleId checks
        assertEquals(FrontModuleStitcher.RAW_BLANK, FrontModuleStitcher.encodeModuleId(null));
        assertEquals(FrontModuleStitcher.RAW_BLANK, FrontModuleStitcher.encodeModuleId(Identifier.fromNamespaceAndPath("minecraft", "air")));
        assertEquals(FrontModuleStitcher.RAW_BLANK, FrontModuleStitcher.encodeModuleId(id("empty")));
        assertEquals(FrontModuleStitcher.RAW_BLANK, FrontModuleStitcher.encodeModuleId(BLANK));
        assertEquals(FrontModuleStitcher.RAW_BLANK, FrontModuleStitcher.encodeModuleId(id("unknown_module")));
        assertEquals(FrontModuleStitcher.RAW_FAN, FrontModuleStitcher.encodeModuleId(FAN));
        assertEquals(FrontModuleStitcher.RAW_BAY_LFF, FrontModuleStitcher.encodeModuleId(LFF));
        assertEquals(FrontModuleStitcher.RAW_BAY_SFF, FrontModuleStitcher.encodeModuleId(SFF));
        assertEquals(FrontModuleStitcher.RAW_BAY_NVME, FrontModuleStitcher.encodeModuleId(NVME));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }
}
