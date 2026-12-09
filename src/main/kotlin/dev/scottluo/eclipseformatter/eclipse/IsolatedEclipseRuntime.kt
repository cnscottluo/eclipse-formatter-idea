package dev.scottluo.eclipseformatter.eclipse

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.FormatterException
import java.io.InputStream
import java.lang.invoke.MethodHandleProxies
import java.lang.invoke.MethodHandles
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.util.PropertyResourceBundle
import java.util.ResourceBundle
import java.util.concurrent.atomic.AtomicReference
import java.util.jar.JarFile

internal const val JAVA_FORMATTER_ID_OPTION = "org.eclipse.jdt.core.javaFormatter"

class IsolatedEclipseRuntime private constructor(
    internal val classLoader: ClassLoader,
) {
    private val registry = registerJdtExtensions(classLoader)

    fun eclipseDefaultOptions(): Map<String, String> {
        return invokeOptions("getEclipseDefaultSettings")
    }

    fun javaConventionsOptions(): Map<String, String> {
        return invokeOptions("getJavaConventionsSettings")
    }

    fun createFormatter(options: Map<String, String>): EclipseCodeFormatter {
        options[JAVA_FORMATTER_ID_OPTION]?.let(::requireFormatterExtension)
        return EclipseCodeFormatter(classLoader, options)
    }

    private fun requireFormatterExtension(formatterId: String) {
        if (formatterId.isBlank()) {
            throw FormatterException(EclipseFormatterBundle.message("error.formatter.id.blank"))
        }
        val registryType = classLoader.loadClass("org.eclipse.core.runtime.IExtensionRegistry")
        val elements = registryType.getMethod("getConfigurationElementsFor", String::class.java)
            .invoke(registry, JAVA_FORMATTER_ID_OPTION) as Array<*>
        val elementType = classLoader.loadClass("org.eclipse.core.runtime.IConfigurationElement")
        val getAttribute = elementType.getMethod("getAttribute", String::class.java)
        if (elements.none { getAttribute.invoke(it, "id") == formatterId }) {
            throw FormatterException(EclipseFormatterBundle.message("error.formatter.id.unavailable", formatterId))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun invokeOptions(methodName: String): Map<String, String> {
        val optionsClass = Class.forName(DEFAULT_OPTIONS, true, classLoader)
        val preset = optionsClass.getDeclaredMethod(methodName).invoke(null)
        val map = optionsClass.getMethod("getMap").invoke(preset) as Map<String, String>
        return LinkedHashMap(map)
    }

    companion object {
        private const val DEFAULT_OPTIONS = "org.eclipse.jdt.internal.formatter.DefaultCodeFormatterOptions"
        private val cached = AtomicReference<IsolatedEclipseRuntime>()

        fun getInstance(): IsolatedEclipseRuntime {
            cached.get()?.let { return it }
            synchronized(this) {
                cached.get()?.let { return it }
                val runtime = IsolatedEclipseRuntime(createClassLoader(resolveJdtHome()))
                cached.set(runtime)
                return runtime
            }
        }

        internal fun fromHome(home: Path): IsolatedEclipseRuntime {
            return IsolatedEclipseRuntime(createClassLoader(home))
        }

        private fun createClassLoader(home: Path): ClassLoader {
            val jars = Files.list(home).use { stream ->
                stream.filter { it.fileName.toString().endsWith(".jar") }.toList()
            }
            if (jars.isEmpty()) {
                throw FormatterException(
                    EclipseFormatterBundle.message("error.eclipse.runtime", home.toAbsolutePath()),
                )
            }
            val urls: Array<URL> = jars.map { it.toUri().toURL() }.toTypedArray()
            val parent = IsolatedEclipseRuntime::class.java.classLoader
            return ParentLastClassLoader(urls, parent)
        }

        private fun registerJdtExtensions(loader: ClassLoader): Any {
            val registryFactory = loader.loadClass("org.eclipse.core.runtime.RegistryFactory")
            val registryType = loader.loadClass("org.eclipse.core.runtime.IExtensionRegistry")
            val strategyType = loader.loadClass("org.eclipse.core.runtime.spi.RegistryStrategy")
            val token = Any()
            val registry = registryFactory.getMethod("createRegistry", strategyType, Any::class.java, Any::class.java)
                .invoke(null, null, token, token)

            val contributor = loader.loadClass("org.eclipse.core.runtime.ContributorFactorySimple")
                .getMethod("createContributor", Any::class.java).invoke(null, "org.eclipse.jdt.core")
            val addContribution = registryType.getMethod(
                "addContribution",
                InputStream::class.java,
                loader.loadClass("org.eclipse.core.runtime.IContributor"),
                Boolean::class.javaPrimitiveType,
                String::class.java,
                ResourceBundle::class.java,
                Any::class.java,
            )
            val jdtJar = loader.loadClass("org.eclipse.jdt.core.ToolFactory").protectionDomain.codeSource.location
            JarFile(Path.of(jdtJar.toURI()).toFile()).use { jar ->
                val messages = jar.getInputStream(jar.getJarEntry("plugin.properties")).use(::PropertyResourceBundle)
                jar.getInputStream(jar.getJarEntry("plugin.xml")).use { manifest ->
                    check(addContribution.invoke(registry, manifest, contributor, false, "plugin.xml", messages, token) == true) {
                        "Could not register Eclipse JDT extensions"
                    }
                }
            }

            val providerType = loader.loadClass("org.eclipse.core.runtime.spi.IRegistryProvider")
            val provider = MethodHandleProxies.asInterfaceInstance(providerType, MethodHandles.constant(registryType, registry))
            registryFactory.getMethod("setDefaultRegistryProvider", providerType).invoke(null, provider)
            return registry
        }

        private fun resolveJdtHome(): Path {
            return PluginLibDirectory.resolve("eclipse.jdt.home", "lib/eclipse-jdt")
        }
    }
}

class EclipseCodeFormatter(
    private val classLoader: ClassLoader,
    options: Map<String, String>,
) {
    private val formatter: Any
    private val formatMethod: java.lang.reflect.Method
    private val documentClass: Class<*>
    private val applyMethod: java.lang.reflect.Method
    private val getTextMethod: java.lang.reflect.Method
    private val kind: Int

    init {
        val toolFactory = Class.forName("org.eclipse.jdt.core.ToolFactory", true, classLoader)
        formatter = toolFactory.getMethod("createCodeFormatter", Map::class.java).invoke(null, HashMap(options))
        val formatterClass = Class.forName("org.eclipse.jdt.core.formatter.CodeFormatter", true, classLoader)
        kind = formatterClass.getField("K_COMPILATION_UNIT").getInt(null) or
            formatterClass.getField("F_INCLUDE_COMMENTS").getInt(null)
        formatMethod = formatter.javaClass.getMethod(
            "format",
            Int::class.javaPrimitiveType,
            String::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        documentClass = Class.forName("org.eclipse.jface.text.Document", true, classLoader)
        val documentInterface = Class.forName("org.eclipse.jface.text.IDocument", true, classLoader)
        applyMethod = Class.forName("org.eclipse.text.edits.TextEdit", true, classLoader)
            .getMethod("apply", documentInterface)
        getTextMethod = documentClass.getMethod("get")
    }

    fun format(source: String, startOffset: Int, length: Int, lineSeparator: String, languageLevel: String): String {
        val safeLength = length.coerceAtMost(source.length - startOffset).coerceAtLeast(0)
        val edit = try {
            formatMethod.invoke(formatter, kind, source, startOffset, safeLength, 0, lineSeparator)
        } catch (e: Exception) {
            val cause = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e
            throw FormatterException(
                EclipseFormatterBundle.message(
                    "error.format.failed",
                    cause.message ?: "languageLevel=$languageLevel",
                ),
                cause,
            )
        }
        if (edit == null) {
            throw FormatterException(
                EclipseFormatterBundle.message("error.format.failed", "languageLevel=$languageLevel"),
            )
        }
        val document = documentClass.getConstructor(String::class.java).newInstance(source)
        applyMethod.invoke(edit, document)
        return getTextMethod.invoke(document) as String
    }
}
