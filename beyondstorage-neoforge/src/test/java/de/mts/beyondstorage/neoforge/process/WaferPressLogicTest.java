package de.mts.beyondstorage.neoforge.process;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaferPressLogicTest {
    private static final Path RECIPE_DIR = Path.of("src/generated/resources/data/beyondstorage/recipe/wafer_pressing");

    @Test
    void validatesOnlyFourDieMasksAndProtectsMaskFromAutomationAndBreakDrop() {
        assertTrue(WaferPressLogic.isValidMaskId(Identifier.parse("beyondstorage:die_mask_logic")));
        assertTrue(WaferPressLogic.isValidMaskId(Identifier.parse("beyondstorage:die_mask_memory")));
        assertTrue(WaferPressLogic.isValidMaskId(Identifier.parse("beyondstorage:die_mask_compute")));
        assertTrue(WaferPressLogic.isValidMaskId(Identifier.parse("beyondstorage:die_mask_optic")));

        assertFalse(WaferPressLogic.isValidMaskId(Identifier.parse("beyondstorage:silicon_wafer")));
        assertFalse(WaferPressLogic.isValidMaskId(Identifier.parse("minecraft:diamond")));
        assertFalse(WaferPressLogic.isValidMaskId(null));

        // Slot 0 (mask) is never insertable/extractable by automation and never dropped separately on break
        assertFalse(WaferPressLogic.canAutomationInsert(WaferPressLogic.SLOT_MASK));
        assertFalse(WaferPressLogic.canAutomationExtract(WaferPressLogic.SLOT_MASK));
        assertFalse(WaferPressLogic.shouldDropOnBreak(WaferPressLogic.SLOT_MASK));

        // Slots 1..2 insert-only; Slot 3 extract-only; Slots 1..3 drop on break
        assertTrue(WaferPressLogic.canAutomationInsert(WaferPressLogic.SLOT_PRIMARY));
        assertTrue(WaferPressLogic.canAutomationInsert(WaferPressLogic.SLOT_SECONDARY));
        assertFalse(WaferPressLogic.canAutomationExtract(WaferPressLogic.SLOT_PRIMARY));
        assertFalse(WaferPressLogic.canAutomationExtract(WaferPressLogic.SLOT_SECONDARY));

        assertFalse(WaferPressLogic.canAutomationInsert(WaferPressLogic.SLOT_OUTPUT));
        assertTrue(WaferPressLogic.canAutomationExtract(WaferPressLogic.SLOT_OUTPUT));
        assertTrue(WaferPressLogic.shouldDropOnBreak(WaferPressLogic.SLOT_PRIMARY));
        assertTrue(WaferPressLogic.shouldDropOnBreak(WaferPressLogic.SLOT_SECONDARY));
        assertTrue(WaferPressLogic.shouldDropOnBreak(WaferPressLogic.SLOT_OUTPUT));

        assertEquals(WaferPressLogic.SLOT_PRIMARY, WaferPressLogic.mapExternalIndexToInternalSlot(0));
        assertEquals(WaferPressLogic.SLOT_SECONDARY, WaferPressLogic.mapExternalIndexToInternalSlot(1));
        assertEquals(WaferPressLogic.SLOT_OUTPUT, WaferPressLogic.mapExternalIndexToInternalSlot(2));
        assertEquals(-1, WaferPressLogic.mapExternalIndexToInternalSlot(3));
    }

    @Test
    void feScalingAndPlungerKinematicsMatchSpec() {
        assertEquals(4_000, WaferPressLogic.computeEffectiveFe(4_000, 1.0));
        assertEquals(8_000, WaferPressLogic.computeEffectiveFe(4_000, 2.0));
        assertEquals(1, WaferPressLogic.computeEffectiveFe(4_000, 0.0));
        assertEquals(100, WaferPressLogic.computeFePerTick(4_000, 40));
        assertEquals(34, WaferPressLogic.computeFePerTick(100, 3));

        assertEquals(0.0f, WaferPressLogic.computePlungerDescentProgress(0.0f), 1e-4f);
        assertEquals(1.0f, WaferPressLogic.computePlungerDescentProgress(0.5f), 1e-4f);
        assertEquals(0.0f, WaferPressLogic.computePlungerDescentProgress(1.0f), 1e-4f);
    }

    @Test
    void simulatesAllGeneratedWaferPressingRecipesWithoutConsumingMask() throws IOException {
        assertTrue(Files.isDirectory(RECIPE_DIR), "Generated wafer_pressing recipe directory missing");
        List<Path> recipeFiles;
        try (Stream<Path> s = Files.list(RECIPE_DIR)) {
            recipeFiles = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertEquals(6, recipeFiles.size(), "Expected all 6 generated wafer_pressing recipes");

        for (Path file : recipeFiles) {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            WaferPressLogic.RecipeSpec spec = parseRecipe(json);
            assertTrue(WaferPressLogic.isValidMaskId(spec.maskId()),
                    "Invalid mask in " + file.getFileName() + ": " + spec.maskId());

            WaferPressLogic.PressSimState state = new WaferPressLogic.PressSimState();
            state.maskId = spec.maskId();
            state.primaryId = spec.inputId();
            state.primaryCount = spec.inputCount();
            state.secondaryId = spec.secondaryId();
            state.secondaryCount = spec.secondaryCount();
            state.fluidId = spec.fluidId();
            state.fluidAmountMb = spec.fluidAmountMb();
            state.storedFe = WaferPressLogic.ENERGY_CAPACITY_FE;

            // Run full recipe
            for (int t = 0; t < spec.ticks(); t++) {
                state.step(spec, 1.0);
            }
            assertEquals(spec.maskId(), state.maskId, "Mask MUST NOT be consumed for " + file.getFileName());
            assertEquals(spec.resultId(), state.outputId);
            assertEquals(spec.resultCount(), state.outputCount);
            assertEquals(0, state.primaryCount);
            assertEquals(0, state.secondaryCount);
            assertEquals(0, state.fluidAmountMb);
            assertEquals(0, state.progress);
        }
    }

    @Test
    void handlesStallsAndProgressResetOnMissingInputs() {
        WaferPressLogic.RecipeSpec spec = new WaferPressLogic.RecipeSpec(
                Identifier.parse("beyondstorage:die_mask_logic"),
                Identifier.parse("beyondstorage:silicon_wafer"), 1,
                null, 0,
                DripArrayLogic.LIQUID_MONOSILICON_ID, 250,
                Identifier.parse("beyondstorage:logic_die"), 1,
                400, 4
        );

        WaferPressLogic.PressSimState state = new WaferPressLogic.PressSimState();
        state.maskId = spec.maskId();
        state.primaryId = spec.inputId();
        state.primaryCount = 1;
        state.fluidId = spec.fluidId();
        state.fluidAmountMb = 250;
        state.storedFe = 200; // Enough for 2 ticks (100 FE/t)

        state.step(spec, 1.0);
        state.step(spec, 1.0);
        assertEquals(2, state.progress);
        assertEquals(WaferPressLogic.STATUS_PRESSING, state.status);

        // Power depleted -> STATUS_NO_POWER, progress preserved
        state.step(spec, 1.0);
        assertEquals(WaferPressLogic.STATUS_NO_POWER, state.status);
        assertFalse(state.working);
        assertEquals(2, state.progress);

        // Output full -> STATUS_OUTPUT_FULL
        state.storedFe = 1_000;
        state.outputId = spec.resultId();
        state.outputCount = 64;
        state.step(spec, 1.0);
        assertEquals(WaferPressLogic.STATUS_OUTPUT_FULL, state.status);
        assertFalse(state.working);

        // Removing mask resets progress to 0 and returns to IDLE
        state.outputId = null;
        state.outputCount = 0;
        state.maskId = null;
        state.step(spec, 1.0);
        assertEquals(WaferPressLogic.STATUS_IDLE, state.status);
        assertEquals(0, state.progress);
        assertNull(state.outputId);
    }

    private static WaferPressLogic.RecipeSpec parseRecipe(JsonObject json) {
        Identifier mask = parseIngredientId(json.get("mask"));
        JsonObject inputObj = json.getAsJsonObject("input");
        Identifier inputId = parseIngredientId(inputObj.has("ingredient") ? inputObj.get("ingredient") : inputObj);
        int inputCount = inputObj.has("count") ? inputObj.get("count").getAsInt() : 1;

        Identifier secId = null;
        int secCount = 0;
        if (json.has("secondary")) {
            JsonObject secObj = json.getAsJsonObject("secondary");
            secId = parseIngredientId(secObj.has("ingredient") ? secObj.get("ingredient") : secObj);
            secCount = secObj.has("count") ? secObj.get("count").getAsInt() : 1;
        }

        Identifier fluidId = null;
        int fluidAmt = 0;
        if (json.has("fluid")) {
            JsonObject flObj = json.getAsJsonObject("fluid");
            String fid = flObj.has("id") ? flObj.get("id").getAsString() : flObj.get("fluid").getAsString();
            fluidId = Identifier.parse(fid);
            fluidAmt = flObj.get("amount").getAsInt();
        }

        JsonObject resObj = json.getAsJsonObject("result");
        String rid = resObj.has("id") ? resObj.get("id").getAsString() : resObj.get("item").getAsString();
        Identifier resultId = Identifier.parse(rid);
        int resultCount = resObj.has("count") ? resObj.get("count").getAsInt() : 1;

        int fe = json.has("fe") ? json.get("fe").getAsInt() : 0;
        int ticks = json.has("ticks") ? json.get("ticks").getAsInt() : 20;
        return new WaferPressLogic.RecipeSpec(mask, inputId, inputCount, secId, secCount, fluidId, fluidAmt, resultId, resultCount, fe, ticks);
    }

    private static Identifier parseIngredientId(com.google.gson.JsonElement el) {
        if (el.isJsonPrimitive()) {
            return Identifier.parse(el.getAsString());
        }
        JsonObject obj = el.getAsJsonObject();
        if (obj.has("item")) {
            return Identifier.parse(obj.get("item").getAsString());
        }
        if (obj.has("id")) {
            return Identifier.parse(obj.get("id").getAsString());
        }
        throw new IllegalArgumentException("Unsupported ingredient JSON: " + el);
    }
}
