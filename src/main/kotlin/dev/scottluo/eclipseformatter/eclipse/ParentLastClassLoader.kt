package dev.scottluo.eclipseformatter.eclipse

import java.net.URL
import java.net.URLClassLoader

/**
 * 子优先加载 Eclipse / ICU，避免和 IDEA 自带的同名包混用。
 */
internal class ParentLastClassLoader(
    urls: Array<URL>,
    parent: ClassLoader,
) : URLClassLoader(urls, null) {
    private val realParent = parent

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        synchronized(getClassLoadingLock(name)) {
            findLoadedClass(name)?.let { return it.also { loaded -> if (resolve) resolveClass(loaded) } }
            val isolated = CHILD_FIRST.any { name.startsWith(it) }
            return if (isolated) {
                try {
                    findClass(name).also { if (resolve) resolveClass(it) }
                } catch (e: ClassNotFoundException) {
                    throw ClassNotFoundException("$name not found in isolated Eclipse classloader", e)
                }
            } else {
                try {
                    findClass(name).also { if (resolve) resolveClass(it) }
                } catch (_: ClassNotFoundException) {
                    realParent.loadClass(name).also { if (resolve) resolveClass(it) }
                }
            }
        }
    }

    private companion object {
        val CHILD_FIRST = listOf(
            "org.eclipse.",
            "com.ibm.icu",
            "org.osgi.",
        )
    }
}
