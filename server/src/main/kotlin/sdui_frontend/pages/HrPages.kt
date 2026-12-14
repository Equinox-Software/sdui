package sdui_frontend.pages

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.LeaveRequest
import sdui_frontend.domain.LeaveStatus
import sdui_frontend.domain.LeaveType
import sdui_frontend.domain.Shift
import sdui_frontend.domain.ShiftStatus
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.viewmodel.TimeClockUiState
import sdui_frontend.viewmodel.TimeClockViewModel

/** Formats minutes as `7 h 05 min`, keeping the sign for negative overtime balances. */
internal fun formatMinutes(minutes: Int): String {
    val sign = if (minutes < 0) "-" else ""
    val abs = kotlin.math.abs(minutes)
    return "$sign${abs / 60} h ${"%02d".format(abs % 60)} min"
}

private fun leaveStatusColor(status: LeaveStatus): Long = when (status) {
    LeaveStatus.PENDING -> C_AMBER
    LeaveStatus.APPROVED -> C_SUCCESS
    LeaveStatus.REJECTED -> 0xFFB3261E
}

private fun UiScope.leaveRow(messages: Messages, request: LeaveRequest, showName: Boolean, employeeId: String?) {
    Column(Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(6)) {
        Text(
            (if (request.type == LeaveType.SICK) "🤒 " else "🏖 ") +
                (if (showName) "${request.employeeName} · " else "") +
                messages["time.leave.type." + request.type.name.lowercase()],
            Modifier.color(C_INK).fontSize(15).bold(),
        )
        Text(
            messages.format("time.leave.range", request.from, request.to, request.days),
            Modifier.color(C_MUTED).fontSize(13),
        )
        Text(
            messages["time.leave.status." + request.status.name.lowercase()],
            Modifier.color(leaveStatusColor(request.status)).fontSize(13).bold(),
        )
        if (showName && request.status == LeaveStatus.PENDING) {
            val keep = listOfNotNull(employeeId?.let { "employee" to it }).toTypedArray()
            Row(Modifier.fillMaxWidth().spacing(8)) {
                Button(
                    messages["time.leave.approve"],
                    Modifier.weight(1f).color(C_SUCCESS).corner(14).fontSize(14).bold(),
                ) { navigate("inhouse/time", "approve" to request.id, *keep) }
                Button(
                    messages["time.leave.reject"],
                    Modifier.weight(1f).color(C_GHOST).corner(14).fontSize(14).bold(),
                ) { navigate("inhouse/time", "reject" to request.id, *keep) }
            }
        }
    }
}

private fun UiScope.shiftCard(messages: Messages, employeeId: String, open: Shift?) {
    val (label, color) = when (open?.status) {
        ShiftStatus.ACTIVE -> messages["time.status.active"] to C_SUCCESS
        ShiftStatus.PAUSED -> messages["time.status.paused"] to C_AMBER
        else -> messages["time.status.off"] to C_MUTED
    }
    card {
        Text(label, Modifier.color(color).fontSize(18).bold())
        open?.let {
            Text(messages.format("time.since", it.startedAt), Modifier.color(C_MUTED).fontSize(13))
            Text(messages.format("time.worked", formatMinutes(it.workedMinutes)), Modifier.color(C_INK).fontSize(14))
        }
        when (open?.status) {
            ShiftStatus.ACTIVE -> Row(Modifier.fillMaxWidth().spacing(8)) {
                Button(
                    messages["time.pause"],
                    Modifier.weight(1f).color(C_GHOST).corner(14).fontSize(15).bold(),
                ) { navigate("inhouse/time", "employee" to employeeId, "clock" to "pause") }
                Button(
                    messages["time.clockOut"],
                    Modifier.weight(1f).color(C_ROSE).corner(14).fontSize(15).bold(),
                ) { navigate("inhouse/time", "employee" to employeeId, "clock" to "out") }
            }
            ShiftStatus.PAUSED -> Row(Modifier.fillMaxWidth().spacing(8)) {
                Button(
                    messages["time.resume"],
                    Modifier.weight(1f).color(C_SUCCESS).corner(14).fontSize(15).bold(),
                ) { navigate("inhouse/time", "employee" to employeeId, "clock" to "in") }
                Button(
                    messages["time.clockOut"],
                    Modifier.weight(1f).color(C_ROSE).corner(14).fontSize(15).bold(),
                ) { navigate("inhouse/time", "employee" to employeeId, "clock" to "out") }
            }
            else -> primaryButton(messages["time.clockIn"]) {
                navigate("inhouse/time", "employee" to employeeId, "clock" to "in")
            }
        }
    }
}

