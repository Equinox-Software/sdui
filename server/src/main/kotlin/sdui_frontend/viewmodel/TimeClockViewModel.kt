package sdui_frontend.viewmodel

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.Employee
import sdui_frontend.domain.LeaveRequest
import sdui_frontend.domain.LeaveStatus
import sdui_frontend.domain.LeaveType
import sdui_frontend.domain.OvertimeAccount
import sdui_frontend.domain.Shift
import sdui_frontend.domain.ShiftStatus
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.mvvm.PageViewModel

/** State of the time clock: one employee's shift, overtime and leave, plus the team's pending leave. */
data class TimeClockUiState(
    val employees: List<Employee>,
    val employee: Employee?,
    /** The open (active or paused) shift, if any. */
    val openShift: Shift?,
    /** Closed shifts, newest first. */
    val history: List<Shift>,
    val overtime: OvertimeAccount?,
    val leave: List<LeaveRequest>,
    /** Pending leave of the whole team, for approval. */
    val pendingLeave: List<LeaveRequest>,
    /** Message key of the last action's outcome, if any. */
    val noticeKey: String?,
)

/**
 * Intents: `clock` = in | pause | out, `leave=1` with leave-type/leave-from/
 * leave-to/leave-days, `approve`/`reject` = leave request id.
 */
class TimeClockViewModel(private val api: BackendApi) : PageViewModel<TimeClockUiState> {

    override suspend fun uiState(input: PageInput, context: PageContext): TimeClockUiState {
        val employees = api.employees()
        val employee = input.stringOrBlank("employee")?.let { id -> employees.firstOrNull { it.id == id } }
            ?: employees.firstOrNull()

        var noticeKey: String? = null
        if (employee != null) {
            when (input.stringOrNull("clock")) {
                "in" -> { api.clockIn(employee.id); noticeKey = "time.notice.in" }
                "pause" -> noticeKey = api.pauseShift(employee.id)?.let { "time.notice.pause" } ?: "time.notice.noShift"
                "out" -> noticeKey = api.clockOut(employee.id)?.let { "time.notice.out" } ?: "time.notice.noShift"
            }
            if (input.has("leave")) {
                val type = LeaveType.entries.firstOrNull { it.name == input.string("leave-type") } ?: LeaveType.VACATION
                val from = input.string("leave-from").trim()
                val to = input.string("leave-to").trim().ifBlank { from }
                val days = input.int("leave-days", 0)
                noticeKey = if (from.isBlank() || days <= 0) {
                    "time.notice.leaveInvalid"
                } else {
                    api.requestLeave(employee.id, type, from, to, days)
                    "time.notice.leave"
                }
            }
        }
        input.stringOrNull("approve")?.let { api.approveLeave(it); noticeKey = "time.notice.approved" }
        input.stringOrNull("reject")?.let { api.rejectLeave(it); noticeKey = "time.notice.rejected" }

        val shifts = employee?.let { api.shifts(it.id) }.orEmpty()
        return TimeClockUiState(
            employees = employees,
            employee = employee,
            openShift = shifts.firstOrNull { it.status != ShiftStatus.CLOSED },
            history = shifts.filter { it.status == ShiftStatus.CLOSED },
            overtime = employee?.let { api.overtimeAccount(it.id) },
            leave = employee?.let { api.leaveRequests(it.id) }.orEmpty(),
            pendingLeave = api.allLeaveRequests().filter { it.status == LeaveStatus.PENDING },
            noticeKey = noticeKey,
        )
    }
}
