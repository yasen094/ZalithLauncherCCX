package com.movtery.zalithlauncher.feature.mod

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.google.gson.JsonParser
import com.moandjiezana.toml.Toml
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.jar.JarFile

/**
 * 从Mod的jar文件中提取真实图标
 */
object ModIconExtractor {
    private val cache = ConcurrentHashMap<String, Drawable?>()

    fun extractIcon(context: Context, file: File): Drawable? {
        val cacheKey = "${file.absolutePath}_${file.lastModified()}"
        if (cache.containsKey(cacheKey)) return cache[cacheKey]

        val icon = runCatching {
            JarFile(file).use { jar ->
                val iconPath = findIconPath(jar) ?: return@use null
                val entry = jar.getEntry(iconPath) ?: return@use null
                jar.getInputStream(entry).use { stream ->
                    BitmapFactory.decodeStream(stream)?.let { bitmap ->
                        BitmapDrawable(context.resources, bitmap)
                    }
                }
            }
        }.getOrNull()

        cache[cacheKey] = icon
        return icon
    }

    private fun findIconPath(jar: JarFile): String? {
        //Fabric
        jar.getEntry("fabric.mod.json")?.let { entry ->
            runCatching {
                val content = jar.getInputStream(entry).bufferedReader().readText()
                val json = JsonParser.parseString(content).asJsonObject
                json.get("icon")?.let { iconElement ->
                    val path = when {
                        iconElement.isJsonPrimitive -> iconElement.asString
                        iconElement.isJsonObject -> iconElement.asJsonObject.entrySet().firstOrNull()?.value?.asString
                        else -> null
                    }
                    if (path != null) return path
                }
            }
        }

        //Quilt
        jar.getEntry("quilt.mod.json")?.let { entry ->
            runCatching {
                val content = jar.getInputStream(entry).bufferedReader().readText()
                val json = JsonParser.parseString(content).asJsonObject
                val metadata = json.getAsJsonObject("quilt_loader")?.getAsJsonObject("metadata")
                metadata?.get("icon")?.let { iconElement ->
                    val path = when {
                        iconElement.isJsonPrimitive -> iconElement.asString
                        iconElement.isJsonObject -> iconElement.asJsonObject.entrySet().firstOrNull()?.value?.asString
                        else -> null
                    }
                    if (path != null) return path
                }
            }
        }

        //Forge / NeoForge
        for (tomlPath in listOf("META-INF/mods.toml", "META-INF/neoforge.mods.toml")) {
            jar.getEntry(tomlPath)?.let { entry ->
                runCatching {
                    val content = jar.getInputStream(entry).bufferedReader().readText()
                    val toml = Toml().read(content)
                    toml.getTables("mods").firstOrNull()?.getString("logoFile")?.let { return it }
                    toml.getString("logoFile")?.let { return it }
                }
            }
        }

        //老版Forge (1.12及以前)
        jar.getEntry("mcmod.info")?.let { entry ->
            runCatching {
                val content = jar.getInputStream(entry).bufferedReader().readText()
                val jsonArray = JsonParser.parseString(content).asJsonArray
                jsonArray.firstOrNull()?.asJsonObject?.get("logoFile")?.asString?.let { return it }
            }
        }

        //兜底：常见的固定文件名
        for (fallback in listOf("icon.png", "logo.png", "pack.png", "assets/icon.png")) {
            if (jar.getEntry(fallback) != null) return fallback
        }

        return null
    }
}
