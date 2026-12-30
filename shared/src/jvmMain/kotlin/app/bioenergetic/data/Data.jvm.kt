package app.bioenergetic.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File

/** The `content` folder itself. [more] are searched after [folder], for files kept outside it, such as the second voice. */
class FolderFiles(private val folder: File, private vararg val more: File) : ContentFiles {
    override fun open(path: String) = file(path).inputStream()
    override fun list(folder: String) = roots.flatMap { File(it, folder).list().orEmpty().toList() }.distinct()

    /** Where a file is, for players that read from disk by themselves. It may not exist. */
    fun file(path: String) = roots.map { File(it, path) }.firstOrNull(File::exists) ?: File(folder, path)

    private val roots get() = listOf(folder, *more)
}

/** Keeps the same two files as on Android in [folder]. Make only one of these for a folder. */
fun SettingsStore(folder: File): SettingsStore {
    fun store(name: String) = PreferenceDataStoreFactory.create { File(folder, "$name.preferences_pb") }
    return SettingsStore(store("settings"), store("private"))
}
