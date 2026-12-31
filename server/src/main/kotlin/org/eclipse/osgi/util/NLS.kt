package org.eclipse.osgi.util

import java.util.Properties

/** Minimal NLS initializer: loads <bundle>.properties and fills the public static String fields. */
abstract class NLS {
    companion object {
        @JvmStatic
        fun initializeMessages(bundleName: String, clazz: Class<*>) {
            val base = bundleName.replace('.', '/')
            val loader = clazz.classLoader ?: Thread.currentThread().contextClassLoader
            val properties = Properties()
            val language = System.getProperty("sdui.swt.lang")?.trim().orEmpty()
            val candidates = if (language.isNotEmpty()) listOf("${base}_$language.properties", "$base.properties") else listOf("$base.properties")
            for (resource in candidates) {
                val stream = loader?.getResourceAsStream(resource) ?: continue
                stream.reader(Charsets.UTF_8).use { properties.load(it) }
                break
            }
            for (field in clazz.declaredFields) {
                if (!java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
                if (field.type != String::class.java) continue
                val value = properties.getProperty(field.name) ?: continue
                runCatching {
                    field.isAccessible = true
                    field.set(null, value)
                }
            }
        }
    }
}
