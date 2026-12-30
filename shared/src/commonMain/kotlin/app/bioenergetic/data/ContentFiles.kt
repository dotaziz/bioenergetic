package app.bioenergetic.data

import java.io.IOException
import java.io.InputStream

/** The files of the project's `content` folder, wherever a system keeps them. Paths look like `cards/e004.webp`. */
interface ContentFiles {
    /** The caller closes the stream. */
    @Throws(IOException::class)
    fun open(path: String): InputStream

    /** The names in a folder, or nothing when there is no such folder. */
    fun list(folder: String): List<String>
}
