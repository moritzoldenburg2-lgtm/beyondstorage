package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.neoforge.runtime.RackDirectInteractionService.KvmInteractionAction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RackKvmInteractionTest {
    @Test
    void kvmFrontFaceInteractionsMatchDeployOpenFoldAndExtractRules() {
        RackState rack = new RackState(1L);
        assertTrue(rack.place(4, RackModuleSpec.terminal(10L, 1, 15, 5, 5)));
        assertTrue(rack.place(0, RackModuleSpec.cooling(11L, 2, 250, 40)));

        int retractedMask = 0;
        int deployedMask = 1 << 4;

        // Retracted rack_terminal: right-click deploys & opens terminal
        assertEquals(KvmInteractionAction.DEPLOY_AND_OPEN_TERMINAL,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, retractedMask, 4, false));

        // Deployed rack_terminal: right-click opens terminal
        assertEquals(KvmInteractionAction.OPEN_TERMINAL,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, deployedMask, 4, false));

        // Deployed rack_terminal: shift-right-click folds KVM (must NOT extract module)
        assertEquals(KvmInteractionAction.FOLD_KVM,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, deployedMask, 4, true));
        assertNotNull(rack.getModuleAtBaseU(4));

        // Retracted rack_terminal: shift-right-click extracts module
        assertEquals(KvmInteractionAction.EXTRACT_MODULE,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, retractedMask, 4, true));

        // Non-KVM module: shift-right-click extracts, plain right-click opens rack GUI (NONE)
        assertEquals(KvmInteractionAction.EXTRACT_MODULE,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, retractedMask, 0, true));
        assertEquals(KvmInteractionAction.NONE,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, retractedMask, 0, false));

        // Empty slot: NONE
        assertEquals(KvmInteractionAction.NONE,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, retractedMask, 10, false));
        assertEquals(KvmInteractionAction.NONE,
                RackDirectInteractionService.resolveFrontEmptyHandInteraction(rack, retractedMask, 10, true));
    }
}
