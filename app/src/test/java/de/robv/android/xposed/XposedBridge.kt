package de.robv.android.xposed

object XposedBridge {
    @JvmStatic fun log(message: String) {}
    @JvmStatic fun log(t: Throwable) {}
    @JvmStatic fun hookMethod(method: java.lang.reflect.Member, hook: XC_MethodHook): XC_MethodHook.Unhook =
        XC_MethodHook.Unhook()
}
