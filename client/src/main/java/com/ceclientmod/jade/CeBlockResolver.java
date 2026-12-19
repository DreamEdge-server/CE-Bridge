package com.ceclientmod.jade;

import com.ceclientmod.CraftEngineClientModInit;
import com.ceclientmod.cache.BlockStateStringifier;
import com.ceclientmod.cache.CeBlockProbeRegistry;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import snownee.jade.api.BlockAccessor;

/**
 * Resolves the CraftEngine identity of the block Jade is looking at. A probe result always wins because
 * it comes from the server-side block data at that position. Until one arrives, only unambiguous
 * (uniquely mapped) visual states may use the state-keyed sync caches; ambiguous carrier states would
 * otherwise show an arbitrary CraftEngine block's id and icon.
 */
public final class CeBlockResolver {

    private CeBlockResolver() {
    }

    public static Resolved resolve(BlockAccessor accessor) {
        BlockState state = accessor.getBlockState();
        String visualState = BlockStateStringifier.stringify(state);
        boolean candidate = CraftEngineClientModInit.blocks().hasVisual(visualState)
                || CraftEngineClientModInit.blockIcons().hasVisual(visualState);
        boolean ambiguous = CraftEngineClientModInit.blocks().isAmbiguous(visualState)
                || CraftEngineClientModInit.blockIcons().isAmbiguous(visualState);
        String dimension = accessor.getLevel().dimension().identifier().toString();

        var probed = CraftEngineClientModInit.blockProbes()
                .resolve(dimension, accessor.getPosition(), visualState, candidate);
        if (probed.isPresent()) {
            CeBlockProbeRegistry.Result result = probed.get();
            return result.isCe() ? new Resolved(result.ceId(), result.icon()) : null;
        }
        if (!candidate || ambiguous) {
            return null;
        }

        String ceId = CraftEngineClientModInit.blocks().ceIdForVisual(visualState).orElse(null);
        ItemStack icon = CraftEngineClientModInit.blockIcons().iconForVisual(visualState).orElse(null);
        return ceId == null && icon == null ? null : new Resolved(ceId, icon);
    }

    public record Resolved(String ceId, ItemStack icon) {
    }
}
