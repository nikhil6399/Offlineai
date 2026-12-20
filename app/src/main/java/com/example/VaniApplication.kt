package com.example

import android.app.Application
import com.example.core.DeviceController
import com.example.core.DeviceProfiler
import com.example.core.HinglishIntentEngine
import com.example.core.ModelDownloadManager
import com.example.core.OfflineBrainTrainer
import com.example.data.local.VaniDatabase
import com.example.data.prefs.VaniPreferences

class VaniApplication : Application() {
    val database: VaniDatabase by lazy { VaniDatabase.getInstance(this) }
    val preferences: VaniPreferences by lazy { VaniPreferences(this) }
    val profiler: DeviceProfiler by lazy { DeviceProfiler(this) }
    val intentEngine: HinglishIntentEngine by lazy { HinglishIntentEngine() }
    val brainTrainer: OfflineBrainTrainer by lazy { OfflineBrainTrainer(database.learnedBrainDao()) }
    val deviceController: DeviceController by lazy { DeviceController(this, profiler) }
    val downloadManager: ModelDownloadManager by lazy {
        ModelDownloadManager(this, database.modelAssetDao(), profiler)
    }

    override fun onTerminate() {
        deviceController.release()
        super.onTerminate()
    }
}
