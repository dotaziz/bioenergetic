package app.bioenergetic.session

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.play.core.assetpacks.AssetPackException
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.android.play.core.assetpacks.AssetPackState
import com.google.android.play.core.assetpacks.AssetPackStateUpdateListener
import com.google.android.play.core.assetpacks.model.AssetPackErrorCode
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import java.io.File

/** A voice that is not part of the app's own download. Google Play delivers it to those who ask, so the app needs no internet access. */
class PlayVoicePack(context: Context, private val speaker: Speaker, private val activity: Activity?) : VoicePack {
    private val name = requireNotNull(speaker.pack)
    private val manager = AssetPackManagerFactory.getInstance(context.applicationContext)
    private val listener = AssetPackStateUpdateListener(::changed)

    override var state by mutableStateOf(if (folder(context, speaker) != null) PackState.Ready else PackState.Missing)
        private set

    fun follow() = manager.registerListener(listener)

    fun forget() = manager.unregisterListener(listener)

    override fun download() {
        state = PackState.Loading(0f)
        manager.fetch(listOf(name))
            .addOnSuccessListener { it.packStates()[name]?.let(::changed) }
            .addOnFailureListener { fail((it as? AssetPackException)?.errorCode, it) }
    }

    /** Play asks before using mobile data for a large download. */
    override fun allowMobileData() {
        if (activity != null) manager.showConfirmationDialog(activity).addOnFailureListener { Log.w(TAG, "Could not ask about mobile data", it) }
    }

    private fun changed(update: AssetPackState) {
        if (update.name() != name) return
        when (update.status()) {
            AssetPackStatus.COMPLETED -> state = PackState.Ready
            AssetPackStatus.FAILED -> fail(update.errorCode(), null)
            AssetPackStatus.CANCELED, AssetPackStatus.NOT_INSTALLED -> state = PackState.Missing
            AssetPackStatus.WAITING_FOR_WIFI, AssetPackStatus.REQUIRES_USER_CONFIRMATION -> state = PackState.WaitingForWifi
            else -> state = PackState.Loading(update.bytesDownloaded().toFloat() / update.totalBytesToDownload().coerceAtLeast(1))
        }
    }

    private fun fail(code: Int?, error: Exception?) {
        Log.w(TAG, "$name was not delivered ($code)", error)
        state = PackState.Failed(
            when (code) {
                AssetPackErrorCode.NETWORK_ERROR -> "The download stopped. Check your connection and try again."
                AssetPackErrorCode.INSUFFICIENT_STORAGE -> "There is not enough free space on your phone for this voice."
                else -> "This voice comes from Google Play, and Play could not deliver it to this copy of the app."
            },
        )
    }

    companion object {
        private const val TAG = "VoicePack"

        /** Where a delivered voice is kept, or null when it is not on the phone. */
        fun folder(context: Context, speaker: Speaker): File? {
            val pack = speaker.pack ?: return null
            val assets = AssetPackManagerFactory.getInstance(context.applicationContext).getPackLocation(pack)?.assetsPath() ?: return null
            return File(assets, speaker.folder).takeIf(File::isDirectory)
        }
    }
}
