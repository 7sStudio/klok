package com.sevenstudio.klok.system

import android.content.Context
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import com.sevenstudio.klok.AppContainer
import com.sevenstudio.klok.CadenceApplication
import kotlinx.coroutines.CancellationException

private val Id = ActionParameters.Key<Long>("id")
private val On = ActionParameters.Key<Boolean>("on")
private val At = ActionParameters.Key<Long>("at")
private val Minutes = ActionParameters.Key<Int>("minutes")

/** A press on a widget. Every widget shows the result before the process may go to sleep again. */
abstract class WidgetPress : ActionCallback {
    internal abstract suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters)

    final override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (!isUserUnlocked(context)) return
        try {
            act(context, (context.applicationContext as CadenceApplication).container, parameters)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Log.e("KlokWidgets", "Press failed", t)
        }
        WidgetRefresh.pressed(context, GlanceAppWidgetManager(context).getAppWidgetId(glanceId))
        WidgetRefresh.all(context)
    }
}

class SwitchGroup : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) =
        app.repository.setGroupEnabled(parameters[Id]!!, parameters[On]!!)

    companion object {
        fun to(groupId: Long, on: Boolean): Action = actionRunCallback<SwitchGroup>(actionParametersOf(Id to groupId, On to on))
    }
}

class SwitchAlarm : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) =
        app.repository.setAlarmEnabled(parameters[Id]!!, parameters[On]!!)

    companion object {
        fun to(alarmId: Long, on: Boolean): Action = actionRunCallback<SwitchAlarm>(actionParametersOf(Id to alarmId, On to on))
    }
}

/** Skips the alarm shown; for a group, everything it has planned for that day. */
class SkipNext : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) {
        Skips.skip(context, app, parameters[Id]!!, parameters[At]!!)
    }

    companion object {
        fun of(next: NextRing): Action = actionRunCallback<SkipNext>(actionParametersOf(Id to next.alarm.id, At to next.at))
    }
}

class UndoSkip : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) = Skips.undo(context, app.repository)
}

class ResumeGroup : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) =
        app.repository.clearGroupSkip(parameters[Id]!!)

    companion object {
        fun of(groupId: Long): Action = actionRunCallback<ResumeGroup>(actionParametersOf(Id to groupId))
    }
}

/** Moves the whole group, today and every day after. The other direction undoes it. */
class ShiftGroup : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) =
        app.repository.shiftGroupAlarms(parameters[Id]!!, parameters[Minutes]!!)

    companion object {
        fun by(groupId: Long, minutes: Int): Action = actionRunCallback<ShiftGroup>(actionParametersOf(Id to groupId, Minutes to minutes))
    }
}

class StartNap : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) {
        Naps.start(context, app.repository, parameters[Minutes]!!, app.timeProvider.nowZonedDateTime())
    }

    companion object {
        fun of(minutes: Int): Action = actionRunCallback<StartNap>(actionParametersOf(Minutes to minutes))
    }
}

class CancelNap : WidgetPress() {
    override suspend fun act(context: Context, app: AppContainer, parameters: ActionParameters) = Naps.cancel(context, app.repository)
}
