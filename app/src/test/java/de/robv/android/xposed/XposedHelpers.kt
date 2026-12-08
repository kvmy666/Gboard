package de.robv.android.xposed

object XposedHelpers {
    @JvmStatic
    fun findAndHookMethod(
        className: String,
        classLoader: ClassLoader?,
        methodName: String,
        vararg args: Any?
    ): XC_MethodHook.Unhook = XC_MethodHook.Unhook()

    @JvmStatic
    fun findClass(name: String, classLoader: ClassLoader?): Class<*> = Class.forName(name)

    @JvmStatic
    fun callMethod(obj: Any?, methodName: String, vararg args: Any?): Any? = null
}
