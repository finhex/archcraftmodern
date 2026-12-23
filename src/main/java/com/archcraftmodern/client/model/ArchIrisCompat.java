package com.archcraftmodern.client.model;

import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Zero-dependency reflection bridge to Iris Shaders (IrisApi.getInstance().isShaderPackInUse())
 * and Sodium/Embeddium presence detection for exact lightmap texel-center matching.
 */
public final class ArchIrisCompat {
    private static final Object IRIS_INSTANCE;
    private static final Method IS_SHADER_PACK_IN_USE;
    private static final boolean SODIUM_LOADED;

    static {
        Object instance = null;
        Method method = null;
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Method getInstance = apiClass.getMethod("getInstance");
            instance = getInstance.invoke(null);
            method = apiClass.getMethod("isShaderPackInUse");
        } catch (Throwable ignored) {
            instance = null;
            method = null;
        }
        IRIS_INSTANCE = instance;
        IS_SHADER_PACK_IN_USE = method;
        boolean sodium = false;
        try {
            sodium = ModList.get().isLoaded("sodium") || ModList.get().isLoaded("embeddium");
        } catch (Throwable ignored) {
            sodium = false;
        }
        SODIUM_LOADED = sodium;
    }

    public static boolean isShaderPackInUse() {
        if (IRIS_INSTANCE != null && IS_SHADER_PACK_IN_USE != null) {
            try {
                return Boolean.TRUE.equals(IS_SHADER_PACK_IN_USE.invoke(IRIS_INSTANCE));
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    public static boolean isSodiumLoaded() {
        return SODIUM_LOADED;
    }

    private ArchIrisCompat() {}
}
