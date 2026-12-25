package de.mts.beyondstorage.neoforge.datagen.texture;

import java.awt.image.BufferedImage;

/**
 * Generates crisp 16x16 ARGB 2D item textures for Beyond Storage's 33 industrial
 * materials: base minerals/wafers/substrates (11), bare silicon dies (4),
 * processors (6), storage cells (6), and crossbar switch fabrics (6).
 *
 * <p>Every returned image has transparent corners {@code (0,0)}, {@code (15,0)},
 * {@code (0,15)}, {@code (15,15)}, at least 24 transparent pixels, a distinctive
 * silhouette, and pixel-unique detail.
 */
public final class MaterialIconDrawer {
    private static final int TRANSPARENT = 0x00000000;

    // Shared industrial datacenter palette
    private static final int VOID_DARK = 0xFF0C0E12;
    private static final int ANTHRACITE = 0xFF1A1E26;
    private static final int SLATE = 0xFF232934;
    private static final int STEEL_DARK = 0xFF3B4454;
    private static final int STEEL_MID = 0xFF556175;
    private static final int STEEL_LIGHT = 0xFF94A3B8;
    private static final int HIGHLIGHT = 0xFFE8EEF5;
    private static final int CERAMIC_LIGHT = 0xFFD9D6CC;
    private static final int CERAMIC_MID = 0xFFB8B4A8;
    private static final int CERAMIC_DARK = 0xFF8C897E;
    private static final int COPPER = 0xFFC87D4B;
    private static final int COPPER_LIGHT = 0xFFE5A978;
    private static final int COPPER_DARK = 0xFF8A4E28;
    private static final int GOLD = 0xFFD4A745;
    private static final int GOLD_LIGHT = 0xFFF3CF7A;
    private static final int GOLD_DARK = 0xFF997420;
    private static final int PCB_GREEN = 0xFF1E5631;
    private static final int PCB_GREEN_LIGHT = 0xFF2A7343;
    private static final int PCB_GREEN_DARK = 0xFF143A21;
    private static final int PCB_TEAL = 0xFF153B38;
    private static final int PCB_TEAL_LIGHT = 0xFF215954;
    private static final int PCB_DARK = 0xFF18222F;

    // Accent & crystal tones
    private static final int SILICATE_LIGHT = 0xFFE8EEF5;
    private static final int SILICATE_MID = 0xFF9FB2C7;
    private static final int SILICATE_SHADE = 0xFF6B7E94;
    private static final int SILICATE_DARK = 0xFF4A4E54;
    private static final int CYAN = 0xFF22D3EE;
    private static final int CYAN_LIGHT = 0xFFA5F3FC;
    private static final int CYAN_DARK = 0xFF0E7490;
    private static final int LAPIS = 0xFF2563EB;
    private static final int LAPIS_LIGHT = 0xFF60A5FA;
    private static final int LAPIS_DARK = 0xFF1E3A8A;
    private static final int AMETHYST = 0xFFA855F7;
    private static final int AMETHYST_LIGHT = 0xFFD8B4FE;
    private static final int AMETHYST_DARK = 0xFF6B21A8;
    private static final int CRIMSON = 0xFFF43F5E;
    private static final int CRIMSON_LIGHT = 0xFFFDA4AF;
    private static final int CRIMSON_DARK = 0xFF9F1239;

    // T1..T6 tier accents (material palette spec)
    private static final int T1 = 0xFF8B98AB;
    private static final int T2 = 0xFFC87D4B;
    private static final int T3 = 0xFFD4A745;
    private static final int T4 = 0xFF22D3EE;
    private static final int T5 = 0xFFA855F7;
    private static final int T6 = 0xFFF43F5E;

    private static final int[] TIER_COLORS = {T1, T2, T3, T4, T5, T6};
    private static final int[] TIER_HIGHLIGHTS = {
            0xFFCBD5E1, COPPER_LIGHT, GOLD_LIGHT, CYAN_LIGHT, AMETHYST_LIGHT, CRIMSON_LIGHT
    };
    private static final int[] TIER_SHADOWS = {
            0xFF556175, COPPER_DARK, GOLD_DARK, CYAN_DARK, AMETHYST_DARK, CRIMSON_DARK
    };

    private MaterialIconDrawer() {
    }

