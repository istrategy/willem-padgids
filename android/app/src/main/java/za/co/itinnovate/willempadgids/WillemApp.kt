package za.co.itinnovate.willempadgids

import android.app.Application
import za.co.itinnovate.willempadgids.data.SettingsStore
import za.co.itinnovate.willempadgids.data.TripHistoryStore
import za.co.itinnovate.willempadgids.data.WillemApiClient

class WillemApp : Application() {
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var historyStore: TripHistoryStore
        private set
    lateinit var apiClient: WillemApiClient
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        historyStore = TripHistoryStore(this)
        apiClient = WillemApiClient(this)
    }
}
