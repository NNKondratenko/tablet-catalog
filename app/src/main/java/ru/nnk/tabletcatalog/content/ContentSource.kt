package ru.nnk.tabletcatalog.content

import android.content.Context
import android.util.Log
import coil3.request.ImageRequest
import java.io.File

/**
 * Where the catalogue comes from.
 *
 * 1. The tablet's own folder `Android/data/<app>/files/catalog/` (catalog.json + images/),
 *    filled over USB: the content is updated without a new build. A broken file there does
 *    not take the showroom down: the app falls back to the built-in content and the service
 *    menu lists what is wrong.
 * 2. The built-in copy in the APK (`app/src/main/assets/catalog/`).
 */
class ContentSource(private val context: Context) {

    enum class Origin { Builtin, Device }

    sealed interface State {
        data object Loading : State
        data class Ready(
            val catalog: Catalog,
            val origin: Origin,
            val warnings: List<String>,
            /** Problems of the tablet's folder that made the app use the built-in content. */
            val deviceErrors: List<String>,
            val loadedAt: Long,
        ) : State
        data class Broken(val errors: List<String>) : State
    }

    val deviceDir: File? get() = context.getExternalFilesDir(null)?.let { File(it, "catalog") }

    fun load(): State {
        val dir = deviceDir
        // An empty catalog/images/ waits on the tablet, so whoever connects it over USB sees where to copy.
        dir?.let { runCatching { File(it, "images").mkdirs() } }
        var deviceErrors = emptyList<String>()
        val deviceFile = dir?.let { File(it, CATALOG_FILE) }
        if (deviceFile != null && deviceFile.isFile) {
            val result = runCatching { deviceFile.readText() }.fold(
                onSuccess = { text -> CatalogParser.parse(text) { File(dir, it).isFile } },
                onFailure = { e -> CatalogParser.Result.Failed(listOf("Файл ${deviceFile.path} не читается: ${e.message}")) },
            )
            when (result) {
                is CatalogParser.Result.Ok -> {
                    Log.i(TAG, "catalogue from the tablet folder ${deviceFile.parent}")
                    return State.Ready(result.catalog, Origin.Device, result.warnings, emptyList(), System.currentTimeMillis())
                }
                is CatalogParser.Result.Failed -> {
                    Log.w(TAG, "tablet folder rejected: ${result.errors.joinToString(" | ")}")
                    deviceErrors = result.errors
                }
            }
        } else {
            Log.i(TAG, "no ${deviceFile?.path}: built-in catalogue")
        }
        val text = try {
            context.assets.open("$ASSET_ROOT/$CATALOG_FILE").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            return State.Broken(listOf("Нет файла assets/$ASSET_ROOT/$CATALOG_FILE"))
        }
        return when (val r = CatalogParser.parse(text, ::assetExists)) {
            is CatalogParser.Result.Ok ->
                State.Ready(r.catalog, Origin.Builtin, r.warnings, deviceErrors, System.currentTimeMillis())
            is CatalogParser.Result.Failed -> State.Broken(r.errors)
        }
    }

    /** A Coil request for a picture of the loaded catalogue. */
    fun image(state: State.Ready, path: String): ImageRequest {
        val uri: String
        val key: String
        if (state.origin == Origin.Device) {
            val f = File(deviceDir, path)
            uri = "file://" + f.absolutePath
            // The editor may replace a picture under the same name: a new key after each reload.
            key = "$uri#${f.lastModified()}"
        } else {
            uri = "file:///android_asset/$ASSET_ROOT/$path"
            key = uri
        }
        return ImageRequest.Builder(context).data(uri).memoryCacheKey(key).build()
    }

    private fun assetExists(path: String): Boolean = try {
        context.assets.open("$ASSET_ROOT/$path").close()
        true
    } catch (e: Exception) {
        false
    }

    companion object {
        private const val TAG = "Catalog"
        const val ASSET_ROOT = "catalog"
        const val CATALOG_FILE = "catalog.json"
    }
}
