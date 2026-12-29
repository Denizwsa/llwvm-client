package wsa.llwvm.util.account;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;

/**
 * Resolves a Minecraft account's real skin texture (1.8.9 behaviour: after
 * Microsoft login the alt list / target HUD shows that account's actual
 * skin). Uses the game's SkinManager by UUID; results are cached per
 * UUID. The default (Steve/Alex) skin is only returned while the lookup
 * is in flight, never cached as the final answer.
 */
public final class AccountSkin {
   private static final Map<UUID, Identifier> BY_UUID = new ConcurrentHashMap<>();
   private static final Map<String, Identifier> BY_NAME = new ConcurrentHashMap<>();
   private static final Map<UUID, Boolean> IN_FLIGHT = new ConcurrentHashMap<>();

   private AccountSkin() {
   }

   /** Skin for a saved account name (looks up its stored UUID first). */
   public static Identifier resolve(String name) {
      if (name == null || name.isEmpty()) {
         return null;
      }
      Identifier cached = BY_NAME.get(name.toLowerCase());
      if (cached != null) {
         return cached;
      }
      UUID uuid = gg.llwvm.feature.account.LlwvmAccounts.uuidOf(name);
      if (uuid == null) {
         uuid = wsa.llwvm.feature.account.wsamiawAccounts.uuidOf(name);
      }
      if (uuid == null) {
         return null;
      }
      Identifier byUuid = resolve(uuid, name);
      if (byUuid != null) {
         BY_NAME.put(name.toLowerCase(), byUuid);
      }
      return byUuid;
   }

   /** Skin texture for uuid/name, or null while the async lookup is pending. */
   public static Identifier resolve(UUID uuid, String name) {
      if (uuid == null) {
         return null;
      }
      Identifier cached = BY_UUID.get(uuid);
      if (cached != null) {
         return cached;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getSkinManager() == null) {
         return null;
      }
      if (IN_FLIGHT.putIfAbsent(uuid, Boolean.TRUE) == null) {
         com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(uuid, name);
         mc.getSkinManager().get(profile).thenAccept(skin -> {
            IN_FLIGHT.remove(uuid);
            skin.ifPresent(playerSkin -> {
               Identifier tex = playerSkin.body().texturePath();
               BY_UUID.put(uuid, tex);
               if (name != null) {
                  BY_NAME.put(name.toLowerCase(), tex);
               }
            });
         }).exceptionally(err -> {
            IN_FLIGHT.remove(uuid);
            return null;
         });
      }
      return null;
   }

   /** Default skin for a uuid (never cached as a resolved result). */
   public static Identifier fallback(UUID uuid) {
      return uuid != null
         ? DefaultPlayerSkin.get(uuid).body().texturePath()
         : DefaultPlayerSkin.getDefaultSkin().body().texturePath();
   }
}
