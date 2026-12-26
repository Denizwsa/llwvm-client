package wsa.llwvm.events.features;

import wsa.llwvm.events.EventArgument;
import wsa.llwvm.events.EventListener;
import java.util.Objects;

public class BlockEdgeEvent extends EventArgument {

    public BlockEdgeEvent() {
    }

    @Override
    public void call(EventListener listener) {
        Objects.requireNonNull(listener).onBlockEdge(this);
    }
}