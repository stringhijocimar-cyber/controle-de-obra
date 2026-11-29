package br.com.obracontrol

import java.time.LocalDate

internal enum class AgendaKind(val label: String) {
    STAGE("Etapa"), ACTIVITY("Atividade de mão de obra"), DELIVERY("Entrega"), LABOR_PAYMENT("Mão de obra"), PURCHASE_PAYMENT("Pagamento de compra");

    val costKind: CostKind?
        get() = when (this) {
            LABOR_PAYMENT -> CostKind.LABOR
            PURCHASE_PAYMENT -> CostKind.MATERIAL
            else -> null
        }
}

internal enum class AgendaWindow(val label: String) {
    OVERDUE("Atrasados"), NEXT_SEVEN_DAYS("Até 7 dias"), LATER("Depois de 7 dias"), UNSCHEDULED("Sem data");
}

internal data class AgendaEntry(
    val targetId: String,
    val kind: AgendaKind,
    val name: String,
    val date: LocalDate?,
    val amount: Long? = null,
    val detail: String = "",
    val scheduleId: String? = null,
    val activityId: String? = null,
) {
    val key get() = "${kind.name}:$targetId:${scheduleId.orEmpty()}" + activityId?.let { ":$it" }.orEmpty()
    val isPayment get() = kind.costKind != null
}

internal class WorkAgenda(project: Project, balance: Balance, val today: LocalDate) {
    val cutoff: LocalDate = today.plusDays(7)
    val entries: List<AgendaEntry> = buildList {
        val schedule = ActivitySchedule(project)
        project.stages.filter { it.laborProgress < 100 }.forEach { stage ->
            add(AgendaEntry(stage.id, AgendaKind.STAGE, stage.name, if (!stage.hasScheduleConstraints) stage.plannedEnd else schedule.stagePeriods[stage.id]?.end,
                detail = "${stage.status} · ${stage.laborProgress}% concluído"))
        }
        project.purchases.filter { it.deliveryExpected != null && it.receivedPercent < 100 }.forEach { order ->
            add(AgendaEntry(order.id, AgendaKind.DELIVERY, order.name, order.deliveryExpected, detail = order.supplier))
        }
        project.stages.forEach { stage -> stage.activities.filter { it.progress < 100 }.forEach { activity ->
            add(AgendaEntry(stage.id, AgendaKind.ACTIVITY, activity.name, schedule.period(stage.id, activity.id)?.end,
                detail = "${stage.name} · ${activity.progress}% concluído", activityId = activity.id))
        } }
        CostPaymentCalendar(project).pending.forEach { payment ->
            val kind = if (payment.target.kind == CostKind.LABOR) AgendaKind.LABOR_PAYMENT else AgendaKind.PURCHASE_PAYMENT
            // Preserve the distinction between an informed due date and an estimate from the stage.
            add(AgendaEntry(payment.target.id, kind, payment.target.name,
                payment.date.takeUnless { payment.estimatedDate }, payment.amount,
                detail = listOf(payment.target.category.label, payment.label,
                    if (payment.estimatedDate) "Estimativa pelo fim previsto: ${payment.date.dateText()}" else "").filter(String::isNotBlank).joinToString(" · "),
                scheduleId = payment.scheduleId))
        }
    }.sortedWith(compareBy(nullsLast()) { it.date })

    fun window(date: LocalDate?): AgendaWindow = when {
        date == null -> AgendaWindow.UNSCHEDULED
        date < today -> AgendaWindow.OVERDUE
        date <= cutoff -> AgendaWindow.NEXT_SEVEN_DAYS
        else -> AgendaWindow.LATER
    }

    fun inWindow(period: AgendaWindow) = entries.filter { window(it.date) == period }

    fun paymentsIn(window: AgendaWindow) = inWindow(window).filter { it.isPayment }
}

internal data class DiaryEntry(
    val id: String = newId(),
    val date: LocalDate = LocalDate.now(),
    val title: String = "",
    val stageId: String? = null,
    val activities: String = "",
    val occurrences: String = "",
    val attachments: List<DocumentAttachment> = emptyList(),
)

internal fun Project.diaryNewestFirst() = diaryEntries.asReversed().sortedByDescending { it.date }
