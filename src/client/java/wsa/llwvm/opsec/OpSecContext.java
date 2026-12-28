package wsa.llwvm.opsec;

/** ThreadLocal tracking for network packet decoding. */
public final class OpSecContext {
    private OpSecContext() {}

    private static final ThreadLocal<Boolean> DECODING_PACKET = ThreadLocal.withInitial(() -> false);

    public static boolean isDecodingPacket() {
        return DECODING_PACKET.get();
    }

    public static void setDecodingPacket(boolean value) {
        DECODING_PACKET.set(value);
    }
}
