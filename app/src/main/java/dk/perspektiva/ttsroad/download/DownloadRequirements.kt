package dk.perspektiva.ttsroad.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.scheduler.Requirements
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * What the network has to look like before the manager will run the queue.
 *
 * Both cases require *a* network, which is what makes a queued chapter wait for one instead of
 * failing while the phone is in a tunnel. Wi-Fi-only adds "and not a metered one" on top.
 *
 * Deliberately nothing about charging or battery: this app's downloads are started by hand, minutes
 * before someone gets in a car, and a chapter that refuses to download because the phone is at 14%
 * is worse than the battery it saves.
 *
 * Opted in because the scheduler package is still marked unstable in media3 1.10.0.
 */
@OptIn(UnstableApi::class)
fun downloadRequirements(wifiOnly: Boolean): Requirements = Requirements(
    if (wifiOnly) Requirements.NETWORK_UNMETERED else Requirements.NETWORK,
)

/** Use Media3's exact test for companion downloads too. Null means no usable network. */
@OptIn(UnstableApi::class)
internal fun downloadNetworkUnmetered(context: Context): Flow<Boolean?> = callbackFlow<Boolean?> {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    fun publish() {
        trySend(
            runCatching {
                when {
                    downloadRequirements(true).checkRequirements(context) -> true
                    downloadRequirements(false).checkRequirements(context) -> false
                    else -> null
                }
            }.getOrNull(),
        )
    }
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = publish()
        override fun onLost(network: Network) = publish()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = publish()
    }
    runCatching { manager?.registerDefaultNetworkCallback(callback) }
    publish()
    awaitClose { runCatching { manager?.unregisterNetworkCallback(callback) } }
}.distinctUntilChanged()
