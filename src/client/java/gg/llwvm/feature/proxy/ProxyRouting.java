package gg.llwvm.feature.proxy;

import io.netty.channel.DefaultChannelPromise;
import io.netty.handler.proxy.ProxyHandler;
import java.lang.ref.WeakReference;
import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.Connection;
import net.minecraft.server.network.EventLoopGroupHolder;

/**
 * Per-connection proxy routing state shared between the vanilla connect call,
 * the vanilla channel initializer (so ViaFabricPlus injections stay active)
 * and the retry/fallback coordinator.
 */
public final class ProxyRouting {
    public static final class Route {
        private final WeakReference<Connection> connection;
        public final InetSocketAddress address;
        public final EventLoopGroupHolder groupHolder;
        public final List<ProxyEntry> candidates;
        public final boolean allowDirect;
        public int index;
        public boolean direct;
        public boolean rawCall;
        public DefaultChannelPromise wrapper;

        private Route(Connection connection, InetSocketAddress address, EventLoopGroupHolder groupHolder,
                      List<ProxyEntry> candidates, boolean allowDirect) {
            this.connection = new WeakReference<>(connection);
            this.address = address;
            this.groupHolder = groupHolder;
            this.candidates = candidates;
            this.allowDirect = allowDirect;
        }

        public Connection connection() {
            return connection.get();
        }

        public ProxyHandler currentHandler() {
            if (direct || index < 0 || index >= candidates.size())
                return null;
            ProxyEntry entry = candidates.get(index);
            return entry == null ? null : entry.createHandler();
        }
    }

    private static final Map<Connection, Route> ROUTES = Collections.synchronizedMap(new WeakHashMap<>());

    private ProxyRouting() {
    }

    public static Route get(Connection connection) {
        if (connection == null)
            return null;
        synchronized (ROUTES) {
            return ROUTES.get(connection);
        }
    }

    public static Route begin(Connection connection, InetSocketAddress address, EventLoopGroupHolder groupHolder,
                              List<ProxyEntry> candidates, boolean allowDirect) {
        Route route = new Route(connection, address, groupHolder, candidates, allowDirect);
        synchronized (ROUTES) {
            ROUTES.put(connection, route);
        }
        return route;
    }

    public static void remove(Connection connection) {
        if (connection == null)
            return;
        synchronized (ROUTES) {
            ROUTES.remove(connection);
        }
    }
}
