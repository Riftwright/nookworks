package dev.nookworks.mixin.dev;

import java.io.File;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;

/**
 * Test runs only ({@link DevMixins}): the test server gets a cache of players' names, empty, as a server whose players
 * have not been seen has. 1.21.1's (and 1.20.1's) test server keeps none, and a mod that looks a player up in it - Open
 * Parties and Claims, as the server starts - stopped the run there, so it could not be tried beside the GameTests
 * (2026-12-17). Its file is the run folder's; it looks nobody up on the web (it is given no profile service).
 */
@Mixin(MinecraftServer.class)
abstract class GameTestProfileCacheMixin {
    @Unique
    private GameProfileCache nookworks$testCache;

    @Inject(method = "getProfileCache", at = @At("RETURN"), cancellable = true, require = 1)
    private void nookworks$testCache(CallbackInfoReturnable<GameProfileCache> cir) {
        if (cir.getReturnValue() == null && (Object) this instanceof GameTestServer) {
            if (this.nookworks$testCache == null) {
                this.nookworks$testCache = new GameProfileCache(null, new File("nookworks-test-usercache.json"));
            }
            cir.setReturnValue(this.nookworks$testCache);
        }
    }
}
