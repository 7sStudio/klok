package com.sevenstudio.klok.engine

import com.sevenstudio.klok.contract.TimeProvider
import java.time.ZoneId

class SystemTimeProvider : TimeProvider {
    override fun nowEpochMillis(): Long = System.currentTimeMillis()
    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}
