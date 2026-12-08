package de.robv.android.xposed

/**
 * Minimal test-only stand-in for the compileOnly Xposed API.
 *
 * The production source compiles against the real api-82 jar, but that jar is not on the
 * unit-test runtime classpath. These stubs let Robolectric load GboardPlusHook so the
 * icon rendering can be exercised; no production code ships them.
 */
interface IXposedHookLoadPackage {
    fun handleLoadPackage(lpparam: de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam)
}

interface IXposedHookZygoteInit {
    fun initZygote(startupParam: StartupParam)

    class StartupParam {
        @JvmField var modulePath: String? = null
    }
}
