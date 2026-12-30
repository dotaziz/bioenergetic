package app.bioenergetic.desktop

import androidx.compose.runtime.Composable
import app.bioenergetic.Platform
import app.bioenergetic.data.FolderFiles
import app.bioenergetic.session.PackState
import app.bioenergetic.session.Sound
import app.bioenergetic.session.Speaker
import app.bioenergetic.session.VoicePack
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class DesktopPlatform(override val files: FolderFiles) : Platform {
    override val device = "computer"
    override val sound: Sound = DesktopSound(files)
    override val pulse = null

    @Composable
    override fun rememberVoicePack(speaker: Speaker): VoicePack? = Delivered.takeIf { files.file(speaker.folder).isDirectory }
}

/** The desktop app comes with both voices, so there is nothing to fetch. */
private object Delivered : VoicePack {
    override val state = PackState.Ready
    override fun download() = Unit
    override fun allowMobileData() = Unit
}

/** The project's own folders while developing, and the installed app's copy of them otherwise. */
fun contentFiles(): FolderFiles {
    System.getProperty("bioenergetic.project")?.let { return FolderFiles(File(it, "content"), File(it, "voice-gentle/src/main/assets")) }
    val installed = System.getProperty("compose.application.resources.dir") ?: error("The app's files are missing. Start it with ./gradlew :desktop:run")
    return FolderFiles(File(installed, "content"), File(installed, "voice-gentle"))
}

/** Where this system keeps a person's settings. Made on first use, readable by them alone, since it holds health answers. */
fun userFolder(
    system: String = System.getProperty("os.name"), home: String = System.getProperty("user.home"), variable: (String) -> String? = System::getenv,
): File {
    fun set(name: String) = variable(name)?.takeIf { it.isNotBlank() }
    val folder = when {
        system.startsWith("Windows") -> File(set("APPDATA") ?: "$home/AppData/Roaming", "Bioenergetic")
        system.startsWith("Mac") -> File(home, "Library/Application Support/Bioenergetic")
        else -> File(set("XDG_CONFIG_HOME") ?: "$home/.config", "bioenergetic")
    }
    if (!folder.exists()) {
        val path = Files.createDirectories(folder.toPath())
        if ("posix" in path.fileSystem.supportedFileAttributeViews()) Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
    }
    return folder
}
