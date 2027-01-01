package com.ceclientbridge;

import com.ceclientbridge.net.BridgeChannels;
import com.ceclientbridge.protocol.BridgeCapabilities;
import com.ceclientbridge.protocol.BridgeCompatibilityGate;
import com.ceclientbridge.protocol.BridgeHandshake;
import com.ceclientbridge.protocol.BridgeHello;
import com.ceclientbridge.protocol.BridgeHelloCodec;
import com.ceclientbridge.protocol.JadeIconProtocol;
import com.ceclientbridge.protocol.FixedWindowRateLimiter;
import com.ceclientbridge.recipe.RecipeSyncListener;
import com.ceclientbridge.sync.SyncManager;
import com.ceclientbridge.version.BridgeServerTarget;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.item.Item;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Bridges CraftEngine's custom item/block/brewing-recipe registries (public Bukkit API only, no NMS)
 * to any connected client running the companion CraftEngineClientMod, so that mod's JEI/Jade
 * integrations can tell CraftEngine's custom items/blocks apart from vanilla ones.
 */
public final class CraftEngineClientBridge extends JavaPlugin implements Listener, PluginMessageListener {

    private SyncManager syncManager;
    private final BridgeCompatibilityGate compatibilityGate = new BridgeCompatibilityGate();
    private final java.util.concurrent.ConcurrentHashMap<java.util.UUID, FixedWindowRateLimiter> furnitureProbeLimits = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<java.util.UUID, FixedWindowRateLimiter> blockProbeLimits = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        syncManager = new SyncManager(this);

        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.ITEMS);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.BLOCKS);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.BREWING);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.CRAFTING_DISPLAY);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.SMITHING_DISPLAY);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.BLOCK_ICONS);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.FURNITURE_ICON);
        getServer().getMessenger().registerOutgoingPluginChannel(this, BridgeChannels.BLOCK_INFO);
        getServer().getMessenger().registerIncomingPluginChannel(this, BridgeChannels.HELLO, this);
        getServer().getMessenger().registerIncomingPluginChannel(this, BridgeChannels.FURNITURE_PROBE, this);
        getServer().getMessenger().registerIncomingPluginChannel(this, BridgeChannels.BLOCK_PROBE, this);

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new RecipeSyncListener(this, syncManager), this);

        BridgeCommand command = new BridgeCommand(this, syncManager);
        getCommand("cebridge").setExecutor(command);
        getCommand("cebridge").setTabCompleter(command);

        if (getServer().getPluginManager().getPlugin("CraftEngine") != null) {
            syncManager.rebuild();
        } else {
            getLogger().warning("CraftEngine not found - sync payloads will stay empty until it loads and reloads.");
        }
    }

    public SyncManager syncManager() {
        return syncManager;
    }

    /** Client mod says "I'm here" on {@link BridgeChannels#HELLO} right after it registers the channel; push a full sync back. */
    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (BridgeChannels.FURNITURE_PROBE.equals(channel)) {
            handleFurnitureProbe(player, message);
            return;
        }
        if (BridgeChannels.BLOCK_PROBE.equals(channel)) {
            handleBlockProbe(player, message);
            return;
        }
        if (!BridgeChannels.HELLO.equals(channel)) return;
        try {
            BridgeHello clientHello = BridgeHelloCodec.decode(message);
            BridgeHello serverHello = new BridgeHello(
                    com.ceclientbridge.protocol.BridgeProtocol.CURRENT_VERSION,
                    BridgeServerTarget.minecraftTarget(),
                    BridgeCapabilities.ALL
            );
            var negotiation = BridgeHandshake.negotiate(serverHello, clientHello);
            if (!negotiation.accepted()) {
                compatibilityGate.clear(player.getUniqueId());
                getLogger().warning("Rejected CraftEngine client bridge from " + player.getName() + ": " + negotiation.reason());
                return;
            }
        } catch (IllegalArgumentException invalidHello) {
            getLogger().warning("Rejected malformed CraftEngine client bridge hello from " + player.getName()
                    + ": " + invalidHello.getMessage());
            compatibilityGate.clear(player.getUniqueId());
            return;
        }
        compatibilityGate.markCompatible(player.getUniqueId());
        pushAllTo(player);
    }

    private void handleFurnitureProbe(Player player, byte[] message) {
        if (!compatibilityGate.isCompatible(player.getUniqueId())
                || !player.getListeningPluginChannels().contains(BridgeChannels.FURNITURE_ICON)) {
            return;
        }
        FixedWindowRateLimiter limiter = furnitureProbeLimits.computeIfAbsent(
                player.getUniqueId(), ignored -> new FixedWindowRateLimiter(10, 1_000L));
        if (!limiter.tryAcquire(System.currentTimeMillis())) return;
        JadeIconProtocol.FurnitureProbe probe;
        try {
            probe = JadeIconProtocol.decodeFurnitureProbe(message);
        } catch (IllegalArgumentException malformed) {
            getLogger().warning("Rejected malformed Jade furniture probe from " + player.getName() + ": " + malformed.getMessage());
            return;
        }

        JadeIconProtocol.FurnitureIcon response = resolveFurnitureIcon(player, probe);
        long responseGeneration = (syncManager.generation() << 32) | (probe.requestId() & 0xFFFFFFFFL);
        BridgeChannels.send(this, player, BridgeChannels.FURNITURE_ICON, responseGeneration,
                JadeIconProtocol.encodeFurnitureIcon(response));
    }

    private JadeIconProtocol.FurnitureIcon resolveFurnitureIcon(Player player, JadeIconProtocol.FurnitureProbe probe) {
        try {
            net.minecraft.world.entity.Entity handle = ((CraftPlayer) player).getHandle().level().getEntity(probe.entityId());
            if (handle == null) {
                return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), "", new byte[0]);
            }
            org.bukkit.entity.Entity target = handle.getBukkitEntity();
            if (!Bukkit.isOwnedByCurrentRegion(target)) {
                // Folia: another region owns this entity, and CraftEntity#getHandle throws
                // "Accessing entity state off owning region's thread" for it - report "no icon" instead.
                return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), "", new byte[0]);
            }
            if (target.getWorld() != player.getWorld()
                    || target.getLocation().distanceSquared(player.getLocation()) > 64.0) {
                return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), "", new byte[0]);
            }
            BukkitFurniture furniture = CraftEngineFurniture.getLoadedFurnitureByMetaEntity(target);
            if (furniture == null) furniture = CraftEngineFurniture.getLoadedFurnitureByCollider(target);
            if (furniture == null) furniture = CraftEngineFurniture.getLoadedFurnitureBySeat(target);
            if (furniture == null || !containsEntityId(furniture, probe.entityId())) {
                return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), "", new byte[0]);
            }
            Item source = furniture.sourceItem();
            if (source == null || source.isEmpty()) source = furniture.buildNewFurnitureItem();
            if (source == null || source.isEmpty() || !(source.platformItem() instanceof ItemStack stack)) {
                return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), "", new byte[0]);
            }
            ItemStack clientStack = SyncManager.toClientBoundStack(stack.clone());
            return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), furniture.id().asString(),
                    SyncManager.encodeItemAppearance(clientStack));
        } catch (Throwable t) {
            getLogger().log(java.util.logging.Level.WARNING, "Failed to resolve CraftEngine furniture icon for " + player.getName(), t);
            return new JadeIconProtocol.FurnitureIcon(probe.requestId(), probe.entityId(), "", new byte[0]);
        }
    }

    /**
     * Jade block identity probe. The vanilla-protocol carrier block state is not unique (many
     * CraftEngine blocks share one state, and a block's state may be remapped on the way to the
     * client), so the client asks by position instead of trusting its state-keyed cache. The reply
     * carries the authoritative CraftEngine block id and that block's client-bound item appearance.
     */
    private void handleBlockProbe(Player player, byte[] message) {
        if (!compatibilityGate.isCompatible(player.getUniqueId())
                || !player.getListeningPluginChannels().contains(BridgeChannels.BLOCK_INFO)) {
            return;
        }
        FixedWindowRateLimiter limiter = blockProbeLimits.computeIfAbsent(
                player.getUniqueId(), ignored -> new FixedWindowRateLimiter(30, 1_000L));
        if (!limiter.tryAcquire(System.currentTimeMillis())) return;
        JadeIconProtocol.BlockProbe probe;
        try {
            probe = JadeIconProtocol.decodeBlockProbe(message);
        } catch (IllegalArgumentException malformed) {
            getLogger().warning("Rejected malformed Jade block probe from " + player.getName() + ": " + malformed.getMessage());
            return;
        }
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            resolveBlockProbe(player, probe);
        } else {
            player.getScheduler().run(this, task -> resolveBlockProbe(player, probe), null);
        }
    }

    private void resolveBlockProbe(Player player, JadeIconProtocol.BlockProbe probe) {
        String ceId = "";
        byte[] appearance = new byte[0];
        try {
            if (player.isOnline()) {
                World world = player.getWorld();
                if (probe.y() >= world.getMinHeight() && probe.y() < world.getMaxHeight()) {
                    Location location = new Location(world, probe.x(), probe.y(), probe.z());
                    if (Bukkit.isOwnedByCurrentRegion(location)
                            && world.isChunkLoaded(probe.x() >> 4, probe.z() >> 4)
                            && player.getLocation().distanceSquared(location) <= 4096.0) {
                        Block block = world.getBlockAt(probe.x(), probe.y(), probe.z());
                        ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(block);
                        if (state != null) {
                            BlockDefinition definition = state.owner().value();
                            if (definition != null) {
                                ceId = definition.id().asString();
                                byte[] appearanceBytes = syncManager.blockAppearances().get(ceId);
                                if (appearanceBytes != null) {
                                    appearance = appearanceBytes;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            getLogger().log(java.util.logging.Level.WARNING, "Failed to resolve CraftEngine block probe for " + player.getName(), t);
        }
        long responseGeneration = (syncManager.generation() << 32) | (probe.requestId() & 0xFFFFFFFFL);
        BridgeChannels.send(this, player, BridgeChannels.BLOCK_INFO, responseGeneration,
                JadeIconProtocol.encodeBlockInfo(new JadeIconProtocol.BlockInfo(probe.requestId(), ceId, appearance)));
    }

    private static boolean containsEntityId(BukkitFurniture furniture, int entityId) {
        if (furniture.entityId() == entityId) return true;
        for (int candidate : furniture.interactableEntityIds()) {
            if (candidate == entityId) return true;
        }
        for (int candidate : furniture.colliderEntityIds()) {
            if (candidate == entityId) return true;
        }
        return false;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // sendPluginMessage silently no-ops until the client's channel-registration packet reaches the
        // server (getListeningPluginChannels() is still empty at PlayerJoinEvent) - delay a moment so it
        // has time to arrive. The client-side HELLO handshake (onPluginMessageReceived above) is the
        // primary trigger. The gate below prevents this fallback from sending before compatibility is
        // established. Folia has no main thread, so the fallback delay is scheduled on the player's own
        // EntityScheduler; on Paper this is the main thread.
        Player player = event.getPlayer();
        compatibilityGate.clear(player.getUniqueId());
        player.getScheduler().runDelayed(this, task -> pushAllTo(player), null, 40L);
    }

    @EventHandler
    public void onCraftEngineReload(CraftEngineReloadEvent event) {
        // CraftEngine fires this event from its own sync executor (global region tick thread on Folia,
        // main thread on Paper), so this rebuild is always on the tick thread its registries require.
        syncManager.rebuild();
        for (Player player : getServer().getOnlinePlayers()) {
            pushAllTo(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        compatibilityGate.clear(event.getPlayer().getUniqueId());
        furnitureProbeLimits.remove(event.getPlayer().getUniqueId());
        blockProbeLimits.remove(event.getPlayer().getUniqueId());
    }

    /** Pushes the full sync to one player. Runs inline when already on that player's owning thread - always
     *  true on Paper's main thread and on Folia when called from that player's region thread - and otherwise
     *  hops onto it, which is what the cross-player fan-outs need: on Folia the thread that triggers those
     *  (the global region tick thread on a CraftEngine reload, the console/RCON thread on /cebridge resync)
     *  owns none of the players. */
    public void pushAllTo(Player player) {
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            pushAllToOwned(player);
            return;
        }
        player.getScheduler().run(this, task -> pushAllToOwned(player), null);
    }

    private void pushAllToOwned(Player player) {
        if (!compatibilityGate.isCompatible(player.getUniqueId())) {
            return;
        }
        long generation = syncManager.generation();
        BridgeChannels.send(this, player, BridgeChannels.ITEMS, generation, syncManager.itemsPayload());
        BridgeChannels.send(this, player, BridgeChannels.BLOCKS, generation, syncManager.blocksPayload());
        BridgeChannels.send(this, player, BridgeChannels.BREWING, generation, syncManager.brewingPayload());
        BridgeChannels.send(this, player, BridgeChannels.CRAFTING_DISPLAY, generation, syncManager.craftingDisplayPayload());
        BridgeChannels.send(this, player, BridgeChannels.SMITHING_DISPLAY, generation, syncManager.smithingDisplayPayload());
        if (player.getListeningPluginChannels().contains(BridgeChannels.BLOCK_ICONS)) {
            BridgeChannels.send(this, player, BridgeChannels.BLOCK_ICONS, generation, syncManager.blockIconsPayload());
        }
    }
}
