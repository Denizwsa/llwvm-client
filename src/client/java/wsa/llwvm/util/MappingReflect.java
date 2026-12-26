package wsa.llwvm.util;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Reflection lookup that works in BOTH dev (Mojang names) and
 * production (intermediary names): tries the Mojang name first, then
 * the intermediary name from the 1.21.11 layered mappings. String
 * literals are not remapped by Loom, so name-based reflection must go
 * through here or it crashes the production jar on launch
 * (WrapperMinecraft static init was the first casualty).
 */
public final class MappingReflect {
   private MappingReflect() {
   }

   public static Field field(Class<?> cls, String mojangName, String intermediaryName) throws NoSuchFieldException {
      try {
         return cls.getDeclaredField(mojangName);
      } catch (NoSuchFieldException ignored) {
         return cls.getDeclaredField(intermediaryName);
      }
   }

   public static Method method(Class<?> cls, String mojangName, String intermediaryName, Class<?>... params)
      throws NoSuchMethodException {
      try {
         return cls.getDeclaredMethod(mojangName, params);
      } catch (NoSuchMethodException ignored) {
         return cls.getDeclaredMethod(intermediaryName, params);
      }
   }

   /** First declared field whose type matches exactly (fallback when names are unknown). */
   public static Field fieldByType(Class<?> cls, Class<?> type) throws NoSuchFieldException {
      for (Field f : cls.getDeclaredFields()) {
         if (f.getType() == type) {
            return f;
         }
      }
      throw new NoSuchFieldException(cls.getName() + " field of type " + type.getName());
   }
}
