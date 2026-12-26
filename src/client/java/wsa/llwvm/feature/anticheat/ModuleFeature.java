package wsa.llwvm.feature.anticheat;

/** A feature scoped to one module and optionally one setting/mode. */
public final class ModuleFeature extends Feature {
   public final Class<?> moduleClass;
   public final String setting;

   public ModuleFeature(Class<?> moduleClass, String name, boolean unrestricted) {
      this(moduleClass, name, unrestricted, null);
   }

   public ModuleFeature(Class<?> moduleClass, String name, boolean unrestricted, String setting) {
      super(name, unrestricted);
      this.moduleClass = moduleClass;
      this.setting = setting;
   }

   public Class<?> getModuleClass() {
      return this.moduleClass;
   }

   public String getSetting() {
      return this.setting;
   }
}
