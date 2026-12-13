package com.btsoftware.launcher.widget

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import com.btsoftware.launcher.data.db.SystemWidgetDao
import com.btsoftware.launcher.data.db.SystemWidgetEntity
import com.btsoftware.launcher.data.model.SystemWidgetModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * BTWidgetManager — standard Android AppWidgetHost support: pick, place,
 * resize and remove third-party system widgets on any home grid page.
 */
class BTWidgetManager(
    context: Context,
    private val dao: SystemWidgetDao
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(appContext)

    /** AppWidgetHost id must be stable across process restarts. */
    val host: AppWidgetHost = AppWidgetHost(appContext, HOST_ID)

    private val _widgets = MutableStateFlow<List<SystemWidgetModel>>(emptyList())
    val widgets: StateFlow<List<SystemWidgetModel>> = _widgets.asStateFlow()

    /** Installed widget providers for the in-app picker. */
    data class ProviderInfo(
        val component: ComponentName,
        val label: String,
        val minWidth: Int,
        val minHeight: Int,
        val configure: ComponentName?
    )

    fun startListening() {
        runCatching { host.startListening() }
        scope.launch { reload() }
    }

    fun stopListening() {
        runCatching { host.stopListening() }
    }

    private suspend fun reload() {
        val stored = dao.getAll()
        // Drop rows whose widget id was reclaimed by the system.
        val valid = stored.filter { runCatching { appWidgetManager.getAppWidgetInfo(it.appWidgetId) }.getOrNull() != null }
        for (gone in stored.filter { it !in valid }) {
            dao.delete(gone.id)
            runCatching { host.deleteAppWidgetId(gone.appWidgetId) }
        }
        _widgets.value = valid.map { it.toModel() }
    }

    fun providers(): List<ProviderInfo> {
        val installed = runCatching { appWidgetManager.installedProviders }.getOrDefault(emptyList())
        return installed.mapNotNull { info ->
            val pkg = info.provider.packageName
            if (pkg == appContext.packageName) return@mapNotNull null
            ProviderInfo(
                component = info.provider,
                label = info.label?.toString() ?: pkg.substringAfterLast('.'),
                minWidth = info.minWidth,
                minHeight = info.minHeight,
                configure = info.configure
            )
        }.sortedBy { it.label.lowercase() }
    }

    /**
     * Pick flow: allocate an id and hand it to the system widget picker,
     * which binds the chosen provider to our host. On success the widget is
     * placed at the first free grid cell of [page].
     */
    fun launchSystemPicker(activity: Activity, page: Int) {
        pendingPage = page
        val appWidgetId = runCatching { host.allocateAppWidgetId() }.getOrNull() ?: return
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, "")
        }
        activity.startActivityForResult(intent, REQUEST_PICK)
    }

    /** Called from MainActivity.onActivityResult. */
    fun onPickResult(requestCode: Int, resultCode: Int, data: Intent?, onPlaced: (SystemWidgetModel) -> Unit) {
        if (requestCode != REQUEST_PICK) return
        val appWidgetId = data?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (resultCode != Activity.RESULT_OK || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                runCatching { host.deleteAppWidgetId(appWidgetId) }
            }
            return
        }
        scope.launch {
            val page = pendingPage
            val cell = firstFreeCell(page)
            val info = runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull()
            val label = info?.provider
                ?.let { cn ->
                    runCatching {
                        appContext.packageManager
                            .getActivityInfo(cn, 0)
                            .loadLabel(appContext.packageManager)
                            .toString()
                    }.getOrNull()
                }
                ?: "Widget"
            val entity = SystemWidgetEntity(
                appWidgetId = appWidgetId,
                page = page,
                row = cell.first,
                col = cell.second,
                spanCols = 2,
                spanRows = 2,
                label = label
            )
            val id = dao.upsert(entity)
            reload()
            onPlaced(entity.copy(id = id).toModel())
        }
    }

    /** Where the next picked widget should land (set before launching picker). */
    var pendingPage: Int = 0

    fun resize(id: Long, deltaCols: Int, deltaRows: Int) {
        scope.launch {
            val current = dao.getAll().firstOrNull { it.id == id } ?: return@launch
            val grid = com.btsoftware.launcher.core.LauncherGraphOrNull?.config?.value?.gridMode
                ?: com.btsoftware.launcher.data.model.GridMode.FOUR_BY_FIVE
            val spanCols = (current.spanCols + deltaCols).coerceIn(1, grid.cols)
            val spanRows = (current.spanRows + deltaRows).coerceIn(1, grid.rows)
            dao.upsert(current.copy(spanCols = spanCols, spanRows = spanRows))
            reload()
        }
    }

    fun remove(id: Long) {
        scope.launch {
            val current = dao.getAll().firstOrNull { it.id == id }
            if (current != null) {
                runCatching { host.deleteAppWidgetId(current.appWidgetId) }
                dao.delete(id)
            }
            reload()
        }
    }

    /** Create the platform view for a placed widget (bound to our host). */
    fun createView(context: Context, appWidgetId: Int): View? {
        val info = runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull()
            ?: return null
        return runCatching { host.createView(context, appWidgetId, info) }.getOrNull()
    }

    /** Best-effort cell allocation when nothing is placed yet. */
    private fun firstFreeCell(page: Int): Pair<Int, Int> {
        val grid = com.btsoftware.launcher.core.LauncherGraphOrNull?.config?.value?.gridMode
            ?: com.btsoftware.launcher.data.model.GridMode.FOUR_BY_FIVE
        val taken = _widgets.value.filter { it.page == page }.map { it.row to it.col }.toSet()
        for (r in 0 until grid.rows) {
            for (c in 0 until grid.cols) {
                if ((r to c) !in taken) return r to c
            }
        }
        return 0 to 0
    }

    private fun SystemWidgetEntity.toModel() = SystemWidgetModel(
        id = id,
        appWidgetId = appWidgetId,
        page = page,
        row = row,
        col = col,
        spanCols = spanCols,
        spanRows = spanRows,
        label = label
    )

    companion object {
        const val HOST_ID = 0x4254_0001 // 'BT' host
        const val REQUEST_PICK = 9021
    }
}
