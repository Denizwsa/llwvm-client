package wsa.llwvm.events.features;

import wsa.llwvm.events.EventArgument;
import wsa.llwvm.events.EventListener;
import java.util.Objects;
import net.minecraft.world.entity.Entity;

public class AttackEvent extends EventArgument {
    public final Entity entity;

    public AttackEvent(Entity entity) {
        this.entity = entity;
    }

    @Override
    public void call(EventListener listener) {
        Objects.requireNonNull(listener).onAttack(this);
    }
}