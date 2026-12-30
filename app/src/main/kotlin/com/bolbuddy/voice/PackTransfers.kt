package com.bolbuddy.voice

import com.bolbuddy.core.domain.ModelPackInfo

/**
 * Starts and stops a pack's download where Android lets it carry on with the app closed (ADR-043). How far it has
 * got is told to [VoicePackManager.report].
 */
interface PackTransfers {
    /**
     * Starts the download of [pack], or starts it again from where it stopped. [overMobileData] false waits for Wi-Fi
     * or another network that does not charge by the byte. Returns false if Android would not start it.
     */
    fun start(pack: ModelPackInfo, overMobileData: Boolean = true): Boolean

    /** Stops the download of [pack]. What has arrived is kept, so starting it again continues from there. */
    fun cancel(pack: ModelPackInfo)
}
