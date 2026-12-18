package com.sevenstudio.klok.contract

/**
 * Notifies Android system surfaces (Glance Home Widget and Quick Settings Tile)
 * whenever alarm groups, active alarms, or ringing state changes.
 */
interface WidgetAndTileUpdater {
    fun notifyStateChanged()
}
