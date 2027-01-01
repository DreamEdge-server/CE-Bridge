package com.ceclientmod.cache;

import com.ceclientbridge.protocol.JadeIconProtocol;
import com.ceclientmod.net.BlockProbePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * On-demand Jade block identity, keyed by dimension + position + visual state. The visual block state a
 * vanilla-protocol client sees is not unique (CraftEngine maps many blocks onto the same carrier state),
 * so Jade asks the server which real CraftEngine block actually occupies the targeted position.
 * Results are cached briefly and refreshed in the background; stale results stay visible while a
 * refresh is in flight, so the tooltip never regresses to the wrong identity.
 */
public final class CeBlockProbeRegistry {
    private static final long CACHE_TTL_NANOS = 1_000_000_000L;
    private static final long REQUEST_TIMEOUT_NANOS = 2_000_000_000L;
    private static final long MIN_SEND_INTERVAL_NANOS = 50_000_000L;
    private static final int MAX_ENTRIES = 4096;

    private final Map<Key, Entry> entries = new HashMap<>();
    private final Map<Key, Pending> pending = new HashMap<>();
    private final Map<Integer, Key> requests = new HashMap<>();
    private int nextRequestId;
    private long lastSendNanos;

    public synchronized Optional<Result> resolve(String dimension, BlockPos pos, String visualState, boolean candidate) {
        long now = System.nanoTime();
        Key key = new Key(dimension, pos.asLong(), visualState);
        Entry entry = entries.get(key);
        if (entry != null) {
            if (now - entry.checkedAt >= CACHE_TTL_NANOS) {
                request(key, pos, now);
            }
            return Optional.of(entry.result);
        }
        if (candidate) {
            request(key, pos, now);
        }
        return Optional.empty();
    }

    private void request(Key key, BlockPos pos, long now) {
        Pending inFlight = pending.get(key);
        if (inFlight != null) {
            if (now - inFlight.requestedAt < REQUEST_TIMEOUT_NANOS) return;
            pending.remove(key);
            requests.remove(inFlight.requestId);
        }
        if (now - lastSendNanos < MIN_SEND_INTERVAL_NANOS) return;
        if (!ClientPlayNetworking.canSend(BlockProbePayload.TYPE)) return;

        if (entries.size() >= MAX_ENTRIES) {
            long cutoff = now - 10 * CACHE_TTL_NANOS;
            entries.entrySet().removeIf(entry -> entry.getValue().checkedAt < cutoff);
            if (entries.size() >= MAX_ENTRIES) entries.clear();
        }

        int requestId = nextRequestId++ & Integer.MAX_VALUE;
        lastSendNanos = now;
        pending.put(key, new Pending(requestId, now));
        requests.put(requestId, key);
        try {
            ClientPlayNetworking.send(new BlockProbePayload(requestId, pos.getX(), pos.getY(), pos.getZ()));
        } catch (RuntimeException sendFailed) {
            pending.remove(key);
            requests.remove(requestId);
        }
    }

    public synchronized void accept(byte[] payload) throws IOException {
        JadeIconProtocol.BlockInfo info;
        try {
            info = JadeIconProtocol.decodeBlockInfo(payload);
        } catch (IllegalArgumentException invalid) {
            return;
        }
        Key key = requests.remove(info.requestId());
        if (key == null) return;
        pending.remove(key);

        Result result;
        if (info.ceId().isEmpty()) {
            result = Result.NOT_CE;
        } else {
            ItemStack icon = null;
            if (info.appearance().length > 0) {
                icon = CeItemRegistry.readAppearance(
                        new DataInputStream(new ByteArrayInputStream(info.appearance())));
            }
            result = new Result(info.ceId(), icon);
        }
        entries.put(key, new Entry(result, System.nanoTime()));
    }

    public synchronized void clear() {
        entries.clear();
        pending.clear();
        requests.clear();
        lastSendNanos = 0L;
    }

    public record Key(String dimension, long packedPos, String visualState) {
    }

    public record Result(String ceId, ItemStack icon) {
        public static final Result NOT_CE = new Result("", null);

        public boolean isCe() {
            return !ceId.isEmpty();
        }
    }

    private record Entry(Result result, long checkedAt) {
    }

    private record Pending(int requestId, long requestedAt) {
    }
}
