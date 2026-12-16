package com.repdayrise.app.tile

import android.content.Context
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.repdayrise.app.MainActivity
import com.repdayrise.app.wear.TodayStore
import com.repdayrise.app.wear.WearSnapshot

private const val RESOURCES_VERSION = "1"
private const val SUNRISE = 0xFFF2803E.toInt()
private const val TRACK = 0xFF242736.toInt()
private const val GOLD = 0xFFFFC14D.toInt()

/** Today's progress ring. Refreshed whenever the phone pushes a snapshot (see TodayStore.save). */
class TodayTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val snapshot = TodayStore.current(applicationContext)?.takeUnless { TodayStore.isStale(it) }
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(applicationContext, requestParams, snapshot)))
                .build()
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture {
            ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build()
        }
}

private fun layout(context: Context, request: RequestBuilders.TileRequest, snapshot: WearSnapshot?): LayoutElementBuilders.LayoutElement =
    materialScope(context, request.deviceConfiguration) {
        val count = if (snapshot == null) "–" else "${snapshot.done}/${snapshot.total}"
        val caption = when {
            snapshot == null -> "Open on phone"
            snapshot.total > 0 && snapshot.done == snapshot.total -> "All done"
            else -> "habits today"
        }
        val streak = snapshot?.perfectStreak ?: 0
        primaryLayout(
            titleSlot = { text("Dayrise".layoutString) },
            mainSlot = {
                LayoutElementBuilders.Box.Builder()
                    .setWidth(expand())
                    .setHeight(expand())
                    .addContent(
                        circularProgressIndicator(
                            staticProgress = snapshot?.progress ?: 0f,
                            colors = ProgressIndicatorColors(
                                indicatorColor = LayoutColor(SUNRISE),
                                trackColor = LayoutColor(TRACK),
                            ),
                        ),
                    )
                    .addContent(
                        LayoutElementBuilders.Column.Builder()
                            .addContent(text(count.layoutString, typography = Typography.DISPLAY_SMALL))
                            .addContent(text(caption.layoutString, typography = Typography.LABEL_SMALL))
                            .build(),
                    )
                    .build()
            },
            bottomSlot = if (streak > 0) {
                { text("$streak-day streak".layoutString, typography = Typography.LABEL_SMALL, color = LayoutColor(GOLD)) }
            } else null,
            onClick = openApp(context),
        )
    }

private fun openApp(context: Context): ModifiersBuilders.Clickable =
    ModifiersBuilders.Clickable.Builder()
        .setId("open")
        .setOnClick(
            ActionBuilders.LaunchAction.Builder()
                .setAndroidActivity(
                    ActionBuilders.AndroidActivity.Builder()
                        .setPackageName(context.packageName)
                        .setClassName(MainActivity::class.java.name)
                        .build(),
                )
                .build(),
        )
        .build()
