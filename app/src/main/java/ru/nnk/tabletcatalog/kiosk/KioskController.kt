package ru.nnk.tabletcatalog.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import ru.nnk.tabletcatalog.MainActivity

/** Exists only to make the app a device owner of a dedicated showroom tablet. */
class KioskAdminReceiver : DeviceAdminReceiver()

/** The home screen of a kiosk tablet: opens the catalogue and steps aside. */
class KioskHomeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

/**
 * Kiosk mode for a showroom tablet.
 *
 * - **Device owner** (tablet provisioned once over adb, see README): full lock task. No status
 *   bar, no Home or Recents, no notifications; the catalogue is also the home screen, so it
 *   comes back by itself after a reboot.
 * - **Any tablet**: Android's screen pinning. The system asks once to pin the app; leaving
 *   needs the system gesture (and the device PIN if the owner turned that on in Settings).
 *
 * In both cases the catalogue returns to its home screen after a pause and keeps the screen on.
 * Only the service menu, behind the PIN, switches the mode off.
 */
class KioskController(private val activity: Activity) {

    private val dpm = activity.getSystemService(DevicePolicyManager::class.java)
    private val am = activity.getSystemService(ActivityManager::class.java)
    private val admin = ComponentName(activity, KioskAdminReceiver::class.java)
    private val homeTrampoline = ComponentName(activity, KioskHomeActivity::class.java)
    private val prefs = activity.getSharedPreferences("kiosk", Context.MODE_PRIVATE)

    var enabled by mutableStateOf(prefs.getBoolean(KEY_ENABLED, false))
        private set

    /** PIN set on the tablet; null means the one from catalog.json. */
    var pinOverride by mutableStateOf(prefs.getString(KEY_PIN, null))
        private set

    /** Idle timeout chosen on the tablet; null means the one from catalog.json. */
    var idleOverride by mutableStateOf(prefs.getInt(KEY_IDLE, 0).takeIf { it > 0 })
        private set

    val isDeviceOwner: Boolean get() = dpm.isDeviceOwnerApp(activity.packageName)

    val isLocked: Boolean get() = am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE

    fun setPin(pin: String) {
        require(KioskRules.isValidPin(pin))
        prefs.edit().putString(KEY_PIN, pin).apply()
        pinOverride = pin
    }

    fun setIdle(seconds: Int) {
        prefs.edit().putInt(KEY_IDLE, seconds).apply()
        idleOverride = seconds
    }

    fun enable() {
        prefs.edit().putBoolean(KEY_ENABLED, true).apply()
        enabled = true
        apply(userAction = true)
    }

    fun disable() {
        prefs.edit().putBoolean(KEY_ENABLED, false).apply()
        enabled = false
        if (isLocked) runCatching { activity.stopLockTask() }.onFailure { Log.w(TAG, "stopLockTask", it) }
        if (isDeviceOwner) {
            dpm.clearPackagePersistentPreferredActivities(admin, activity.packageName)
            setHomeAlias(false)
            dpm.setLockTaskPackages(admin, emptyArray())
            runCatching { dpm.setKeyguardDisabled(admin, false) }
        }
        window(false)
    }

    /** From onResume: a device-owner kiosk re-locks itself (after a reboot, a crash, an update). */
    fun onResume() {
        if (enabled) apply(userAction = false) else window(false)
    }

    private fun apply(userAction: Boolean) {
        window(true)
        if (isDeviceOwner) {
            dpm.setLockTaskPackages(admin, arrayOf(activity.packageName))
            if (Build.VERSION.SDK_INT >= 28) {
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
            setHomeAlias(true)
            val home = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addPersistentPreferredActivity(admin, home, homeTrampoline)
            // No swipe-to-unlock screen after a reboot: the showroom tablet opens straight into the
            // catalogue. (Android refuses this while a screen-lock PIN is set; then it stays.)
            runCatching { dpm.setKeyguardDisabled(admin, true) }
            if (!isLocked) startLockTask()
        } else if (userAction && !isLocked) {
            // Screen pinning asks the user every time: only when the mode is switched on by hand.
            startLockTask()
        }
    }

    private fun startLockTask() {
        runCatching { activity.startLockTask() }.onFailure { Log.w(TAG, "startLockTask", it) }
    }

    private fun setHomeAlias(on: Boolean) {
        activity.packageManager.setComponentEnabledSetting(
            homeTrampoline,
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    private fun window(kiosk: Boolean) {
        val w = activity.window
        val controller = WindowCompat.getInsetsController(w, w.decorView)
        if (kiosk) {
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        private const val TAG = "Kiosk"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PIN = "pin"
        private const val KEY_IDLE = "idle"
    }
}
