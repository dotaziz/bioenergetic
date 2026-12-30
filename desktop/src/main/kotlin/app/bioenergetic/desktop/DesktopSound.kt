package app.bioenergetic.desktop

import app.bioenergetic.data.ContentFiles
import app.bioenergetic.session.Nature
import app.bioenergetic.session.Sound

/** Everything a person hears, through the computer's speakers. */
class DesktopSound(private val files: ContentFiles, private val output: Output = Speakers) : Sound {
    override fun voice() = DesktopVoice(files, output)
    override suspend fun playNature(nature: Nature, level: () -> Float) = playNature(files, nature, output, level)
}
