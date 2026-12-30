package app.bioenergetic.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

class AssetFiles(private val context: Context) : ContentFiles {
    override fun open(path: String) = context.assets.open(path)
    override fun list(folder: String) = context.assets.list(folder).orEmpty().toList()
}

suspend fun Library.Companion.load(context: Context) = load(AssetFiles(context))

private val Context.store by preferencesDataStore("settings")

/** Health answers and notes. This file is left out of cloud backups. */
private val Context.private by preferencesDataStore("private")

fun SettingsStore(context: Context) = SettingsStore(context.store, context.private)
