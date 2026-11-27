package de.robv.android.xposed.callbacks;

/** Compile-time stub of the Xposed API: only what MicHook reads. */
public abstract class XC_LoadPackage extends XCallback {
    public static final class LoadPackageParam extends XCallback.Param {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public boolean isFirstApplication;
    }
}
