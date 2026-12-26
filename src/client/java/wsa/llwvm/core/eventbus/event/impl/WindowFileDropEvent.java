package wsa.llwvm.core.eventbus.event.impl;

import wsa.llwvm.core.eventbus.event.AbstractEvent;

public final class WindowFileDropEvent extends AbstractEvent {
   private final String[] files;

   public String[] getFiles() {
      return this.files;
   }

   public WindowFileDropEvent(String[] files) {
      this.files = files;
   }
}
