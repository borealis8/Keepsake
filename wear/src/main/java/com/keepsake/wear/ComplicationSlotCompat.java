package com.keepsake.wear;

import androidx.wear.watchface.ComplicationSlot;
import androidx.wear.watchface.ComplicationSlotsManager;
import androidx.wear.watchface.complications.DefaultComplicationDataSourcePolicy;

/**
 * Refreshes a slot's default source after the face has started.
 *
 * The watchface library has no public API for this: it builds slot defaults once
 * when the face starts. A phone push can add lanes later, and those slots need
 * the host to learn their defaults without restarting the face. These are the
 * library's own update methods, called directly so release shrinking keeps the
 * call valid.
 */
final class ComplicationSlotCompat {
    private ComplicationSlotCompat() {}

    static void setDefaultPolicy(ComplicationSlot slot, DefaultComplicationDataSourcePolicy policy) {
        slot.setDefaultDataSourcePolicy$watchface_release(policy);
        slot.setDefaultDataSourcePolicyDirty$watchface_release(true);
    }

    static void publishComplications(ComplicationSlotsManager manager) {
        manager.onComplicationsUpdated$watchface_release();
    }
}
