package de.robv.android.xposed

abstract class XC_MethodHook {
    open fun beforeHookedMethod(param: MethodHookParam) {}
    open fun afterHookedMethod(param: MethodHookParam) {}

    class MethodHookParam {
        @JvmField var thisObject: Any? = null
        @JvmField var args: Array<Any?> = arrayOfNulls(0)
        @JvmField var result: Any? = null
        @JvmField var throwable: Throwable? = null
    }

    class Unhook
}
