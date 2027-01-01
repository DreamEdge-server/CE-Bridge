package com.ceclientmod.cache;

import com.ceclientbridge.protocol.JadeIconProtocol;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Exact inventory-item icons for CraftEngine blocks, keyed by their client-visible block state. */
public final class CeBlockIconRegistry {
    private final Map<String, ItemStack> byVisualState = new HashMap<>();
    private final Set<String> ambiguousVisuals = new HashSet<>();

    public void readFrom(byte[] payload) throws IOException {
        Map<String, ItemStack> fresh = new HashMap<>();
        Set<String> freshAmbiguous = new HashSet<>();
        for (JadeIconProtocol.BlockIcon icon : JadeIconProtocol.decodeBlockIcons(payload)) {
            ItemStack stack = CeItemRegistry.readAppearance(
                    new DataInputStream(new ByteArrayInputStream(icon.appearance())));
            ItemStack previous = fresh.put(icon.visualState(), stack);
            if (previous != null && !ItemStack.matches(previous, stack)) {
                freshAmbiguous.add(icon.visualState());
            }
        }
        byVisualState.clear();
        byVisualState.putAll(fresh);
        ambiguousVisuals.clear();
        ambiguousVisuals.addAll(freshAmbiguous);
    }

    public Optional<ItemStack> iconFor(BlockState state) {
        return iconForVisual(BlockStateStringifier.stringify(state));
    }

    public Optional<ItemStack> iconForVisual(String visualState) {
        ItemStack stack = byVisualState.get(visualState);
        return stack == null ? Optional.empty() : Optional.of(stack);
    }

    public boolean hasVisual(String visualState) {
        return byVisualState.containsKey(visualState);
    }

    /** True when multiple different item appearances were published for this visual state. */
    public boolean isAmbiguous(String visualState) {
        return ambiguousVisuals.contains(visualState);
    }

    public void clear() {
        byVisualState.clear();
        ambiguousVisuals.clear();
    }
}
