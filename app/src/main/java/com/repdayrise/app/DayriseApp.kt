package com.repdayrise.app

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.repdayrise.app.data.DataChangeListener
import com.repdayrise.app.data.DataBackup
import com.repdayrise.app.data.HabitRepository
import com.repdayrise.app.data.SettingsRepository
import com.repdayrise.app.data.account.SyncRepository
import com.repdayrise.app.data.cloud.CloudBackupRepository
import com.repdayrise.app.data.db.DayriseDatabase
import com.repdayrise.app.data.health.HealthConnectManager
import com.repdayrise.app.data.health.HealthSync
import com.repdayrise.app.data.hevy.HevyRepository
import com.repdayrise.app.data.hevy.HevyWorker
import com.repdayrise.app.data.hevy.KeystoreVault
import com.repdayrise.app.data.sharing.SharingRepository
import com.repdayrise.app.data.model.AppIcon
import com.repdayrise.app.domain.HabitLogic
import com.repdayrise.app.notifications.Channels
import com.repdayrise.app.notifications.ReminderScheduler
import com.repdayrise.app.wear.WearBridge
import com.repdayrise.app.widget.WidgetUpdater
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek

class DayriseApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Channels.ensure(this)
        publishWidgetPreviewsOnce()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                container.sync.onForeground()
                container.hevy.onForeground()
            }
            override fun onStop(owner: LifecycleOwner) = container.sync.onBackground()
        })
    }

    /** Generated widget previews (Android 15+) are rate limited, so publish once per app version. */
    private fun publishWidgetPreviewsOnce() {
        val prefs = getSharedPreferences("widget_previews", MODE_PRIVATE)
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).longVersionCode }.getOrDefault(0L)
        if (prefs.getLong("published_version", -1L) == version) return
        container.appScope.launch {
            container.widgetUpdater.publishPreviews()
            prefs.edit().putLong("published_version", version).apply()
        }
    }
}

class AppContainer(val context: Context) {
    private val errorHandler = CoroutineExceptionHandler { _, e -> Log.e("DayriseApp", "Background task failed", e) }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + errorHandler)
    val db: DayriseDatabase = DayriseDatabase.create(context)
    val settings = SettingsRepository(context)
    val repository = HabitRepository(db, appScope)
    val backup = DataBackup(context, db, repository)
    val health = HealthConnectManager(context)
    val healthSync = HealthSync(repository, health)
    val reminderScheduler = ReminderScheduler(context)
    val widgetUpdater = WidgetUpdater(context)
    val sharing = SharingRepository(context, repository, settings, appScope)
    val cloud = CloudBackupRepository(context, backup, sharing::serverUrl, appScope)
    val sync = SyncRepository(context, db, repository, sharing::serverUrl, appScope)
    val hevy = HevyRepository(context.noBackupFilesDir, db, KeystoreVault(), appScope, onEntriesChanged = { repository.listener?.onEntriesChanged() }, background = HevyWorker.schedule(context), logic = ::logicFromSettings)

    @Volatile private var weekStartsMonday = true

    init {
        repository.listener = object : DataChangeListener {
            override fun onHabitsChanged() {
                appScope.launch {
                    reminderScheduler.scheduleAll(repository.getAllHabitsOnce())
                    widgetUpdater.updateAll()
                }
                appScope.launch { WearBridge.push(context) }
                appScope.launch { hevy.recount() } // a habit may have just been linked to Hevy
                sharing.requestSync()
                cloud.requestSync()
                sync.requestSync()
            }

            override fun onEntriesChanged() {
                appScope.launch { widgetUpdater.updateAll() }
                appScope.launch { WearBridge.push(context) }
                sharing.requestSync()
                cloud.requestSync()
                sync.requestSync()
            }

            override fun onLayoutChanged() {
                cloud.requestSync()
                sync.requestSync()
            }
        }
        appScope.launch {
            settings.settings.collect {
                if (weekStartsMonday != it.weekStartsMonday) {
                    sharing.requestSync()
                    appScope.launch { hevy.recount() } // a habit's first week may now start on another day
                }
                weekStartsMonday = it.weekStartsMonday
            }
        }
    }

    fun logic(): HabitLogic = HabitLogic(if (weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY)

    suspend fun logicFromSettings(): HabitLogic {
        val s = settings.settings.first()
        return HabitLogic(if (s.weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY)
    }

    /** Switches the launcher icon by toggling activity-aliases. */
    fun applyAppIcon(icon: AppIcon) {
        val pm = context.packageManager
        val pkg = context.packageName
        val target = ComponentName(pkg, "$pkg.${icon.alias}")
        // Enable the target first so a launcher entry always exists, then disable the other aliases.
        // MainActivity itself stays enabled so notifications and widgets can always open it.
        pm.setComponentEnabledSetting(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        AppIcon.entries.filter { it != icon }.forEach {
            pm.setComponentEnabledSetting(ComponentName(pkg, "$pkg.${it.alias}"), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}

val Context.dayriseApp: DayriseApp get() = applicationContext as DayriseApp
val Context.container: AppContainer get() = dayriseApp.container
