package wsa.llwvm.core.eventbus.event.impl.game;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class GameServerConnectionEvent extends AbstractEvent {
   private final String hostName;
   private final int port;

   public GameServerConnectionEvent(String hostName, int port) {
      this.hostName = hostName;
      this.port = port;
   }

   public String getHostName() {
      return this.hostName;
   }

   public int getPort() {
      return this.port;
   }
}
