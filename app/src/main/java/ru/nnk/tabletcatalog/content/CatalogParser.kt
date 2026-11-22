package ru.nnk.tabletcatalog.content

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads catalog.json written by hand. The person editing it is not a programmer, so every
 * problem is reported with its place in the file (`sections[1].subsections[0].items[2].title`)
 * and in plain Russian. Errors stop the load; warnings (a missing picture, an unknown field —
 * usually a typo) are shown in the service menu while the catalogue still opens.
 */
object CatalogParser {

    sealed interface Result {
        data class Ok(val catalog: Catalog, val warnings: List<String>) : Result
        data class Failed(val errors: List<String>) : Result
    }

    const val DEFAULT_PIN = "1234"
    const val DEFAULT_IDLE_SECONDS = 120
    val IDLE_RANGE = 15..3600
    private val ID = Regex("^[a-z0-9][a-z0-9-]{0,63}$")
    private val PIN = Regex("^[0-9]{4,8}$")
    private val COLOR = Regex("^#([0-9a-fA-F]{6})$")

    /** [imageExists] answers whether a path relative to the catalog folder is there. */
    fun parse(text: String, imageExists: (String) -> Boolean = { true }): Result {
        val root = try {
            Json.parseToJsonElement(text.removePrefix("﻿"))
        } catch (e: Exception) {
            return Result.Failed(listOf("catalog.json не читается как JSON: ${e.message?.lineSequence()?.firstOrNull() ?: e}"))
        }
        val ctx = Ctx(imageExists)
        val catalog = ctx.catalog(root)
        return if (ctx.errors.isEmpty() && catalog != null) Result.Ok(catalog, ctx.warnings)
        else Result.Failed(ctx.errors.ifEmpty { listOf("catalog.json пуст") })
    }

    private class Ctx(val imageExists: (String) -> Boolean) {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        fun catalog(root: JsonElement): Catalog? {
            val obj = root as? JsonObject ?: run { errors += "В начале файла должен быть объект { … }"; return null }
            known(obj, "", "company", "theme", "kiosk", "sections")
            val company = obj["company"]?.let { company(it, "company") }
                ?: run { errors += "company: нет описания компании (нужно хотя бы name)"; null }
            val theme = theme(obj["theme"], "theme")
            val kiosk = kiosk(obj["kiosk"], "kiosk")
            val sections = list(obj, "sections", "") { el, path -> section(el, path) }
            if ((obj["sections"] as? JsonArray)?.isEmpty() == true) errors += "sections: нет ни одного раздела"
            unique(sections.orEmpty().map { it.id }, "sections")
            if (company == null || sections == null) return null
            return Catalog(company, theme, kiosk, sections)
        }

        fun company(el: JsonElement, path: String): Company? {
            val o = obj(el, path) ?: return null
            known(o, path, "name", "tagline", "logo", "footer")
            val name = text(o, "name", path, required = true) ?: return null
            return Company(name, text(o, "tagline", path), image(o, "logo", path), text(o, "footer", path))
        }

        fun theme(el: JsonElement?, path: String): ThemeColors {
            val o = el?.let { obj(it, path) }
            if (o != null) known(o, path, "accent", "background")
            return ThemeColors(
                accent = color(o, "accent", path, 0xFF2F4A3AL),
                background = color(o, "background", path, 0xFFF4F1ECL),
            )
        }

