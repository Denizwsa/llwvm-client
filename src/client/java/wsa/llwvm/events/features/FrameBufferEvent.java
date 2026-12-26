package wsa.llwvm.events.features;

import wsa.llwvm.events.EventArgument;
import wsa.llwvm.events.EventListener;

import java.util.Objects;

public class FrameBufferEvent extends EventArgument {

    @Override
    public void call(EventListener listener) {
        Objects.requireNonNull(listener).onFrameBuffer(this);
    }
}
