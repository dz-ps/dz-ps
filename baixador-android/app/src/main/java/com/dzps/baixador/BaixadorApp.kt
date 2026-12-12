package com.dzps.baixador

import android.app.Application
import com.dzps.baixador.download.Downloads
import com.dzps.baixador.download.Notifications
import com.dzps.baixador.engine.YtDlpEngine
import com.dzps.baixador.history.HistoryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BaixadorApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        // Prepara o yt-dlp/Python em segundo plano (na 1ª vez demora alguns segundos).
        YtDlpEngine.start(this, appScope)
        appScope.launch {
            HistoryStore.load(this@BaixadorApp)
            // Os resultados já estão no histórico; limpa a base interna do WorkManager.
            runCatching { Downloads.prune(this@BaixadorApp) }
        }
    }
}
