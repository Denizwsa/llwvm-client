package wsa.llwvm.util.browser;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.Locale;

public final class BrowserUtil {
   private static final String USERNAME = System.getProperty("user.name");
   private static final BrowserUtil.Browser[] BROWSERS = new BrowserUtil.Browser[]{
      new BrowserUtil.Browser("helium", "--incognito"),
      new BrowserUtil.Browser("C:\\Users\\" + USERNAME + "\\AppData\\Local\\Chromium\\Application\\chrome.exe", "-incognito"),
      new BrowserUtil.Browser("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe", "-incognito"),
      new BrowserUtil.Browser("C:\\Program Files\\BraveSoftware\\Brave-Browser\\Application\\brave.exe", "-incognito"),
      new BrowserUtil.Browser("C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe", "-inprivate"),
      new BrowserUtil.Browser("firefox", "--private-window"),
      new BrowserUtil.Browser("chromium", "--incognito"),
      new BrowserUtil.Browser("chromium-browser", "--incognito"),
      new BrowserUtil.Browser("google-chrome", "--incognito"),
      new BrowserUtil.Browser("google-chrome-stable", "--incognito"),
      new BrowserUtil.Browser("brave-browser", "--incognito"),
      new BrowserUtil.Browser("brave", "--incognito"),
      new BrowserUtil.Browser("microsoft-edge", "--inprivate"),
      new BrowserUtil.Browser("zen-browser", "--private-window"),
      new BrowserUtil.Browser("zen", "--private-window")
   };

   /**
    * Opens {@code url} in the system default browser. Returns true when an
    * opener was started successfully; on total failure the URL is copied to
    * the clipboard (so the user can paste it manually) and false is returned.
    */
   public static boolean open(String url) {
      if (url == null || url.isEmpty()) return false;
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      // 1) OS opener first: xdg-open/open/explorer follow the DEFAULT browser
      //    (mimeapps handler), which is what callers expect. AWT's Desktop
      //    BROWSE is unreliable on some Linux setups (silently no-ops).
      String opener = os.contains("win") ? "explorer.exe" : os.contains("mac") ? "open" : "xdg-open";
      if (tryCommand(opener, url)) {
         return true;
      }
      // 2) AWT Desktop as a second opinion.
      try {
         if (java.awt.Desktop.isDesktopSupported()
               && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            return true;
         }
      } catch (Throwable ignored) {
      }
      // 3) Known browsers without private-mode flags last.
      for (BrowserUtil.Browser browser : BROWSERS) {
         if (tryCommand(browser.browserPath(), url)) {
            return true;
         }
      }
      // 4) Clipboard fallback so the link is never lost.
      try {
         Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
      } catch (Throwable ignored) {
      }
      return false;
   }

   /** Starts a command; success means it launched and did not die quickly with an error. */
   private static boolean tryCommand(String... command) {
      String cmd = String.join(" ", command);
      try {
         Process process = new ProcessBuilder(command)
            .redirectErrorStream(true)
            .start();
         java.io.ByteArrayOutputStream captured = new java.io.ByteArrayOutputStream();
         Thread drain = new Thread(() -> {
            try {
               process.getInputStream().transferTo(captured);
            } catch (Throwable ignored) {
            }
         }, "wsamiaw-browser-drain");
         drain.setDaemon(true);
         drain.start();
         boolean finished = process.waitFor(2000L, java.util.concurrent.TimeUnit.MILLISECONDS);
         if (!finished) {
            return true;
         }
         int exit = process.exitValue();
         drain.join(300L);
         return exit == 0;
      } catch (Throwable ignored) {
         return false;
      }
   }

   public static void openInIncognito(String url) {
      if (url == null || url.isEmpty()) return;
      for (BrowserUtil.Browser browser : BROWSERS) {
         try {
            Runtime.getRuntime().exec(new String[]{browser.browserPath(), browser.incognitoFlag(), url});
            return;
         } catch (Exception ignored) {
         }
      }

      open(url);
   }

   private record Browser(String browserPath, String incognitoFlag) {
   }
}
