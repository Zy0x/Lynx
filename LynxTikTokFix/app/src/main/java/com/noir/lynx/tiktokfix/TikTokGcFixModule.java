package com.noir.lynx.tiktokfix;

import android.app.Application;
import android.util.Log;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed module that neutralizes ByteDance Jato GcBlocker (libjato.so) on TikTok
 * to prevent HeapTaskDaemon stalls, negative heap-size accounting, and OOM freezes
 * on Android 15 ART.
 */
public final class TikTokGcFixModule implements IXposedHookLoadPackage {

    private static final String TAG = "LynxTikTokFix";

    private static final Set<String> TARGET_PACKAGES = new HashSet<>(Arrays.asList(
            "com.zhiliaoapp.musically",
            "com.ss.android.ttmd.video",
            "com.ss.android.ugc.trill"
    ));

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null || !TARGET_PACKAGES.contains(lpparam.packageName)) {
            return;
        }
        final ClassLoader cl = lpparam.classLoader;
        if (cl == null) {
            return;
        }

        int hooked = applyJatoGcHooks(cl, lpparam.packageName, lpparam.processName);
        if (hooked == 0) {
            // Fallback for split APKs / delayed classloaders
            try {
                XposedBridge.hookAllMethods(Application.class, "onCreate", new XC_MethodHook() {
                    private volatile boolean applied = false;

                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (applied) {
                            return;
                        }
                        applied = true;
                        Object app = param.thisObject;
                        ClassLoader appCl = (app instanceof Application)
                                ? ((Application) app).getClassLoader()
                                : cl;
                        applyJatoGcHooks(appCl, lpparam.packageName, lpparam.processName);
                    }
                });
            } catch (Throwable t) {
                logError("Fallback Application.onCreate hook failed", t);
            }
        }
    }

    private static int applyJatoGcHooks(ClassLoader cl, String pkg, String proc) {
        int hookedClasses = 0;

        // 1. Neutralize JatoXLConfig ART/Dalvik GcBlocker flags before GcBlocker is constructed.
        try {
            Class<?> configCls = XposedHelpers.findClassIfExists("com.bytedance.common.jato.JatoXLConfig", cl);
            if (configCls != null) {
                XposedBridge.hookAllConstructors(configCls, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        sanitizeJatoConfig(param.thisObject);
                    }
                });
                hookReturnFalse(configCls, "isEnabledArtGcBlocker");
                hookReturnFalse(configCls, "isEnabledDalvikGcBlocker");
                hookReturnInt(configCls, "getMaxGcBlockTimeout", 0);
                hookReturnInt(configCls, "getGcHeapLimit", 0);
                hookedClasses++;
            }
        } catch (Throwable t) {
            logError("Failed hooking JatoXLConfig", t);
        }

        // 2. Flip JatoXL.sDisableGcBlocker = true and stub JatoXL block-GC entrypoints.
        try {
            final Class<?> jatoCls = XposedHelpers.findClassIfExists("com.bytedance.common.jato.JatoXL", cl);
            if (jatoCls != null) {
                setStaticBoolSafe(jatoCls, "sDisableGcBlocker", true);

                XposedBridge.hookAllMethods(jatoCls, "init", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        setStaticBoolSafe(jatoCls, "sDisableGcBlocker", true);
                        if (param.args != null && param.args.length > 0 && param.args[0] != null) {
                            sanitizeJatoConfig(param.args[0]);
                        }
                    }
                });

                XposedBridge.hookAllMethods(jatoCls, "setDisableGcBlocker", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        setStaticBoolSafe(jatoCls, "sDisableGcBlocker", true);
                        if (param.args != null && param.args.length > 0) {
                            param.args[0] = Boolean.TRUE;
                        }
                    }
                });

                hookNoOp(jatoCls, "requestBlockGc");
                hookNoOp(jatoCls, "startBlockGc");
                hookNoOp(jatoCls, "stopBlockGc");
                hookNoOp(jatoCls, "setMaxGcBlockDuration");
                hookNoOp(jatoCls, "setMaxHeapLimit");
                hookNoOp(jatoCls, "setGCThreadPriorityWhenBlockGC");
                hookNoOp(jatoCls, "boostWaitForGC");
                hookNoOp(jatoCls, "unboostWaitForGC");
                hookedClasses++;
            }
        } catch (Throwable t) {
            logError("Failed hooking JatoXL", t);
        }

        // 3. Stub GcBlocker native & Java methods directly so libjato.so never attaches to HeapTaskDaemon.
        try {
            Class<?> gcBlockerCls = XposedHelpers.findClassIfExists(
                    "com.bytedance.common.jato.memory.gcblocker.GcBlocker", cl);
            if (gcBlockerCls != null) {
                XposedBridge.hookAllConstructors(gcBlockerCls, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 4) {
                            param.args[0] = 0; // maxGcBlockTime
                            param.args[2] = 0; // heapLimit <= 0 skips nativeSetHeapLimit
                        }
                    }
                });
                hookReturnInt(gcBlockerCls, "nativeCreateToken", -1);
                hookReturnInt(gcBlockerCls, "nativeStartBlockGc", 0);
                hookNoOp(gcBlockerCls, "nativeReleaseToken");
                hookNoOp(gcBlockerCls, "nativeRequestBlockGc");
                hookNoOp(gcBlockerCls, "nativeSetHeapLimit");
                hookNoOp(gcBlockerCls, "nativeSetIsSupportApex");
                hookNoOp(gcBlockerCls, "nativeSetMaxGcBlockTime");
                hookNoOp(gcBlockerCls, "nativeStopBlockGc");
                hookReturnFalse(gcBlockerCls, "LJFF");
                hookNoOp(gcBlockerCls, "LIZ");
                hookNoOp(gcBlockerCls, "LIZIZ");
                hookNoOp(gcBlockerCls, "LIZJ");
                hookNoOp(gcBlockerCls, "LIZLLL");
                hookNoOp(gcBlockerCls, "LJ");
                hookedClasses++;
            }
        } catch (Throwable t) {
            logError("Failed hooking GcBlocker", t);
        }

        // 4. Stub DvmGcBlocker for defense in depth.
        try {
            Class<?> dvmBlockerCls = XposedHelpers.findClassIfExists(
                    "com.bytedance.common.jato.memory.gcblocker.DvmGcBlocker", cl);
            if (dvmBlockerCls != null) {
                hookNoOp(dvmBlockerCls, "nativeInit");
                hookNoOp(dvmBlockerCls, "nativeDalvikStartBlockGc");
                hookNoOp(dvmBlockerCls, "nativeDalvikStopBlockGc");
                hookNoOp(dvmBlockerCls, "LIZLLL");
                hookNoOp(dvmBlockerCls, "LJ");
                hookedClasses++;
            }
        } catch (Throwable t) {
            logError("Failed hooking DvmGcBlocker", t);
        }

        // 5. Prevent GCThreadOpt from manipulating HeapTaskDaemon priority during GC block.
        try {
            Class<?> gcThreadOptCls = XposedHelpers.findClassIfExists(
                    "com.bytedance.common.jato.boost.GCThreadOpt", cl);
            if (gcThreadOptCls != null) {
                hookNoOp(gcThreadOptCls, "nSetGCThreadPriorityWhenBlockGC");
                hookedClasses++;
            }
        } catch (Throwable t) {
            logError("Failed hooking GCThreadOpt", t);
        }

        // 6. Disable HeapLargeObjectExclusion GC-block trigger if present.
        try {
            Class<?> losCls = XposedHelpers.findClassIfExists(
                    "com.bytedance.common.jato.memory.los.HeapLargeObjectExclusion", cl);
            if (losCls != null) {
                hookReturnFalse(losCls, "needGcBlock");
                hookedClasses++;
            }
        } catch (Throwable t) {
            logError("Failed hooking HeapLargeObjectExclusion", t);
        }

        if (hookedClasses > 0) {
            String msg = "[LynxTikTokFix] GcBlocker neutralized (" + hookedClasses
                    + " classes hooked) in " + pkg + " [" + proc + "]";
            Log.i(TAG, msg);
            XposedBridge.log(msg);
        }
        return hookedClasses;
    }

    private static void sanitizeJatoConfig(Object cfg) {
        if (cfg == null) {
            return;
        }
        setBoolSafe(cfg, "mIsEnabledArtGcBlocker", false);
        setBoolSafe(cfg, "mIsEnabledDalvikGcBlocker", false);
        setIntSafe(cfg, "mMaxGcBlockTime", 0);
        setIntSafe(cfg, "mGcHeapLimit", 0);
    }

    private static void hookNoOp(Class<?> cls, String methodName) {
        XposedBridge.hookAllMethods(cls, methodName, XC_MethodReplacement.DO_NOTHING);
    }

    private static void hookReturnFalse(Class<?> cls, String methodName) {
        XposedBridge.hookAllMethods(cls, methodName, XC_MethodReplacement.returnConstant(Boolean.FALSE));
    }

    private static void hookReturnInt(Class<?> cls, String methodName, int val) {
        XposedBridge.hookAllMethods(cls, methodName, XC_MethodReplacement.returnConstant(val));
    }

    private static void setStaticBoolSafe(Class<?> cls, String field, boolean value) {
        try {
            XposedHelpers.setStaticBooleanField(cls, field, value);
        } catch (Throwable ignored) {
        }
    }

    private static void setBoolSafe(Object obj, String field, boolean value) {
        try {
            XposedHelpers.setBooleanField(obj, field, value);
        } catch (Throwable ignored) {
        }
    }

    private static void setIntSafe(Object obj, String field, int value) {
        try {
            XposedHelpers.setIntField(obj, field, value);
        } catch (Throwable ignored) {
        }
    }

    private static void logError(String message, Throwable t) {
        Log.w(TAG, message + ": " + t.getMessage());
        XposedBridge.log(TAG + ": " + message);
        XposedBridge.log(t);
    }
}
