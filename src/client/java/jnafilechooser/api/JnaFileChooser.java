package jnafilechooser.api;

import java.io.File;

/** Minimal stand-in for the JNA file chooser dependency. */
public class JnaFileChooser {
   private String title = "";
   private File selected;

   public void addFilter(String name, String[] extensions) {
   }

   public void setMultiSelectionEnabled(boolean enabled) {
   }

   public void setTitle(String title) {
      this.title = title;
   }

   public boolean showOpenDialog(Object parent) {
      return false;
   }

   public File getSelectedFile() {
      return this.selected;
   }
}