fun timeClockView(messages: Messages, state: TimeClockUiState): AppComponent =
    LazyColumn(Modifier.fillMaxWidth().padding(16).spacing(12)) {
        val employee = state.employee
        hero(
            messages["time.title"],
            employee?.let { "${it.name} · ${it.role}" } ?: messages["time.subtitle"],
            badge = state.overtime?.let { messages.format("time.overtimeBadge", formatMinutes(it.balanceMinutes)) },
            color = C_ROSE,
        )
        state.noticeKey?.let { key ->
            Column(Modifier.fillMaxWidth().color(C_SUCCESS_BG).corner(16).padding(14)) {
                Text(messages[key], Modifier.color(C_INK).fontSize(14).bold())
            }
        }
        sectionTitle(messages["time.employee"])
        ChipGroup(
            key = "employee",
            options = state.employees.map { it.id },
            selected = employee?.id,
            label = state.employees.joinToString(" · ") { "${it.id} ${it.name.substringBefore(' ')}" },
            modifier = Modifier.fillMaxWidth(),
        ) {
            carry("employee")
            navigate("inhouse/time")
        }
        if (employee == null) {
            card { Text(messages["time.noEmployees"], Modifier.color(C_MUTED).fontSize(14)) }
            return@LazyColumn
        }

        sectionTitle(messages["time.shift"])
        shiftCard(messages, employee.id, state.openShift)

        state.overtime?.let { account ->
            sectionTitle(messages["time.overtime"])
            card {
                Text(
                    formatMinutes(account.balanceMinutes),
                    Modifier.color(if (account.balanceMinutes < 0) 0xFFB3261E else C_INK).fontSize(26).bold(),
                )
                Text(messages.format("time.overtimeUsed", formatMinutes(account.usedMinutes)), Modifier.color(C_MUTED).fontSize(13))
            }
        }

        if (state.history.isNotEmpty()) {
            sectionTitle(messages["time.history"])
            state.history.take(5).forEach { shift ->
                Column(Modifier.fillMaxWidth().color(C_CARD).corner(18).padding(14).spacing(2)) {
                    Text(shift.startedAt, Modifier.color(C_INK).fontSize(15).bold())
                    Text(
                        messages.format("time.worked", formatMinutes(shift.workedMinutes)) +
                            if (shift.overtimeMinutes > 0) " · +" + formatMinutes(shift.overtimeMinutes) else "",
                        Modifier.color(C_MUTED).fontSize(13),
                    )
                }
            }
        }

        sectionTitle(messages["time.leave"])
        card {
            Dropdown(
                key = "leave-type",
                options = LeaveType.entries.map { it.name },
                selected = LeaveType.VACATION.name,
                label = messages["time.leave.typeLabel"],
                modifier = Modifier.fillMaxWidth(),
            )
            DatePicker(key = "leave-from", label = messages["time.leave.from"], modifier = Modifier.fillMaxWidth())
            DatePicker(key = "leave-to", label = messages["time.leave.to"], modifier = Modifier.fillMaxWidth())
            TextField(
                "leave-days",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["time.leave.days"],
                validation = Validation(required = true, message = messages["time.leave.daysHint"]),
            )
            primaryButton(messages["time.leave.request"]) {
                carry("leave-type", "leave-from", "leave-to", "leave-days")
                navigate("inhouse/time", "employee" to employee.id, "leave" to "1")
            }
        }
        if (state.leave.isEmpty()) {
            card { Text(messages["time.leave.none"], Modifier.color(C_MUTED).fontSize(14)) }
        }
        state.leave.forEach { leaveRow(messages, it, showName = false, employeeId = employee.id) }

        if (state.pendingLeave.isNotEmpty()) {
            sectionTitle(messages["time.leave.pending"])
            state.pendingLeave.forEach { leaveRow(messages, it, showName = true, employeeId = employee.id) }
        }
    }

suspend fun timeClockPage(messages: Messages, api: BackendApi, vararg input: Pair<String, Any?>): AppComponent =
    timeClockView(messages, TimeClockViewModel(api).uiState(PageInput.of(*input), PageContext(messages)))
