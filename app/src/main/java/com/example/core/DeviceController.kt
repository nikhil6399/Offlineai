package com.example.core

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceController(
    private val context: Context,
    private val profiler: DeviceProfiler,
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var torchCameraId: String? = findTorchCameraId()

    private val _torchEnabled = MutableStateFlow(false)
    val torchEnabled: StateFlow<Boolean> = _torchEnabled.asStateFlow()

    private val _hasFlash = MutableStateFlow(torchCameraId != null)
    val hasFlash: StateFlow<Boolean> = _hasFlash.asStateFlow()

    private val _mediaVolumePercent = MutableStateFlow(readMediaVolumePercent())
    val mediaVolumePercent: StateFlow<Int> = _mediaVolumePercent.asStateFlow()

    private val _brightnessPercent = MutableStateFlow(readBrightnessPercent())
    val brightnessPercent: StateFlow<Int> = _brightnessPercent.asStateFlow()

    private val _windowBrightnessOverride = MutableStateFlow<Float?>(null)
    val windowBrightnessOverride: StateFlow<Float?> = _windowBrightnessOverride.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                _torchEnabled.value = enabled
            }
        }
    }

    init {
        runCatching {
            cameraManager?.registerTorchCallback(torchCallback, null)
        }
    }

    fun release() {
        runCatching {
            cameraManager?.unregisterTorchCallback(torchCallback)
        }
    }

    fun refreshHardwareLevels() {
        _mediaVolumePercent.value = readMediaVolumePercent()
        _brightnessPercent.value = readBrightnessPercent()
    }

    fun canWriteSystemSettings(): Boolean {
        return Settings.System.canWrite(context)
    }

    fun setTorch(enable: Boolean): Boolean {
        val id = torchCameraId ?: findTorchCameraId().also { torchCameraId = it }
        if (id == null) {
            _hasFlash.value = false
            return false
        }
        return runCatching {
            cameraManager?.setTorchMode(id, enable)
            _torchEnabled.value = enable
            true
        }.getOrDefault(false)
    }

    fun toggleTorch(): Boolean = setTorch(!_torchEnabled.value)

    fun setMediaVolumePercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        audioManager?.let { am ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((clamped / 100f) * max).toInt().coerceIn(0, max)
            runCatching {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        }
        _mediaVolumePercent.value = clamped
        return clamped
    }

    fun adjustMediaVolume(up: Boolean): Int {
        val next = (_mediaVolumePercent.value + if (up) 15 else -15).coerceIn(0, 100)
        return setMediaVolumePercent(next)
    }

    /**
     * Sets screen brightness on the active window immediately so the user gets
     * real visual feedback even without WRITE_SETTINGS, and also writes to
     * system settings when permitted.
     */
    fun setBrightnessPercent(percent: Int): Pair<Int, Boolean> {
        val clamped = percent.coerceIn(5, 100)
        _brightnessPercent.value = clamped
        _windowBrightnessOverride.value = clamped / 100f
        val wroteSystem = if (Settings.System.canWrite(context)) {
            runCatching {
                val systemVal = ((clamped / 100f) * 255f).toInt().coerceIn(10, 255)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, systemVal)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        return clamped to wroteSystem
    }

    fun openWriteSettingsPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun queryLaunchableApps(limit: Int = 24): List<InstalledAppItem> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return runCatching {
            val resolved = pm.queryIntentActivities(mainIntent, 0)
            resolved
                .filter { it.activityInfo.packageName != context.packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { ri ->
                    InstalledAppItem(
                        label = ri.loadLabel(pm).toString(),
                        packageName = ri.activityInfo.packageName,
                        icon = runCatching { ri.loadIcon(pm) }.getOrNull(),
                    )
                }
                .sortedBy { it.label.lowercase(Locale.ROOT) }
                .take(limit)
        }.getOrDefault(emptyList())
    }

    fun launchAppByPackage(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun execute(
        parsed: ParsedIntent,
        autoOpenApps: Boolean = true,
        startTimeMs: Long = System.currentTimeMillis(),
    ): CommandExecutionResult {
        val elapsed = { (System.currentTimeMillis() - startTimeMs).coerceAtLeast(1L) }

        return when (parsed.cmd) {
            "TORCH_ON" -> {
                val ok = setTorch(true)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Torch chalu kar di hai!" else "Is device mein camera flash available nahi hai.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = if (ok) "Torch ON" else "No Flash",
                    latencyMs = elapsed(),
                )
            }
            "TORCH_OFF" -> {
                val ok = setTorch(false)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Torch band kar di hai." else "Flashlight control available nahi hai.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = if (ok) "Torch OFF" else "No Flash",
                    latencyMs = elapsed(),
                )
            }
            "TORCH_TOGGLE" -> {
                val next = !_torchEnabled.value
                val ok = setTorch(next)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Torch ${if (next) "chalu" else "band"} kar di." else "Is device par flash available nahi hai.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = if (ok) "Torch ${if (next) "ON" else "OFF"}" else "No Flash",
                    latencyMs = elapsed(),
                )
            }
            "BRIGHTNESS" -> {
                val level = parsed.params["level"]?.toIntOrNull() ?: 35
                val (applied, systemWrote) = setBrightnessPercent(level)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (systemWrote) {
                        "System brightness $applied% kar di gayi."
                    } else {
                        "Screen brightness $applied% preview par lagayi hai. System-wide change ke liye Modify Settings allow karein."
                    },
                    status = if (systemWrote) ExecutionStatus.EXECUTED else ExecutionStatus.NEEDS_PERMISSION,
                    actionTakenLabel = "Brightness $applied%",
                    latencyMs = elapsed(),
                    requestWriteSettings = !systemWrote,
                )
            }
            "VOLUME" -> {
                val result = when {
                    parsed.params.containsKey("level") -> {
                        val applied = setMediaVolumePercent(parsed.params["level"]?.toIntOrNull() ?: 50)
                        "Media volume $applied% set ho gaya." to "Volume $applied%"
                    }
                    parsed.params["direction"] == "up" -> {
                        val applied = adjustMediaVolume(true)
                        "Volume badha kar $applied% kar diya." to "Volume $applied%"
                    }
                    parsed.params["direction"] == "down" -> {
                        val applied = adjustMediaVolume(false)
                        "Volume ghata kar $applied% kar diya." to "Volume $applied%"
                    }
                    else -> {
                        openVolumePanel()
                        "Volume panel khol diya hai." to "Volume Panel"
                    }
                }
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = result.first,
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = result.second,
                    latencyMs = elapsed(),
                )
            }
            "MUTE" -> {
                setMediaVolumePercent(0)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Media volume mute (0%) kar diya hai.",
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Muted 0%",
                    latencyMs = elapsed(),
                )
            }
            "UNMUTE" -> {
                val applied = setMediaVolumePercent(70)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Sound wapas $applied% par chalu kar diya hai.",
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Volume $applied%",
                    latencyMs = elapsed(),
                )
            }
            "ALARM" -> {
                val hour = parsed.params["hour"]?.toIntOrNull() ?: 7
                val minute = parsed.params["minute"]?.toIntOrNull() ?: 0
                val formatted = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
                val launched = if (autoOpenApps) launchAlarm(hour, minute, "Vani Alarm") else false
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (launched) {
                        "$formatted baje ka alarm Clock app mein set ho raha hai."
                    } else {
                        "Alarm $formatted par ready hai — Clock app kholne mein permission ya handler nahi mila."
                    },
                    status = if (launched) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Alarm $formatted",
                    latencyMs = elapsed(),
                )
            }
            "TIMER" -> {
                val secs = parsed.params["seconds"]?.toIntOrNull() ?: 300
                val label = parsed.params["label"] ?: "Vani Timer"
                val launched = if (autoOpenApps) launchTimer(secs, label) else false
                val display = if (secs >= 60) "${secs / 60}m" else "${secs}s"
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (launched) {
                        "$display ka timer chalu kar diya hai!"
                    } else {
                        "Timer $display ready hai par Clock app unavailable mila."
                    },
                    status = if (launched) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Timer $display",
                    latencyMs = elapsed(),
                )
            }
            "CALL" -> {
                val suppliedNumber = parsed.params["number"] ?: ""
                val contact = parsed.params["contact"] ?: "Contact"
                val hasCallPermission = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.CALL_PHONE,
                ) == PackageManager.PERMISSION_GRANTED
                val hasContactsPermission = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.READ_CONTACTS,
                ) == PackageManager.PERMISSION_GRANTED
                val number = suppliedNumber.ifBlank {
                    if (hasContactsPermission) findContactNumber(contact).orEmpty() else ""
                }
                val directCall = number.isNotBlank() && hasCallPermission
                val callIntent = Intent(
                    if (directCall) Intent.ACTION_CALL else Intent.ACTION_DIAL,
                    "tel:${Uri.encode(number)}".toUri(),
                )
                val launched = safeStartActivity(callIntent)
                val status = when {
                    !launched -> ExecutionStatus.ERROR
                    directCall -> ExecutionStatus.EXECUTED
                    number.isBlank() && !hasContactsPermission -> ExecutionStatus.NEEDS_PERMISSION
                    number.isBlank() -> ExecutionStatus.INFO
                    else -> ExecutionStatus.NEEDS_PERMISSION
                }
                val reply = when {
                    !launched -> "Phone app open nahi ho paya."
                    directCall -> "$contact ko call laga rahi hoon."
                    number.isBlank() && !hasContactsPermission -> "Contact dhoondhne ke liye VANI ko Contacts permission dein."
                    number.isBlank() -> "$contact ka number Contacts mein nahi mila."
                    else -> "Number dialer mein khol diya. Bina confirmation call ke liye Phone permission dein."
                }
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = reply,
                    status = status,
                    actionTakenLabel = if (directCall) "Calling $contact" else "Dial $contact",
                    latencyMs = elapsed(),
                )
            }
            "SMS" -> {
                val number = parsed.params["number"] ?: ""
                val launched = openSms(number)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (launched) "Messages app khol diya hai." else "SMS app nahi mila.",
                    status = if (launched) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Open SMS",
                    latencyMs = elapsed(),
                )
            }
            "CAMERA" -> {
                val launched = safeStartActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (launched) "Camera khol diya hai!" else "Camera app nahi mila.",
                    status = if (launched) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Open Camera",
                    latencyMs = elapsed(),
                )
            }
            "OPEN_APP" -> {
                val appKey = parsed.params["app"] ?: ""
                val launched = if (autoOpenApps) launchAppByKeyword(appKey) else false
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (launched) {
                        "${appKey.replaceFirstChar { it.uppercase() }} auto-open ho raha hai!"
                    } else {
                        "Phone par \"$appKey\" app nahi mila ya auto-open off hai."
                    },
                    status = if (launched) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = if (launched) "Opened $appKey" else "App Not Found",
                    latencyMs = elapsed(),
                )
            }
            "WIFI_SETTINGS" -> {
                val ok = openInternetPanel()
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Wi-Fi & Internet panel khol diya hai." else "Settings nahi khul saki.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Wi-Fi Panel",
                    latencyMs = elapsed(),
                )
            }
            "BLUETOOTH_SETTINGS" -> {
                val ok = safeStartActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Bluetooth settings khol di hain.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Bluetooth",
                    latencyMs = elapsed(),
                )
            }
            "AIRPLANE_SETTINGS" -> {
                val ok = safeStartActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Airplane mode settings khol di hain.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Airplane Mode",
                    latencyMs = elapsed(),
                )
            }
            "LOCATION_SETTINGS" -> {
                val ok = safeStartActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Location settings khol di hain.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Location",
                    latencyMs = elapsed(),
                )
            }
            "DISPLAY_SETTINGS" -> {
                val ok = safeStartActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Display settings khol di hain.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Display",
                    latencyMs = elapsed(),
                )
            }
            "MACRO_NIGHT" -> {
                setTorch(false)
                setMediaVolumePercent(15)
                val (_, sysWrote) = setBrightnessPercent(15)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (sysWrote) {
                        "Night mode active: Torch band, volume 15%, brightness 15%."
                    } else {
                        "Night mode active: Torch band, volume 15%, preview brightness 15%."
                    },
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Night Macro",
                    latencyMs = elapsed(),
                )
            }
            "MACRO_STUDY" -> {
                setMediaVolumePercent(0)
                setBrightnessPercent(55)
                val secs = parsed.params["seconds"]?.toIntOrNull() ?: 1500
                if (autoOpenApps) launchTimer(secs, "Study Focus")
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Study mode active: Media mute, brightness 55%, aur 25 min timer set.",
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Study Macro",
                    latencyMs = elapsed(),
                )
            }
            "BATTERY_STATUS" -> {
                val snap = profiler.snapshot()
                val chargingLabel = if (snap.isCharging) "charging par hai" else "charging par nahi hai"
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Battery abhi ${snap.batteryPercent}% hai aur $chargingLabel.",
                    status = ExecutionStatus.INFO,
                    actionTakenLabel = "Battery ${snap.batteryPercent}%",
                    latencyMs = elapsed(),
                )
            }
            "RAM_STATUS" -> {
                val snap = profiler.snapshot()
                val total = String.format(Locale.ROOT, "%.1f", snap.totalRamGb)
                val avail = String.format(Locale.ROOT, "%.1f", snap.availableRamGb)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Phone mein $total GB RAM hai ($avail GB free). Best pack: ${snap.recommendedTier.label}.",
                    status = ExecutionStatus.INFO,
                    actionTakenLabel = "$total GB RAM",
                    latencyMs = elapsed(),
                )
            }
            "STORAGE_STATUS" -> {
                val snap = profiler.snapshot()
                val freeGb = String.format(Locale.ROOT, "%.1f", snap.freeStorageMb / 1024.0)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Internal storage mein $freeGb GB space free hai — 500 MB offline pack aaram se fit hoga!",
                    status = ExecutionStatus.INFO,
                    actionTakenLabel = "$freeGb GB Free",
                    latencyMs = elapsed(),
                )
            }
            "TIME_DATE" -> {
                val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                val dateStr = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date())
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Abhi $timeStr baj rahe hain, aur aaj $dateStr hai.",
                    status = ExecutionStatus.INFO,
                    actionTakenLabel = timeStr,
                    latencyMs = elapsed(),
                )
            }
            "CALC_RESULT" -> {
                val answer = parsed.params["result"].orEmpty()
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = parsed.replyHint,
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "= $answer",
                    latencyMs = elapsed(),
                )
            }
            "UNIT_CONVERT" -> {
                val badge = parsed.params["badge"] ?: "Converted"
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = parsed.replyHint,
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = badge,
                    latencyMs = elapsed(),
                )
            }
            "DATE_INFO" -> {
                val badge = parsed.params["badge"] ?: "Date Info"
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = parsed.replyHint,
                    status = ExecutionStatus.INFO,
                    actionTakenLabel = badge,
                    latencyMs = elapsed(),
                )
            }
            "OFFLINE_QA" -> {
                val badge = parsed.params["badge"] ?: "Smart Tip"
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = parsed.replyHint,
                    status = ExecutionStatus.INFO,
                    actionTakenLabel = badge,
                    latencyMs = elapsed(),
                )
            }
            "MEDIA_PLAY" -> {
                val ok = sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Video/music resume kar diya hai." else "Active media player nahi mila.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Media Play",
                    latencyMs = elapsed(),
                )
            }
            "MEDIA_PAUSE" -> {
                val ok = sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Video/music pause kar diya hai." else "Pause signal bhej diya hai.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Media Pause",
                    latencyMs = elapsed(),
                )
            }
            "MEDIA_NEXT" -> {
                val ok = sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Next video/song chala diya." else "Next signal bhej diya.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Next Media",
                    latencyMs = elapsed(),
                )
            }
            "MEDIA_PREVIOUS" -> {
                val ok = sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Previous video/song laga diya." else "Previous signal bhej diya.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Prev Media",
                    latencyMs = elapsed(),
                )
            }
            "PLAY_VIDEO" -> {
                val appKey = parsed.params["app"].orEmpty().ifBlank { "youtube" }
                val q = parsed.params["query"].orEmpty()
                val ok = playMediaInApp(appKey, q)
                val niceApp = appKey.replaceFirstChar { it.uppercase() }
                val helperEnabled = VaniPlaybackAccessibilityService.isEnabled(context)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = when {
                        !ok -> "Yeh nahi ho paya: $niceApp app ya video link open nahi hua."
                        helperEnabled -> "$niceApp open ho gaya. Play button dhoondhkar dabane ki koshish ki ja rahi hai, lekin playback confirm nahi hua."
                        else -> "$niceApp open ho gaya, par video play confirm nahi hua. Automatic Play ke liye Android Accessibility Settings mein VANI Playback Helper enable karein."
                    },
                    status = if (ok) ExecutionStatus.INFO else ExecutionStatus.ERROR,
                    actionTakenLabel = "Play • $niceApp",
                    latencyMs = elapsed(),
                )
            }
            "YOUTUBE_SEARCH" -> {
                val q = parsed.params["query"].orEmpty()
                val ok = playMediaInApp("youtube", q)
                val helperEnabled = VaniPlaybackAccessibilityService.isEnabled(context)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = when {
                        !ok -> "Yeh nahi ho paya: YouTube open nahi hua."
                        helperEnabled -> "YouTube search khul gaya. Play button dabane ki koshish ki ja rahi hai; playback confirm nahi hua."
                        else -> "YouTube search khul gaya, lekin video play confirm nahi hua. Automatic Play ke liye Android Accessibility Settings mein VANI Playback Helper enable karein."
                    },
                    status = if (ok) ExecutionStatus.INFO else ExecutionStatus.ERROR,
                    actionTakenLabel = "YouTube Play",
                    latencyMs = elapsed(),
                )
            }
            "MAPS_SEARCH" -> {
                val q = parsed.params["query"].orEmpty()
                val geoOk = safeStartActivity(
                    Intent(Intent.ACTION_VIEW, "geo:0,0?q=${Uri.encode(q)}".toUri())
                )
                val ok = geoOk || safeStartActivity(
                    Intent(Intent.ACTION_VIEW, "https://www.google.com/maps/search/${Uri.encode(q)}".toUri())
                )
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Google Maps par \"$q\" khol diya hai." else "Maps nahi khul paya.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Maps Search",
                    latencyMs = elapsed(),
                )
            }
            "WHATSAPP_MSG" -> {
                val ok = launchAppByKeyword("whatsapp") || safeStartActivity(
                    Intent(Intent.ACTION_VIEW, "https://api.whatsapp.com/send".toUri())
                )
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "WhatsApp khol diya hai!" else "Phone par WhatsApp nahi mila.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "WhatsApp",
                    latencyMs = elapsed(),
                )
            }
            "VIBRATE_MODE" -> {
                val ok = runCatching {
                    audioManager?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    true
                }.getOrDefault(false)
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "Phone vibrate mode par set kar diya hai." else "Ringer mode change ke liye DND permission chahiye.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Vibrate Mode",
                    latencyMs = elapsed(),
                )
            }
            "RING_MODE" -> {
                setMediaVolumePercent(70)
                runCatching { audioManager?.ringerMode = AudioManager.RINGER_MODE_NORMAL }
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Ring mode aur sound 70% par chalu kar diya hai.",
                    status = ExecutionStatus.EXECUTED,
                    actionTakenLabel = "Ring Mode",
                    latencyMs = elapsed(),
                )
            }
            "SOUND_SETTINGS" -> {
                val ok = safeStartActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = "Sound settings khol di hain.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.ERROR,
                    actionTakenLabel = "Sound Settings",
                    latencyMs = elapsed(),
                )
            }
            "SEARCH_WEB" -> {
                val q = parsed.params["query"] ?: ""
                val ok = safeStartActivity(
                    Intent(Intent.ACTION_VIEW, "https://www.google.com/search?q=${Uri.encode(q)}".toUri())
                )
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = if (ok) "\"$q\" browser mein khol diya hai." else "Browser nahi mila.",
                    status = if (ok) ExecutionStatus.EXECUTED else ExecutionStatus.INFO,
                    actionTakenLabel = "Web Search",
                    latencyMs = elapsed(),
                )
            }
            else -> {
                CommandExecutionResult(
                    parsed = parsed,
                    replyText = parsed.replyHint,
                    status = ExecutionStatus.CHAT,
                    actionTakenLabel = "Offline Chat",
                    latencyMs = elapsed(),
                )
            }
        }
    }

    private fun sendMediaKey(keyCode: Int): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            val downTime = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(downTime, downTime + 20L, KeyEvent.ACTION_UP, keyCode, 0))
            true
        }.getOrDefault(false)
    }

    private fun playMediaInApp(appKey: String, query: String): Boolean {
        val target = appKey.lowercase(Locale.ROOT).trim()
        val pkgList = knownPackagesMap[target].orEmpty()

        // Arm the opt-in accessibility helper only for the requested target app.
        val requestedPackage = pkgList.firstOrNull()
            ?: if (target == "youtube") "com.google.android.youtube" else null
        if (requestedPackage != null && VaniPlaybackAccessibilityService.isEnabled(context)) {
            VaniPlaybackAccessibilityService.requestPlayAttempt(requestedPackage)
        }

        // 1) Local gallery video playback
        if (target == "gallery") {
            val galleryIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*")
            }
            if (safeStartActivity(galleryIntent)) return true
            return launchAppByKeyword("gallery")
        }

        // 2) Try Android universal MEDIA_PLAY_FROM_SEARCH targeted at the requested app
        if (query.isNotBlank()) {
            for (pkg in pkgList) {
                val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    setPackage(pkg)
                    putExtra(SearchManager.QUERY, query)
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                }
                if (context.packageManager.queryIntentActivities(playIntent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()) {
                    if (safeStartActivity(playIntent)) return true
                }
            }
        }

        // 3) YouTube direct app / web search fallback
        if (target == "youtube") {
            val ytUrl = "https://www.youtube.com/results?search_query=${Uri.encode(query.ifBlank { "trending videos" })}".toUri()
            val ytIntent = Intent(Intent.ACTION_VIEW, ytUrl).apply {
                setPackage("com.google.android.youtube")
            }
            if (safeStartActivity(ytIntent)) return true
            return safeStartActivity(Intent(Intent.ACTION_VIEW, ytUrl))
        }

        // 4) Open the requested video/music app directly, else system-wide media play search
        if (launchAppByKeyword(target)) return true
        if (query.isNotBlank()) {
            val generic = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(SearchManager.QUERY, query)
            }
            if (safeStartActivity(generic)) return true
            return safeStartActivity(
                Intent(Intent.ACTION_VIEW, "https://www.youtube.com/results?search_query=${Uri.encode(query)}".toUri())
            )
        }
        return false
    }

    private val knownPackagesMap = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "chrome" to listOf("com.android.chrome"),
        "maps" to listOf("com.google.android.apps.maps"),
        "instagram" to listOf("com.instagram.android"),
        "spotify" to listOf("com.spotify.music"),
        "vlc" to listOf("org.videolan.vlc"),
        "mx player" to listOf("com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro"),
        "jiocinema" to listOf("com.jio.media.ondemand"),
        "hotstar" to listOf("in.startv.hotstar"),
        "prime video" to listOf("com.amazon.avod.thirdpartyclient"),
        "gmail" to listOf("com.google.android.gm"),
        "telegram" to listOf("org.telegram.messenger"),
        "calendar" to listOf("com.google.android.calendar", "com.android.calendar"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "gallery" to listOf("com.google.android.apps.photos", "com.android.gallery3d"),
        "files" to listOf("com.google.android.apps.nbu.files", "com.android.documentsui"),
        "phone" to listOf("com.google.android.dialer", "com.android.dialer"),
        "messages" to listOf("com.google.android.apps.messaging", "com.android.mms"),
    )

    private fun launchAppByKeyword(keyword: String): Boolean {
        val target = keyword.lowercase(Locale.ROOT).trim()
        if (target == "settings") {
            return safeStartActivity(Intent(Settings.ACTION_SETTINGS))
        }
        knownPackagesMap[target]?.forEach { pkg ->
            if (launchAppByPackage(pkg)) return true
        }
        // Fallback: search discovered launcher activities by label
        val match = queryLaunchableApps(60).firstOrNull {
            it.label.lowercase(Locale.ROOT).contains(target) ||
                it.packageName.lowercase(Locale.ROOT).contains(target)
        }
        return if (match != null) launchAppByPackage(match.packageName) else false
    }

    private fun launchAlarm(hour: Int, minute: Int, label: String): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return safeStartActivity(intent)
    }

    private fun launchTimer(seconds: Int, label: String): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return safeStartActivity(intent)
    }

    private fun findContactNumber(name: String): String? {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return null
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$cleanName%"),
                "${ContactsContract.CommonDataKinds.Phone.IS_PRIMARY} DESC",
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    private fun openDialer(number: String): Boolean {
        val uri = if (number.isNotBlank()) "tel:${Uri.encode(number)}".toUri() else "tel:".toUri()
        return safeStartActivity(Intent(Intent.ACTION_DIAL, uri))
    }

    private fun openSms(number: String): Boolean {
        val uri = if (number.isNotBlank()) "smsto:${Uri.encode(number)}".toUri() else "smsto:".toUri()
        return safeStartActivity(Intent(Intent.ACTION_SENDTO, uri))
    }

    private fun openInternetPanel(): Boolean {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        return safeStartActivity(intent)
    }

    private fun openVolumePanel(): Boolean {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_VOLUME)
        } else {
            Intent(Settings.ACTION_SOUND_SETTINGS)
        }
        return safeStartActivity(intent)
    }

    private fun safeStartActivity(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            if (intent.resolveActivity(context.packageManager) != null ||
                context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
            ) {
                context.startActivity(intent)
                true
            } else {
                // Attempt anyway in case package visibility filtered resolver
                context.startActivity(intent)
                true
            }
        }.getOrDefault(false)
    }

    private fun findTorchCameraId(): String? {
        return runCatching {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager?.cameraIdList?.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    private fun readMediaVolumePercent(): Int {
        val am = audioManager ?: return 50
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur * 100f) / max).toInt().coerceIn(0, 100)
    }

    private fun readBrightnessPercent(): Int {
        return runCatching {
            val raw = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            ((raw * 100f) / 255f).toInt().coerceIn(5, 100)
        }.getOrDefault(60)
    }
}
