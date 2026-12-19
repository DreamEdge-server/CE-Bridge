package com.ceclientmod.cache;

import net.minecraft.world.level.block.state.BlockState;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Client-side cache mapping a CraftEngine block's *visual* (disguise) blockstate string - what any
 * vanilla-protocol client, including us, actually receives in chunk data - back to its real CraftEngine id.
 * Built from the server's {@code ceclientbridge:blocks} sync. See CraftEngineClientBridge's SyncManager
 * for how the visual string is produced server-side (ImmutableBlockState#visualBlockState#getAsString()).
 *
 * <p>A visual state is not always unique: many CraftEngine blocks/states share the same client-visible
 * carrier state (for example dozens of blocks on {@code minecraft:barrier}). Such a state is marked
 * ambiguous and must not be treated as the definitive identity of the block the player is looking at;
 * Jade falls back to an on-demand position probe for those states instead.</p>
 */
public final class CeBlockRegistry {

    private final Map<String, String> visualToCeId = new HashMap<>();
    private final Set<String> ambiguousVisuals = new HashSet<>();

    public void readFrom(DataInputStream in) throws IOException {
        Map<String, String> fresh = new HashMap<>();
        Set<String> freshAmbiguous = new HashSet<>();
        int count = in.readInt();
        for (int i = 0; i < count; i++) {
            String ceId = in.readUTF();
            String visual = in.readUTF();
            String previous = fresh.put(visual, ceId);
            if (previous != null && !previous.equals(ceId)) {
                freshAmbiguous.add(visual);
            }
        }
        visualToCeId.clear();
        visualToCeId.putAll(fresh);
        ambiguousVisuals.clear();
        ambiguousVisuals.addAll(freshAmbiguous);
    }

    public Optional<String> ceIdFor(BlockState state) {
        return ceIdForVisual(BlockStateStringifier.stringify(state));
    }

    public Optional<String> ceIdForVisual(String visualState) {
        return Optional.ofNullable(visualToCeId.get(visualState));
    }

    public boolean hasVisual(String visualState) {
        return visualToCeId.containsKey(visualState);
    }

    /** True when multiple distinct CraftEngine block ids were published for this visual state. */
    public boolean isAmbiguous(String visualState) {
        return ambiguousVisuals.contains(visualState);
    }
}