    /**
     * Draws a 16x16 ARGB material icon for the given item registry path.
     *
     * @param name item path without namespace (e.g. {@code "silicon_wafer"}, {@code "processor_t4"})
     * @return 16x16 {@link BufferedImage#TYPE_INT_ARGB}, or {@code null} if {@code name} is not a material
     */
    public static BufferedImage drawMaterial(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            // Base & Wafer/Substrate (11)
            case "raw_silicate" -> drawRawSilicate();
            case "monosilicon_boule" -> drawMonosiliconBoule();
            case "silicon_wafer" -> drawSiliconWafer();
            case "ceramic_substrate" -> drawCeramicSubstrate();
            case "thermal_compound" -> drawThermalCompound();
            case "graphite_heatspreader" -> drawGraphiteHeatspreader();
            case "copper_trace" -> drawCopperTrace();
            case "gold_trace" -> drawGoldTrace();
            case "optic_bus" -> drawOpticBus();
            case "piezo_oscillator" -> drawPiezoOscillator();
            case "interposer_3d" -> drawInterposer3d();
            // Bare Silicon Dies (4)
            case "logic_die" -> drawDie(COPPER, COPPER_LIGHT, COPPER_DARK, 0);
            case "memory_die" -> drawDie(LAPIS, LAPIS_LIGHT, LAPIS_DARK, 1);
            case "compute_die" -> drawDie(GOLD, GOLD_LIGHT, GOLD_DARK, 2);
            case "optic_die" -> drawDie(AMETHYST, AMETHYST_LIGHT, AMETHYST_DARK, 3);
            // Tiered Processors (6)
            case "processor_t1" -> drawProcessor(1);
            case "processor_t2" -> drawProcessor(2);
            case "processor_t3" -> drawProcessor(3);
            case "processor_t4" -> drawProcessor(4);
            case "processor_t5" -> drawProcessor(5);
            case "processor_t6" -> drawProcessor(6);
            // Tiered Storage Cells (6)
            case "storage_cell_t1" -> drawStorageCell(1);
            case "storage_cell_t2" -> drawStorageCell(2);
            case "storage_cell_t3" -> drawStorageCell(3);
            case "storage_cell_t4" -> drawStorageCell(4);
            case "storage_cell_t5" -> drawStorageCell(5);
            case "storage_cell_t6" -> drawStorageCell(6);
            // Tiered Switch Fabrics (6)
            case "switch_fabric_t1" -> drawSwitchFabric(1);
            case "switch_fabric_t2" -> drawSwitchFabric(2);
            case "switch_fabric_t3" -> drawSwitchFabric(3);
            case "switch_fabric_t4" -> drawSwitchFabric(4);
            case "switch_fabric_t5" -> drawSwitchFabric(5);
            case "switch_fabric_t6" -> drawSwitchFabric(6);
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // Pixel helpers
    // -------------------------------------------------------------------------
    private static BufferedImage blank16() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static void setPixel(BufferedImage img, int x, int y, int color) {
        if (x >= 0 && x < 16 && y >= 0 && y < 16) {
            img.setRGB(x, y, color);
        }
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int color) {
        for (int yy = y; yy < y + h; yy++) {
            for (int xx = x; xx < x + w; xx++) {
                setPixel(img, xx, yy, color);
            }
        }
    }

    private static void plotPattern(BufferedImage img, String[] rows, char[] keys, int[] colors) {
        for (int y = 0; y < rows.length && y < 16; y++) {
            String row = rows[y];
            for (int x = 0; x < row.length() && x < 16; x++) {
                char c = row.charAt(x);
                if (c == '.') {
                    continue;
                }
                for (int i = 0; i < keys.length; i++) {
                    if (keys[i] == c) {
                        setPixel(img, x, y, colors[i]);
                        break;
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. Base & Wafer/Substrate (11)
    // -------------------------------------------------------------------------
    private static BufferedImage drawRawSilicate() {
        BufferedImage img = blank16();
        // Faceted multi-shard crystalline silicate cluster erupting from rocky base
        String[] mask = {
                "................",
                ".......DD.......",
                "......DHMD......",
                ".....DHMMSD.....",
                ".....DHMSSD.D...",
                "..DD.DHMSSDHMD..",
                ".DHMDDHSSDHMSDD.",
                ".DHMSDHSSDMSSMD.",
                "..DMSSDSSDMSSD..",
                "..DHSSDMMSDSDD..",
                "...DDMMMMSSDD...",
                "....DSSSSSSD....",
                "...DDSDDDDSSD...",
                "....DDDDDDDD....",
                "......DDDD......",
                "................"
        };
        char[] keys = {'H', 'M', 'S', 'D'};
        int[] colors = {SILICATE_LIGHT, SILICATE_MID, SILICATE_SHADE, SILICATE_DARK};
        plotPattern(img, mask, keys, colors);
        // Subtle crisp mineral facet edge gleam
        setPixel(img, 7, 2, 0xFFFFFFFF);
        setPixel(img, 6, 3, SILICATE_LIGHT);
        setPixel(img, 12, 6, SILICATE_LIGHT);
        setPixel(img, 2, 6, SILICATE_LIGHT);
        setPixel(img, 5, 11, SILICATE_MID);
        setPixel(img, 9, 10, SILICATE_SHADE);
        return img;
    }

    private static BufferedImage drawMonosiliconBoule() {
        BufferedImage img = blank16();
        // Pulled Czochralski cylindrical ingot angled bottom-left to tapered top-right seed tip
        String[] mask = {
                "................",
                ".............O..",
                "............OHO.",
                "...........OHMO.",
                ".........OOHMSO.",
                "........OHHMMSO.",
                ".......OHHMRSSO.",
                "......OHMMRSSO..",
                ".....OHMMRSSO...",
                "....OHMRMSSO....",
                "...OHMRMSSO.....",
                "..OHMSSSSO......",
                "..OSSSSDO.......",
                "...ODDDD........",
                "................",
                "................"
        };
        char[] keys = {'O', 'H', 'M', 'R', 'S', 'D'};
        int[] colors = {ANTHRACITE, HIGHLIGHT, STEEL_LIGHT, 0xFFCBD5E1, STEEL_MID, STEEL_DARK};
        plotPattern(img, mask, keys, colors);
        // Specular crystal crown & subtle lathe growth rings
        setPixel(img, 13, 1, STEEL_LIGHT);
        setPixel(img, 12, 2, 0xFFFFFFFF);
        setPixel(img, 8, 5, 0xFFFFFFFF);
        setPixel(img, 6, 7, HIGHLIGHT);
        setPixel(img, 4, 11, 0xFF6B7E94);
        setPixel(img, 5, 12, ANTHRACITE);
        setPixel(img, 3, 12, STEEL_DARK);
        return img;
    }

    private static BufferedImage drawSiliconWafer() {
        BufferedImage img = blank16();
        // 12x12 circular iridescent wafer disc (X=2..13, Y=2..13) with flat orientation edge at Y=13
        String[] mask = {
                "................",
                "................",
                ".....OOOOOO.....",
                "....OABCCBAO....",
                "...OABCDBCBAO...",
                "..OBCGCDGCBCBO..",
                "..OCDGECDGDCDO..",
                "..OCCCFCGGCGCO..",
                "..OBCDGCGCBCBO..",
                "..OABGECGGCBAO..",
                "..OBBGCGCGCBBO..",
                "...OABCGCCBAO...",
                "....OABCCBAO....",
                ".....OOOOOO.....",
                "................",
                "................"
        };
        char[] keys = {'O', 'A', 'B', 'C', 'D', 'E', 'F', 'G'};
        int[] colors = {
                STEEL_DARK,
                0xFF475569, // deep blue-slate rim
                0xFF64748B, // mid silicon base
                0xFF7FA6C7, // iridescent steel-blue
                0xFF38BDF8, // sky-cyan sheen
                CYAN_LIGHT, // bright specular glint
                0xFFC084FC, // subtle thin-film violet
                0xFF334155  // lithography die grid line
        };
        plotPattern(img, mask, keys, colors);
        // Flat bottom chamfer highlight and crisp edge definition
        fillRect(img, 5, 12, 6, 1, 0xFF475569);
        setPixel(img, 5, 13, SLATE);
        setPixel(img, 10, 13, SLATE);
        setPixel(img, 6, 4, HIGHLIGHT);
        setPixel(img, 7, 4, CYAN_LIGHT);
        setPixel(img, 9, 6, 0xFFA5B4FC);
        return img;
    }

    private static BufferedImage drawCeramicSubstrate() {
        BufferedImage img = blank16();
        // Chamfered matte cream/slate ceramic carrier plate with gold corner pads & central cavity
        String[] mask = {
                "................",
                "................",
                "................",
                "...OOOOOOOOOO...",
                "..OPLLLLLLLLPO..",
                "..OLCMMMMMMCLO..",
                "..OLMDDDDDDMLO..",
                "..OLMDCCCCDMLO..",
                "..OLMDCRRCDMLO..",
                "..OLMDDDDDDMLO..",
                "..OLCMMMMMMCLO..",
                "..OPSSSSSSSSPO..",
                "...OOOOOOOOOO...",
                "................",
                "................",
                "................"
        };
        char[] keys = {'O', 'P', 'L', 'M', 'S', 'C', 'D', 'R'};
        int[] colors = {
                0xFF2E3138, GOLD, CERAMIC_LIGHT, CERAMIC_MID, CERAMIC_DARK,
                0xFFA3A096, STEEL_DARK, 0xFF232934
        };
        plotPattern(img, mask, keys, colors);
        // Gold corner pad speculars & alignment micro-vias
        setPixel(img, 3, 4, GOLD_LIGHT);
        setPixel(img, 12, 4, GOLD_LIGHT);
        setPixel(img, 3, 11, GOLD);
        setPixel(img, 12, 11, GOLD);
        setPixel(img, 4, 4, GOLD_DARK);
        setPixel(img, 11, 4, GOLD_DARK);
        setPixel(img, 4, 11, GOLD_DARK);
        setPixel(img, 11, 11, GOLD_DARK);
        // Tiny center metallized die-attach pad
        setPixel(img, 7, 8, COPPER);
        setPixel(img, 8, 8, GOLD);
        return img;
    }

    private static BufferedImage drawThermalCompound() {
        BufferedImage img = blank16();
        // Diagonal silver/cyan thermal paste syringe: plunger top-right -> barrel -> tapered nozzle -> paste bead bottom-left
        String[] mask = {
                "................",
                "............OOO.",
                "...........OHMO.",
                "..........OHMRO.",
                ".........OOSRO..",
                ".......OOHLSO...",
                "......OHCWLOO...",
                ".....OHCBWCO....",
                "....OHCBWCO.....",
                "...OHCBKCO......",
                "...OHCLOO.......",
                "..OOMO..........",
                "..OHO...........",
                ".OCO............",
                "..C.............",
                "................"
        };
        char[] keys = {'O', 'H', 'M', 'R', 'S', 'L', 'W', 'C', 'B', 'K'};
        int[] colors = {
                ANTHRACITE, HIGHLIGHT, STEEL_LIGHT, STEEL_MID, STEEL_DARK,
                0xFFCBD5E1, CYAN_LIGHT, CYAN, CYAN_DARK, VOID_DARK
        };
        plotPattern(img, mask, keys, colors);
        // Bright plunger wing highlights & paste drop specular
        setPixel(img, 12, 2, HIGHLIGHT);
        setPixel(img, 13, 2, STEEL_LIGHT);
        setPixel(img, 9, 4, STEEL_LIGHT);
        setPixel(img, 11, 6, STEEL_MID);
        setPixel(img, 2, 13, CYAN_LIGHT);
        setPixel(img, 2, 14, CYAN);
        setPixel(img, 1, 13, CYAN_DARK);
        return img;
    }

    private static BufferedImage drawGraphiteHeatspreader() {
        BufferedImage img = blank16();
        // Flat dark graphite block with 4 distinct horizontal cooling fins & side notches
        fillRect(img, 2, 2, 12, 12, ANTHRACITE);
        fillRect(img, 3, 2, 10, 12, SLATE);

        // 4 horizontal protruding cooling fins at Y=2..3, 5..6, 8..9, 11..12
        int[] finYs = {2, 5, 8, 11};
        for (int i = 0; i < finYs.length; i++) {
            int fy = finYs[i];
            fillRect(img, 1, fy, 14, 2, STEEL_DARK);
            fillRect(img, 2, fy, 12, 1, STEEL_MID);
            fillRect(img, 3, fy, 10, 1, (i == 0) ? STEEL_LIGHT : 0xFF6B778C);
            // Crisp dark edge cap on fin tips
            setPixel(img, 1, fy, ANTHRACITE);
            setPixel(img, 14, fy, ANTHRACITE);
            setPixel(img, 1, fy + 1, VOID_DARK);
            setPixel(img, 14, fy + 1, VOID_DARK);
            // Underside fin bevel
            fillRect(img, 2, fy + 1, 12, 1, (i == 3) ? ANTHRACITE : SLATE);
            if (i < finYs.length - 1) {
                // Deep dark groove between fins
                fillRect(img, 2, fy + 2, 12, 1, VOID_DARK);
                setPixel(img, 1, fy + 2, TRANSPARENT);
                setPixel(img, 14, fy + 2, TRANSPARENT);
            }
        }
        // Subtle vertical thermal spine rivets
        setPixel(img, 3, 2, STEEL_LIGHT);
        setPixel(img, 12, 2, STEEL_MID);
        setPixel(img, 3, 12, STEEL_DARK);
        setPixel(img, 12, 12, ANTHRACITE);
        // Bottom grounding flange shadow
        fillRect(img, 3, 13, 10, 1, VOID_DARK);
        // Center graphite matte texture accents
        setPixel(img, 7, 5, STEEL_LIGHT);
        setPixel(img, 8, 5, STEEL_LIGHT);
        setPixel(img, 7, 8, 0xFF475569);
        setPixel(img, 8, 8, 0xFF475569);
        return img;
    }

    private static BufferedImage drawCopperTrace() {
        BufferedImage img = blank16();
        // Zigzagging routed flat copper foil trace ribbon with circular via pads at both ends
        String[] mask = {
                "................",
                "................",
                "...........OOO..",
                ".........OOHLPO.",
                "........OLHLHPO.",
                ".......OLHLOOO..",
                "......OLHLO.....",
                ".....OOHLO......",
                "....OLCLOO......",
                "...OLCMCO.......",
                "..OPLCOO........",
                ".OPLPCO.........",
                ".OPCCO..........",
                "..OOO...........",
                "................",
                "................"
        };
        char[] keys = {'O', 'H', 'L', 'C', 'M', 'P'};
        int[] colors = {
                0xFF2B1B12, COPPER_LIGHT, COPPER, COPPER_DARK, 0xFFB0683A, GOLD
        };
        plotPattern(img, mask, keys, colors);
        // Drill holes inside terminal via pads
        setPixel(img, 12, 3, ANTHRACITE);
        setPixel(img, 3, 11, ANTHRACITE);
        // Crisp 45-degree specular ribbon crest & mid-route micro-via
        setPixel(img, 10, 4, COPPER_LIGHT);
        setPixel(img, 9, 5, GOLD_LIGHT);
        setPixel(img, 6, 8, COPPER_LIGHT);
        setPixel(img, 5, 9, GOLD_DARK);
        setPixel(img, 12, 2, COPPER_DARK);
        setPixel(img, 3, 12, COPPER_DARK);
        // Make zigzag unmistakably stepped like routed PCB copper
        setPixel(img, 8, 9, 0xFF2B1B12);
        setPixel(img, 9, 8, 0xFF2B1B12);
        setPixel(img, 7, 8, COPPER);
        setPixel(img, 8, 8, COPPER_LIGHT);
        setPixel(img, 9, 7, COPPER);
        setPixel(img, 10, 7, COPPER_DARK);
        setPixel(img, 10, 6, 0xFF2B1B12);
        setPixel(img, 11, 6, 0xFF2B1B12);
        setPixel(img, 11, 5, COPPER_DARK);
        return img;
    }

    private static BufferedImage drawGoldTrace() {
        BufferedImage img = blank16();
        // Angled forked flat gold bus ribbon: single trunk bottom-left splitting into 3 contact fingers upper-right
        String[] mask = {
                "................",
                "...........OO...",
                "..........OHGO..",
                "........OOGGDO..",
                ".......OHGDOO...",
                "......OGGOOO....",
                ".....OHGO.OHGO..",
                "....OGGD..OGDO..",
                "...OHGDOOOOGDO..",
                "..OGGDOHGGOOO...",
                ".OHGGDGGDO......",
                ".OGGDOOO.OHGO...",
                ".OODO....OGDO...",
                "..OO......OO....",
                "................",
                "................"
        };
        char[] keys = {'O', 'H', 'G', 'D'};
        int[] colors = {0xFF2E2208, GOLD_LIGHT, GOLD, GOLD_DARK};
        plotPattern(img, mask, keys, colors);
        // Clean bus junction & chamfered contact finger tips
        setPixel(img, 11, 2, HIGHLIGHT);
        setPixel(img, 11, 6, GOLD_LIGHT);
        setPixel(img, 11, 11, GOLD_LIGHT);
        setPixel(img, 5, 9, GOLD_LIGHT);
        setPixel(img, 6, 8, GOLD);
        setPixel(img, 7, 8, GOLD);
        setPixel(img, 8, 8, GOLD_DARK);
        setPixel(img, 9, 8, GOLD);
        setPixel(img, 3, 10, GOLD_LIGHT);
        setPixel(img, 2, 11, GOLD);
        setPixel(img, 2, 12, GOLD_DARK);
        return img;
    }

    private static BufferedImage drawOpticBus() {
        BufferedImage img = blank16();
        // 3-conductor diagonal optical fiber ribbon with dark jacket boots & glowing cyan cores
        String[] mask = {
                "................",
                ".............C..",
                "...........OOHO.",
                "..........OJJO..",
                ".........OLCO...",
                "........OHLCO...",
                ".......OLHLCO...",
                "......OLHLCO....",
                ".....OLHLCO.....",
                "....OLHLDO......",
                "...OJJJOO.......",
                "..OJJSO.........",
                ".OCHCO..........",
                "..L.D...........",
                "................",
                "................"
        };
        char[] keys = {'O', 'J', 'S', 'H', 'L', 'C', 'D'};
        int[] colors = {
                VOID_DARK, SLATE, STEEL_MID, CYAN_LIGHT, CYAN, 0xFF06B6D4, CYAN_DARK
        };
        plotPattern(img, mask, keys, colors);
        // Crisp 3-fiber separation & metallic boot ferrule collars
        setPixel(img, 10, 3, STEEL_LIGHT);
        setPixel(img, 11, 3, STEEL_MID);
        setPixel(img, 12, 2, STEEL_LIGHT);
        setPixel(img, 13, 1, CYAN_LIGHT);
        setPixel(img, 14, 2, CYAN);
        setPixel(img, 11, 4, STEEL_DARK);

        setPixel(img, 3, 10, STEEL_MID);
        setPixel(img, 4, 10, STEEL_LIGHT);
        setPixel(img, 5, 10, STEEL_DARK);
        setPixel(img, 2, 11, STEEL_LIGHT);
        setPixel(img, 1, 12, CYAN_LIGHT);
        setPixel(img, 2, 13, CYAN_LIGHT);
        setPixel(img, 3, 12, CYAN);
        setPixel(img, 4, 13, CYAN_DARK);

        // Ensure 3 distinct diagonal fiber lanes (bright / cyan / dark-cyan)
        setPixel(img, 8, 5, CYAN_LIGHT);
        setPixel(img, 9, 5, CYAN);
        setPixel(img, 10, 5, CYAN_DARK);
        setPixel(img, 7, 6, CYAN_LIGHT);
        setPixel(img, 8, 6, CYAN);
        setPixel(img, 9, 6, CYAN_DARK);
        setPixel(img, 6, 7, CYAN_LIGHT);
        setPixel(img, 7, 7, CYAN);
        setPixel(img, 8, 7, CYAN_DARK);
        setPixel(img, 5, 8, CYAN_LIGHT);
        setPixel(img, 6, 8, CYAN);
        setPixel(img, 7, 8, CYAN_DARK);
        setPixel(img, 4, 9, CYAN_LIGHT);
        setPixel(img, 5, 9, CYAN);
        setPixel(img, 6, 9, CYAN_DARK);
        return img;
    }

    private static BufferedImage drawPiezoOscillator() {
        BufferedImage img = blank16();
        // Rounded silver quartz crystal metal can (HC-49) + amethyst #A855F7 band + 2 bottom pins
        String[] mask = {
                "................",
                "................",
                ".....OOOOOO.....",
                "....OHLMMMSO....",
                "...OHLLMMSSSO...",
                "...OHLMMMSDSO...",
                "...OHLMHMSDSO...",
                "...OAPPPPPPPBO..",
                "...OQQQQQQQQBO..",
                "...OHLMMMSDSO...",
                "..OOSSSSSSSSOO..",
                "..OODDDDDDDDOO..",
                ".....O....O.....",
                ".....G....G.....",
                ".....D....D.....",
                "................"
        };
        char[] keys = {'O', 'H', 'L', 'M', 'S', 'D', 'A', 'P', 'B', 'Q', 'G'};
        int[] colors = {
                ANTHRACITE, HIGHLIGHT, 0xFFCBD5E1, STEEL_LIGHT, STEEL_MID, STEEL_DARK,
                AMETHYST_DARK, AMETHYST, AMETHYST_DARK, AMETHYST_LIGHT, GOLD_LIGHT
        };
        plotPattern(img, mask, keys, colors);
        // Clean outer flange symmetry & bright crystal specular streak
        setPixel(img, 3, 7, ANTHRACITE);
        setPixel(img, 12, 7, ANTHRACITE);
        setPixel(img, 3, 8, ANTHRACITE);
        setPixel(img, 12, 8, ANTHRACITE);
        setPixel(img, 4, 7, AMETHYST_LIGHT);
        setPixel(img, 11, 7, AMETHYST_DARK);
        setPixel(img, 4, 8, AMETHYST);
        setPixel(img, 11, 8, AMETHYST_DARK);
        setPixel(img, 5, 8, AMETHYST_LIGHT);
        setPixel(img, 6, 8, 0xFFF3E8FF);
        // Clear any extra outer flange pixel so Y=7..8 matches Y=4..6,9 silhouette
        setPixel(img, 13, 7, TRANSPARENT);
        setPixel(img, 13, 8, TRANSPARENT);
        // Bright silver dome glint & crisp dual pins
        setPixel(img, 5, 3, 0xFFFFFFFF);
        setPixel(img, 6, 3, HIGHLIGHT);
        setPixel(img, 5, 12, STEEL_LIGHT);
        setPixel(img, 10, 12, STEEL_LIGHT);
        setPixel(img, 5, 13, STEEL_LIGHT);
        setPixel(img, 10, 13, STEEL_LIGHT);
        setPixel(img, 5, 14, STEEL_MID);
        setPixel(img, 10, 14, STEEL_MID);
        return img;
    }

    private static BufferedImage drawInterposer3d() {
        BufferedImage img = blank16();
        // Isometric 3-layer silicon interposer stack with vertical gold TSV dots between decks

        // Layer 1 (bottom silicon slab)
        drawIsoSlab(img, 8, 11, 0xFF334155, 0xFF232934, 0xFF151920, ANTHRACITE);
        // Gold TSV pillars between Layer 1 & Layer 2
        setPixel(img, 4, 10, GOLD);
        setPixel(img, 6, 11, GOLD_LIGHT);
        setPixel(img, 8, 11, GOLD);
        setPixel(img, 10, 11, GOLD_LIGHT);
        setPixel(img, 12, 10, GOLD_DARK);

        // Layer 2 (middle copper-redist slab)
        drawIsoSlab(img, 8, 8, 0xFF64748B, COPPER, 0xFF475569, ANTHRACITE);
        // Gold TSV pillars between Layer 2 & Layer 3
        setPixel(img, 4, 7, GOLD);
        setPixel(img, 6, 8, GOLD_LIGHT);
        setPixel(img, 8, 8, GOLD);
        setPixel(img, 10, 8, GOLD_LIGHT);
        setPixel(img, 12, 7, GOLD_DARK);

        // Layer 3 (top silicon interposer deck)
        drawIsoSlab(img, 8, 5, 0xFF94A3B8, STEEL_LIGHT, STEEL_DARK, VOID_DARK);
        // Top-deck specular edge & gold TSV array dots (keep outer outline at y=3 intact)
        setPixel(img, 6, 4, HIGHLIGHT);
        setPixel(img, 7, 4, HIGHLIGHT);
        setPixel(img, 5, 4, 0xFFCBD5E1);
        setPixel(img, 10, 4, 0xFFCBD5E1);
        setPixel(img, 6, 5, GOLD_LIGHT);
        setPixel(img, 8, 4, GOLD_LIGHT);
        setPixel(img, 8, 6, GOLD);
        setPixel(img, 10, 5, GOLD_LIGHT);
        setPixel(img, 8, 5, CYAN); // central optical/interconnect micro-via
        return img;
    }

    private static void drawIsoSlab(
            BufferedImage img, int cx, int cy, int topCol, int edgeLeft, int edgeRight, int outline
    ) {
        // Horizontal diamond span radius 6 (widths: 2, 6, 10, 12, 10, 6, 2 compressed vertically)
        int[] halfW = {1, 3, 5, 3, 1};
        for (int dy = -2; dy <= 2; dy++) {
            int hw = halfW[dy + 2];
            int y = cy + dy;
            for (int dx = -hw; dx <= hw; dx++) {
                int x = cx + dx;
                boolean border = (Math.abs(dx) == hw) || (dy == -2) || (dy == 2);
                if (border) {
                    setPixel(img, x, y, outline);
                } else {
                    setPixel(img, x, y, topCol);
                }
            }
        }
        // 1px vertical slab thickness along bottom-front diagonal edges
        int[] leftX = {cx - 5, cx - 4, cx - 3, cx - 2, cx - 1, cx};
        int[] leftY = {cy + 1, cy + 1, cy + 2, cy + 2, cy + 3, cy + 3};
        for (int i = 0; i < leftX.length; i++) {
            setPixel(img, leftX[i], leftY[i], edgeLeft);
        }
        int[] rightX = {cx + 1, cx + 2, cx + 3, cx + 4, cx + 5};
        int[] rightY = {cy + 3, cy + 2, cy + 2, cy + 1, cy + 1};
        for (int i = 0; i < rightX.length; i++) {
            setPixel(img, rightX[i], rightY[i], edgeRight);
        }
    }

    // -------------------------------------------------------------------------
    // 2. Bare Silicon Dies (4) — angled 8x8 silicon slabs with unique circuit etch
    // -------------------------------------------------------------------------
    private static BufferedImage drawDie(int accent, int accentLight, int accentDark, int variant) {
        BufferedImage img = blank16();
        // Angled diamond/perspective bare silicon slab (~9x9 outer contour with wafer edge thickness)
        String[] mask = {
                "................",
                "................",
                ".......OO.......",
                ".....OOHHOO.....",
                "...OOHSSSSHOO...",
                "..OHSSSSSSSSHO..",
                ".OHSSBBBBBBSSHO.",
                ".OSSSBBBBBBSSSO.",
                ".OSSSSBBBBSSSSO.",
                "..ODSSBBBBSSDO..",
                "...ODDSSSSDDDO..",
                "....OODDDDDOO...",
                "......OOOOO.....",
                "................",
                "................",
                "................"
        };
        char[] keys = {'O', 'H', 'S', 'B', 'D'};
        int[] colors = {VOID_DARK, STEEL_LIGHT, 0xFF283344, ANTHRACITE, 0xFF151920};
        plotPattern(img, mask, keys, colors);

        // Beveled crystalline top edge shimmer
        setPixel(img, 7, 3, HIGHLIGHT);
        setPixel(img, 8, 3, HIGHLIGHT);
        setPixel(img, 5, 4, STEEL_LIGHT);
        setPixel(img, 10, 4, STEEL_MID);

        // Exposed metallic silicon substrate underside along bottom-left/bottom-right edges
        setPixel(img, 3, 9, accentDark);
        setPixel(img, 4, 10, accent);
        setPixel(img, 5, 11, accentDark);
        setPixel(img, 6, 11, accent);
        setPixel(img, 7, 11, accentLight);
        setPixel(img, 8, 11, accent);
        setPixel(img, 9, 11, accentDark);
        setPixel(img, 10, 10, accentDark);
        setPixel(img, 11, 9, 0xFF1F2733);

        // Variant-specific micro-lithography floorplan
        switch (variant) {
            case 0 -> {
                // logic_die (Copper): dual ALU register banks + horizontal bus rail
                fillRect(img, 5, 5, 2, 2, accent);
                setPixel(img, 5, 5, accentLight);
                fillRect(img, 9, 5, 2, 2, accent);
                setPixel(img, 9, 5, accentLight);
                fillRect(img, 4, 7, 8, 1, accentLight);
                fillRect(img, 6, 8, 4, 2, accentDark);
                setPixel(img, 7, 8, accent);
                setPixel(img, 8, 9, accentLight);
                setPixel(img, 7, 4, accent);
                setPixel(img, 8, 4, accentDark);
            }
            case 1 -> {
                // memory_die (Lapis): symmetric 4-quadrant SRAM array stripes
                for (int y = 5; y <= 9; y += 2) {
                    fillRect(img, 5, y, 2, 1, accent);
                    fillRect(img, 9, y, 2, 1, accent);
                    setPixel(img, 5, y, accentLight);
                    setPixel(img, 10, y, accentLight);
                }
                fillRect(img, 7, 4, 2, 6, accentDark);
                setPixel(img, 7, 6, accentLight);
                setPixel(img, 8, 7, accentLight);
                setPixel(img, 7, 8, accent);
                setPixel(img, 8, 5, accent);
            }
            case 2 -> {
                // compute_die (Gold): dense 3x3 shader/tensor tile matrix
                int[] tx = {5, 7, 9};
                int[] ty = {5, 7, 9};
                for (int r = 0; r < 3; r++) {
                    for (int c = 0; c < 3; c++) {
                        int col = ((r + c) % 2 == 0) ? accent : accentDark;
                        setPixel(img, tx[c], ty[r], col);
                    }
                }
                setPixel(img, 7, 7, accentLight);
                setPixel(img, 5, 5, accentLight);
                setPixel(img, 9, 9, accentLight);
                setPixel(img, 6, 6, accentLight);
                setPixel(img, 9, 6, accent);
                setPixel(img, 6, 8, accent);
                setPixel(img, 8, 4, accentLight);
                setPixel(img, 7, 4, accent);
            }
            default -> {
                // optic_die (Amethyst): photonic ring resonator & waveguide cross
                fillRect(img, 4, 7, 8, 1, accentDark);
                fillRect(img, 7, 4, 2, 6, accentDark);
                setPixel(img, 6, 6, accent);
                setPixel(img, 9, 6, accent);
                setPixel(img, 6, 8, accent);
                setPixel(img, 9, 8, accent);
                setPixel(img, 7, 5, accentLight);
                setPixel(img, 8, 5, accentLight);
                setPixel(img, 7, 9, accent);
                setPixel(img, 8, 9, accent);
                // Bright central photonic laser coupler
                setPixel(img, 7, 7, HIGHLIGHT);
                setPixel(img, 8, 7, accentLight);
                setPixel(img, 4, 7, accentLight);
                setPixel(img, 11, 7, accentLight);
            }
        }
        return img;
    }

    // -------------------------------------------------------------------------
    // 3. Tiered Processors (6) — 12x12 chamfered BGA package (X=2..13, Y=2..13)
    // -------------------------------------------------------------------------
    private static BufferedImage drawProcessor(int tier) {
        BufferedImage img = blank16();
        int idx = tier - 1;
        int accent = TIER_COLORS[idx];
        int accentLight = TIER_HIGHLIGHTS[idx];
        int accentDark = TIER_SHADOWS[idx];

        int substrate;
        int substrateEdge;
        if (tier <= 2) {
            substrate = PCB_GREEN;
            substrateEdge = PCB_GREEN_DARK;
        } else if (tier <= 4) {
            substrate = PCB_TEAL;
            substrateEdge = ANTHRACITE;
        } else {
            substrate = ANTHRACITE;
            substrateEdge = VOID_DARK;
        }

        // 12x12 chamfered substrate body (X=2..13, Y=2..13, corners clipped)
        fillRect(img, 3, 2, 10, 12, substrateEdge);
        fillRect(img, 2, 3, 12, 10, substrateEdge);
        fillRect(img, 3, 3, 10, 10, substrate);

        // Pin-1 orientation triangle bottom-left
        setPixel(img, 3, 12, GOLD_LIGHT);
        setPixel(img, 4, 12, GOLD);
        setPixel(img, 3, 11, GOLD);

        // Tier-escalating side alignment notches & gold corner BGA fiducials
        if (tier >= 2) {
            setPixel(img, 2, 7, TRANSPARENT);
            setPixel(img, 13, 7, TRANSPARENT);
        }
        if (tier >= 4) {
            setPixel(img, 2, 8, TRANSPARENT);
            setPixel(img, 13, 8, TRANSPARENT);
            // Gold corner pads
            setPixel(img, 3, 3, GOLD_LIGHT);
            setPixel(img, 12, 3, GOLD);
            setPixel(img, 12, 12, GOLD_DARK);
        }
        if (tier == 6) {
            setPixel(img, 7, 2, TRANSPARENT);
            setPixel(img, 8, 2, TRANSPARENT);
            setPixel(img, 7, 13, TRANSPARENT);
            setPixel(img, 8, 13, TRANSPARENT);
        }

        // Escalating trace/SMD density around outer substrate ring
        int traceColor = (tier >= 3) ? GOLD : COPPER;
        for (int i = 5; i <= 10; i += (tier >= 3 ? 1 : 2)) {
            setPixel(img, i, 2, (i % 2 == 0) ? traceColor : substrateEdge);
            setPixel(img, i, 13, (i % 2 == 0) ? traceColor : substrateEdge);
        }
        if (tier >= 2) {
            setPixel(img, 2, 5, GOLD);
            setPixel(img, 13, 5, GOLD);
            setPixel(img, 2, 10, GOLD);
            setPixel(img, 13, 10, GOLD);
        }
        if (tier >= 5) {
            for (int y = 4; y <= 11; y += 2) {
                setPixel(img, 2, y, GOLD_LIGHT);
                setPixel(img, 13, y, GOLD);
            }
        }

        // Central IHS heatspreader & die window complexity scaling by tier
        switch (tier) {
            case 1 -> {
                // Simple 6x6 steel IHS cap with quiet tier dot
                fillRect(img, 5, 5, 6, 6, STEEL_MID);
                fillRect(img, 5, 5, 6, 1, STEEL_LIGHT);
                fillRect(img, 5, 10, 6, 1, STEEL_DARK);
                fillRect(img, 6, 6, 4, 4, accent);
                setPixel(img, 6, 6, accentLight);
                setPixel(img, 9, 9, accentDark);
            }
            case 2 -> {
                // Larger 8x8 IHS with copper rails & central notched cap
                fillRect(img, 4, 4, 8, 8, STEEL_DARK);
                fillRect(img, 5, 5, 6, 6, STEEL_LIGHT);
                fillRect(img, 5, 5, 6, 1, HIGHLIGHT);
                fillRect(img, 6, 6, 4, 4, SLATE);
                fillRect(img, 6, 7, 4, 2, accent);
                setPixel(img, 6, 7, accentLight);
                setPixel(img, 9, 8, accentDark);
                setPixel(img, 4, 4, COPPER);
                setPixel(img, 11, 4, COPPER);
            }
            case 3 -> {
                // Winged heatspreader frame + exposed dual gold bus stripe
                fillRect(img, 4, 4, 8, 8, STEEL_MID);
                fillRect(img, 4, 4, 8, 1, STEEL_LIGHT);
                fillRect(img, 4, 11, 8, 1, STEEL_DARK);
                fillRect(img, 3, 6, 1, 4, STEEL_LIGHT);
                fillRect(img, 12, 6, 1, 4, STEEL_MID);
                fillRect(img, 5, 5, 6, 6, ANTHRACITE);
                fillRect(img, 6, 6, 4, 4, accent);
                fillRect(img, 6, 6, 4, 1, accentLight);
                fillRect(img, 7, 7, 2, 2, HIGHLIGHT);
                setPixel(img, 5, 10, GOLD);
                setPixel(img, 10, 10, GOLD);
            }
            case 4 -> {
                // Sculpted dual-chiplet MCM under cyan laser-etched glass window
                fillRect(img, 4, 4, 8, 8, SLATE);
                fillRect(img, 4, 4, 8, 1, STEEL_LIGHT);
                fillRect(img, 5, 5, 6, 6, VOID_DARK);
                fillRect(img, 5, 6, 2, 4, accent);
                fillRect(img, 9, 6, 2, 4, accent);
                setPixel(img, 5, 6, accentLight);
                setPixel(img, 9, 6, accentLight);
                fillRect(img, 7, 7, 2, 2, STEEL_LIGHT);
                setPixel(img, 7, 7, HIGHLIGHT);
                setPixel(img, 8, 8, accentDark);
                // SMD perimeter capacitors
                setPixel(img, 4, 6, COPPER_LIGHT);
                setPixel(img, 11, 6, COPPER_LIGHT);
                setPixel(img, 4, 9, COPPER);
                setPixel(img, 11, 9, COPPER);
            }
            case 5 -> {
                // 4-chiplet MCM + central IO die + photonic violet interconnect bridges
                fillRect(img, 4, 4, 8, 8, STEEL_DARK);
                fillRect(img, 4, 4, 8, 1, accentLight);
                fillRect(img, 5, 5, 6, 6, VOID_DARK);
                // 4 corner compute chiplets
                fillRect(img, 5, 5, 2, 2, accent);
                fillRect(img, 9, 5, 2, 2, accent);
                fillRect(img, 5, 9, 2, 2, accentDark);
                fillRect(img, 9, 9, 2, 2, accentDark);
                setPixel(img, 5, 5, accentLight);
                setPixel(img, 9, 5, accentLight);
                // Cross-bridge + central IO die
                fillRect(img, 7, 5, 2, 6, 0xFF3B1A5C);
                fillRect(img, 5, 7, 6, 2, 0xFF3B1A5C);
                fillRect(img, 7, 7, 2, 2, HIGHLIGHT);
                setPixel(img, 7, 7, accentLight);
            }
            default -> {
                // T6: Flagship crimson exascale 8-tile ring + golden cross rib frame
                fillRect(img, 4, 4, 8, 8, VOID_DARK);
                fillRect(img, 4, 4, 8, 1, GOLD_LIGHT);
                fillRect(img, 4, 11, 8, 1, GOLD_DARK);
                fillRect(img, 4, 4, 1, 8, GOLD);
                fillRect(img, 11, 4, 1, 8, GOLD_DARK);
                // 8 surrounding core tiles
                setPixel(img, 5, 5, accent);
                setPixel(img, 7, 5, accentLight);
                setPixel(img, 8, 5, accent);
                setPixel(img, 10, 5, accent);
                setPixel(img, 5, 10, accentDark);
                setPixel(img, 7, 10, accent);
                setPixel(img, 8, 10, accentDark);
                setPixel(img, 10, 10, accentDark);
                setPixel(img, 5, 7, accent);
                setPixel(img, 5, 8, accentDark);
                setPixel(img, 10, 7, accent);
                setPixel(img, 10, 8, accentDark);
                // Cross rib & radiant central quantum core
                fillRect(img, 6, 7, 4, 2, GOLD);
                fillRect(img, 7, 6, 2, 4, GOLD);
                fillRect(img, 7, 7, 2, 2, accentLight);
                setPixel(img, 7, 7, HIGHLIGHT);
            }
        }
        return img;
    }

    // -------------------------------------------------------------------------
    // 4. Tiered Storage Cells (6) — 14x8 dual-NAND DIMM module (X=1..14, Y=4..11)
    // -------------------------------------------------------------------------
    private static BufferedImage drawStorageCell(int tier) {
        BufferedImage img = blank16();
        int idx = tier - 1;
        int accent = TIER_COLORS[idx];
        int accentLight = TIER_HIGHLIGHTS[idx];
        int accentDark = TIER_SHADOWS[idx];

        int pcb = (tier <= 2) ? PCB_GREEN : ((tier <= 4) ? PCB_TEAL : PCB_DARK);
        int pcbEdge = (tier <= 2) ? PCB_GREEN_DARK : ((tier <= 4) ? ANTHRACITE : VOID_DARK);
        int pcbLit = (tier <= 2) ? PCB_GREEN_LIGHT : ((tier <= 4) ? PCB_TEAL_LIGHT : STEEL_DARK);

        // 14x8 module body (X=1..14, Y=4..11)
        fillRect(img, 1, 4, 14, 7, pcbEdge);
        fillRect(img, 2, 5, 12, 5, pcb);
        // Subtle PCB top bevel + retention rail
        fillRect(img, 2, 4, 12, 1, pcbLit);

        // Transparent side mounting notches on X=1 and X=14
        setPixel(img, 1, 6, TRANSPARENT);
        setPixel(img, 14, 6, TRANSPARENT);
        setPixel(img, 1, 9, TRANSPARENT);
        setPixel(img, 14, 9, TRANSPARENT);

        // Tier-accent top stripe/heatspreader bar along Y=4
        int barStart = (tier <= 2) ? 3 : 2;
        int barW = (tier <= 2) ? 10 : 12;
        fillRect(img, barStart, 4, barW, 1, accent);
        setPixel(img, barStart, 4, accentLight);
        setPixel(img, barStart + barW - 1, 4, accentDark);

        // Gold edge connector fingers along Y=11 with asymmetric key notch (transparent!)
        int notchX = 4 + tier; // migrates smoothly: 5, 6, 7, 8, 9, 10
        for (int x = 2; x <= 13; x++) {
            if (x == notchX) {
                setPixel(img, x, 10, pcbEdge);
                setPixel(img, x, 11, TRANSPARENT);
            } else {
                setPixel(img, x, 11, (x % 2 == 0) ? GOLD_LIGHT : GOLD);
            }
        }
        // Bottom corner chamfers clear
        setPixel(img, 1, 11, TRANSPARENT);
        setPixel(img, 14, 11, TRANSPARENT);

        // NAND flash package layout escalating from 2 chips -> 2 + ctrl -> 4 stacked chips
        if (tier == 1 || tier == 2) {
            // 2 broad NAND packages
            fillRect(img, 3, 6, 4, 3, ANTHRACITE);
            fillRect(img, 9, 6, 4, 3, ANTHRACITE);
            fillRect(img, 4, 7, 2, 1, STEEL_MID);
            fillRect(img, 10, 7, 2, 1, STEEL_MID);
            setPixel(img, 3, 6, STEEL_LIGHT);
            setPixel(img, 9, 6, STEEL_LIGHT);
            if (tier == 2) {
                // Copper micro-controller dot between NANDs
                fillRect(img, 7, 7, 2, 2, COPPER);
                setPixel(img, 7, 7, COPPER_LIGHT);
            }
        } else if (tier == 3 || tier == 4) {
            // 2 dual-stack NAND packages + central controller IC + gold bus traces
            fillRect(img, 2, 6, 4, 3, VOID_DARK);
            fillRect(img, 10, 6, 4, 3, VOID_DARK);
            fillRect(img, 3, 6, 2, 2, STEEL_DARK);
            fillRect(img, 11, 6, 2, 2, STEEL_DARK);
            setPixel(img, 2, 6, accent);
            setPixel(img, 13, 6, accent);
            fillRect(img, 7, 6, 2, 3, SLATE);
            setPixel(img, 7, 7, accentLight);
            setPixel(img, 8, 7, GOLD);
            if (tier == 4) {
                fillRect(img, 3, 8, 2, 1, accent);
                fillRect(img, 11, 8, 2, 1, accent);
            }
        } else {
            // T5 & T6: 4 dense high-density NAND packages + top heatsink accent strip
            fillRect(img, 2, 5, 12, 1, accentDark);
            int[] chipXs = {2, 5, 8, 11};
            for (int c = 0; c < chipXs.length; c++) {
                int cx = chipXs[c];
                fillRect(img, cx, 6, 2, 3, VOID_DARK);
                setPixel(img, cx, 6, (c % 2 == 0) ? accentLight : accent);
                setPixel(img, cx + 1, 7, STEEL_MID);
                setPixel(img, cx, 8, (tier == 6) ? GOLD : accentDark);
            }
            if (tier == 6) {
                setPixel(img, 7, 5, HIGHLIGHT);
                setPixel(img, 8, 5, HIGHLIGHT);
            } else {
                setPixel(img, 4, 5, accentLight);
                setPixel(img, 11, 5, accentLight);
            }
        }
        return img;
    }

    // -------------------------------------------------------------------------
    // 5. Tiered Switch Fabrics (6) — 12x12 crossbar IC (X=2..13, Y=2..13) with bold X lanes
    // -------------------------------------------------------------------------
    private static BufferedImage drawSwitchFabric(int tier) {
        BufferedImage img = blank16();
        int idx = tier - 1;
        int accent = TIER_COLORS[idx];
        int accentLight = TIER_HIGHLIGHTS[idx];
        int accentDark = TIER_SHADOWS[idx];

        // Protruding IC pins around perimeter (total footprint exactly X=2..13, Y=2..13)
        int[] pinCoords = switch (tier) {
            case 1 -> new int[]{4, 7, 11};
            case 2 -> new int[]{4, 6, 9, 11};
            case 3 -> new int[]{4, 6, 8, 9, 11};
            default -> new int[]{4, 5, 7, 8, 10, 11};
        };
        int pinColor = (tier >= 3) ? GOLD : STEEL_LIGHT;
        int pinShade = (tier >= 3) ? GOLD_DARK : STEEL_MID;
        for (int p : pinCoords) {
            int px = Math.min(12, Math.max(3, p));
            setPixel(img, px, 2, pinColor);
            setPixel(img, px, 13, pinShade);
            setPixel(img, 2, px, pinColor);
            setPixel(img, 13, px, pinShade);
        }

        // 10x10 chamfered IC package body (X=3..12, Y=3..12)
        fillRect(img, 4, 3, 8, 10, VOID_DARK);
        fillRect(img, 3, 4, 10, 8, VOID_DARK);
        fillRect(img, 4, 4, 8, 8, (tier >= 4) ? ANTHRACITE : SLATE);

        // Inner bevel rim
        fillRect(img, 4, 4, 8, 1, STEEL_DARK);
        fillRect(img, 4, 4, 1, 8, STEEL_DARK);

        // Bold X-pattern crossbar lanes across the package
        for (int i = 0; i < 8; i++) {
            int x1 = 4 + i;
            int y1 = 4 + i;
            int x2 = 11 - i;
            int col1 = (i < 4) ? accentLight : accent;
            int col2 = (i < 4) ? accent : accentDark;
            setPixel(img, x1, y1, col1);
            setPixel(img, x2, y1, col2);
            // Escalate lane thickness for mid/high tiers
            if (tier >= 3 && i > 0 && i < 7) {
                setPixel(img, x1, y1 + (i < 4 ? 1 : -1), accentDark);
                setPixel(img, x2, y1 + (i < 4 ? 1 : -1), accentDark);
            }
            if (tier >= 5 && i >= 1 && i <= 6) {
                setPixel(img, x1 + (i < 4 ? 1 : -1), y1, accent);
                setPixel(img, x2 + (i < 4 ? -1 : 1), y1, accent);
            }
        }

        // Corner switching ports
        setPixel(img, 4, 4, (tier >= 4) ? HIGHLIGHT : STEEL_LIGHT);
        setPixel(img, 11, 4, accentLight);
        setPixel(img, 4, 11, accent);
        setPixel(img, 11, 11, accentDark);

        // Central crossbar router matrix hub
        fillRect(img, 6, 6, 4, 4, VOID_DARK);
        fillRect(img, 7, 7, 2, 2, accentLight);
        if (tier == 1) {
            setPixel(img, 7, 7, STEEL_LIGHT);
            setPixel(img, 8, 8, STEEL_MID);
        } else if (tier == 2) {
            setPixel(img, 6, 6, COPPER);
            setPixel(img, 9, 9, COPPER_DARK);
            setPixel(img, 7, 7, accentLight);
        } else if (tier == 3) {
            setPixel(img, 6, 6, GOLD);
            setPixel(img, 9, 6, GOLD);
            setPixel(img, 6, 9, GOLD_DARK);
            setPixel(img, 9, 9, GOLD_DARK);
        } else if (tier == 4) {
            setPixel(img, 7, 6, accent);
            setPixel(img, 8, 6, accent);
            setPixel(img, 7, 9, accent);
            setPixel(img, 8, 9, accent);
            setPixel(img, 7, 7, HIGHLIGHT);
        } else if (tier == 5) {
            fillRect(img, 6, 6, 4, 4, accentDark);
            fillRect(img, 7, 7, 2, 2, HIGHLIGHT);
            setPixel(img, 6, 6, accentLight);
            setPixel(img, 9, 9, accentLight);
        } else {
            // T6: radiant crimson/gold diamond matrix core
            fillRect(img, 6, 6, 4, 4, GOLD_DARK);
            setPixel(img, 7, 6, GOLD_LIGHT);
            setPixel(img, 8, 6, GOLD_LIGHT);
            setPixel(img, 6, 7, GOLD_LIGHT);
            setPixel(img, 9, 7, GOLD);
            setPixel(img, 7, 9, GOLD);
            setPixel(img, 8, 9, GOLD_DARK);
            setPixel(img, 7, 7, HIGHLIGHT);
            setPixel(img, 8, 8, accentLight);
        }
        return img;
    }
}
