package com.madrasati.gate.data

import android.content.Context

class GateCloudRepository(context: Context) {
    val store = GateLocalAndHttp(context)
    val rosterService = GateRosterService(store)
    val attendanceService = GateAttendanceService(store)
}