        fun kiosk(el: JsonElement?, path: String): KioskDefaults {
            val o = el?.let { obj(it, path) }
            if (o != null) known(o, path, "pin", "idleSeconds")
            val pin = o?.let { text(it, "pin", path) }?.let {
                if (PIN.matches(it)) it else { errors += "$path.pin: PIN — от 4 до 8 цифр"; DEFAULT_PIN }
            } ?: DEFAULT_PIN
            val idle = o?.get("idleSeconds")?.let { v ->
                val n = (v as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()
                when {
                    n == null -> { errors += "$path.idleSeconds: нужно целое число секунд"; DEFAULT_IDLE_SECONDS }
                    n !in IDLE_RANGE -> { errors += "$path.idleSeconds: от ${IDLE_RANGE.first} до ${IDLE_RANGE.last} секунд"; DEFAULT_IDLE_SECONDS }
                    else -> n
                }
            } ?: DEFAULT_IDLE_SECONDS
            return KioskDefaults(pin, idle)
        }

        fun section(el: JsonElement, path: String): Section? {
            val o = obj(el, path) ?: return null
            known(o, path, "id", "title", "description", "cover", "subsections")
            val id = id(o, path)
            val title = text(o, "title", path, required = true)
            val subs = list(o, "subsections", path) { e, p -> subsection(e, p) }
            if ((o["subsections"] as? JsonArray)?.isEmpty() == true) errors += "$path.subsections: в разделе нет подразделов"
            unique(subs.orEmpty().map { it.id }, "$path.subsections")
            if (id == null || title == null || subs == null) return null
            return Section(id, title, text(o, "description", path), image(o, "cover", path), subs)
        }

        fun subsection(el: JsonElement, path: String): Subsection? {
            val o = obj(el, path) ?: return null
            known(o, path, "id", "title", "description", "cover", "items")
            val id = id(o, path)
            val title = text(o, "title", path, required = true)
            val items = list(o, "items", path) { e, p -> item(e, p) }
            if ((o["items"] as? JsonArray)?.isEmpty() == true) errors += "$path.items: в подразделе нет позиций"
            unique(items.orEmpty().map { it.id }, "$path.items")
            if (id == null || title == null || items == null) return null
            return Subsection(id, title, text(o, "description", path), image(o, "cover", path), items)
        }

        fun item(el: JsonElement, path: String): Item? {
            val o = obj(el, path) ?: return null
            known(o, path, "id", "title", "subtitle", "price", "images", "description", "specs")
            val id = id(o, path)
            val title = text(o, "title", path, required = true)
            val images = when (val arr = o["images"]) {
                null -> { errors += "$path.images: нужен хотя бы один снимок"; null }
                !is JsonArray -> { errors += "$path.images: нужен список путей [\"images/…jpg\"]"; null }
                else -> arr.mapIndexedNotNull { i, e ->
                    val p = (e as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                    if (p.isNullOrEmpty()) { errors += "$path.images[$i]: нужен путь к файлу"; null }
                    else checkImage(p, "$path.images[$i]")
                }.also { if (it.isEmpty() && arr.isEmpty()) errors += "$path.images: нужен хотя бы один снимок" }
            }
            val specs = when (val s = o["specs"]) {
                null, JsonNull -> emptyList()
                is JsonObject -> s.entries.mapNotNull { (k, v) ->
                    val value = (v as? JsonPrimitive)?.content?.trim()
                    if (value.isNullOrEmpty()) { errors += "$path.specs.$k: нужно значение-строка"; null } else k.trim() to value
                }
                else -> { errors += "$path.specs: нужен объект { \"Название\": \"значение\" }"; emptyList() }
            }
            val description = text(o, "description", path) ?: ""
            if (id == null || title == null || images == null) return null
            return Item(id, title, text(o, "subtitle", path), text(o, "price", path), images, description, specs)
        }

        // --- helpers ---

        fun obj(el: JsonElement, path: String): JsonObject? =
            el as? JsonObject ?: run { errors += "$path: здесь должен быть объект { … }"; null }

        fun <T> list(o: JsonObject, key: String, path: String, each: (JsonElement, String) -> T?): List<T>? {
            val p = if (path.isEmpty()) key else "$path.$key"
            val arr = o[key] ?: run { errors += "$p: поле обязательно"; return null }
            if (arr !is JsonArray) { errors += "$p: здесь должен быть список [ … ]"; return null }
            return arr.mapIndexedNotNull { i, e -> each(e, "$p[$i]") }
        }

        fun text(o: JsonObject, key: String, path: String, required: Boolean = false): String? {
            val p = if (path.isEmpty()) key else "$path.$key"
            val v = o[key]
            if (v == null || v is JsonNull) {
                if (required) errors += "$p: поле обязательно"
                return null
            }
            val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (s == null) { errors += "$p: нужна строка в кавычках"; return null }
            if (s.isEmpty()) {
                if (required) errors += "$p: пустое значение"
                return null
            }
            return s
        }

        fun id(o: JsonObject, path: String): String? {
            val id = text(o, "id", path, required = true) ?: return null
            if (!ID.matches(id)) {
                errors += "$path.id: «$id» — только латиница в нижнем регистре, цифры и дефис"
                return null
            }
            return id
        }

        fun image(o: JsonObject, key: String, path: String): String? =
            text(o, key, path)?.let { checkImage(it, "$path.$key") }

        fun checkImage(p: String, where: String): String {
            if (!imageExists(p)) warnings += "$where: нет файла $p"
            return p
        }

        fun color(o: JsonObject?, key: String, path: String, default: Long): Long {
            val s = o?.let { text(it, key, path) } ?: return default
            val m = COLOR.matchEntire(s) ?: run { errors += "$path.$key: цвет в виде #RRGGBB"; return default }
            return 0xFF000000L or m.groupValues[1].toLong(16)
        }

        fun unique(ids: List<String>, path: String) {
            ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach {
                errors += "$path: id «$it» повторяется"
            }
        }

        fun known(o: JsonObject, path: String, vararg keys: String) {
            for (k in o.keys) if (k !in keys) {
                warnings += (if (path.isEmpty()) k else "$path.$k") + ": неизвестное поле (опечатка?) — пропущено"
            }
        }
    }
}
