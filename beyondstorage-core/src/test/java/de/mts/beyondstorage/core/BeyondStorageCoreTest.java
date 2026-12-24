package de.mts.beyondstorage.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeyondStorageCoreTest {
    @Test
    void exposesExpectedModMetadata() {
        assertEquals("beyondstorage", BeyondStorageCore.MOD_ID);
        assertEquals("Beyond Storage", BeyondStorageCore.MOD_NAME);
    }

    @Test
    void bannerContainsModNameAndId() {
        String banner = BeyondStorageCore.banner();
        assertEquals("Beyond Storage (beyondstorage) core initialized", banner);
        assertTrue(banner.contains(BeyondStorageCore.MOD_ID));
        assertTrue(banner.contains(BeyondStorageCore.MOD_NAME));
    }
}
