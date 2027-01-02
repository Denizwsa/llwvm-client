package wsa.llwvm.utils.packet;

import net.minecraft.network.protocol.Packet;

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;

/**
 * Timestamped queue for incoming packets. Packets are withheld from the vanilla
 * handler and replayed later through {@link PacketUtil#handlePacket(Packet)}.
 */
public final class IncomingPacketQueue {
    public record Snapshot(Packet<?> packet, long timestampMillis) {
    }

    private final ConcurrentLinkedQueue<Snapshot> queue = new ConcurrentLinkedQueue<>();

    public void add(Packet<?> packet) {
        if (packet == null)
            return;
        queue.add(new Snapshot(packet, System.currentTimeMillis()));
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    public int size() {
        return queue.size();
    }

    public Snapshot peek() {
        return queue.peek();
    }

    /** Handles every queued packet matching the filter, in arrival order. */
    public void flushIf(Predicate<Snapshot> filter) {
        if (filter == null || queue.isEmpty())
            return;

        Iterator<Snapshot> iterator = queue.iterator();
        while (iterator.hasNext()) {
            Snapshot snapshot = iterator.next();
            if (!filter.test(snapshot))
                continue;
            iterator.remove();
            PacketUtil.handlePacket(snapshot.packet());
        }
    }

    public void flushAll() {
        flushIf(snapshot -> true);
    }

    /** Drops queued packets without handling them. */
    public void clear() {
        queue.clear();
    }
}
