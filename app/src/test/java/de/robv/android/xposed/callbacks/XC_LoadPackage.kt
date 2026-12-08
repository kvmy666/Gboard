package de.robv.android.xposed.callbacks

class XC_LoadPackage {
    class LoadPackageParam {
        @JvmField var classLoader: ClassLoader? = null
        @JvmField var packageName: String? = null
    }
}
