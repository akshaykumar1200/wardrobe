package com.digitalwardrobe.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.digitalwardrobe.app.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

interface CalendarRepository {
    suspend fun month(month: String): CalendarMonth
    suspend fun plan(day: CalendarDay): CalendarDay
    suspend fun clear(date: String)
    suspend fun suggest(date: String, top: String? = null, bottom: String? = null, exclude: List<String> = emptyList()): DaySuggestion
    suspend fun week(start: String, seed: Int, mode: String): WeekPlan
    suspend fun save(days: List<CalendarDay>)
    suspend fun worn(date: String, today: String): String
    suspend fun undoWear(id: String)
}

class AppCalendarRepository(private val api: AppApi, private val session: () -> Session, private val updated: (Session) -> Unit = {}) : CalendarRepository {
    private suspend fun <T> go(block: suspend (Session) -> Pair<T, Session>): T { val (result, fresh) = block(session()); updated(fresh); return result }
    override suspend fun month(month: String) = go { api.getCalendarMonth(month, it) }
    override suspend fun plan(day: CalendarDay) = go { api.planDay(day, it) }
    override suspend fun clear(date: String) { go { api.clearDay(date, it) } }
    override suspend fun suggest(date: String, top: String?, bottom: String?, exclude: List<String>) = go { api.suggestForDay(date, top, bottom, exclude, it) }
    override suspend fun week(start: String, seed: Int, mode: String) = go { api.planWeek(start, seed, mode, it) }
    override suspend fun save(days: List<CalendarDay>) { go { api.savePlans(days, it) } }
    override suspend fun worn(date: String, today: String) = go { api.markWorn(date, today, it) }
    override suspend fun undoWear(id: String) { go { api.deleteWear(id, it) } }
}

data class CalendarState(val month: String = LocalDate.now().toString().take(7), val selectedDate: String = LocalDate.now().toString(),
    val calendar: CalendarMonth? = null, val selected: CalendarDay? = null, val suggestion: DaySuggestion? = null,
    val week: List<CalendarDay> = emptyList(), val weekSeed: Int = 1, val weekStart: String = nextMondayOnOrAfter(LocalDate.now()).toString(),
    val weekMode: WeekMode = WeekMode.NEW, val notice: String? = null, val wearId: String? = null,
    val loading: Boolean = false, val error: String? = null)

enum class WeekMode(val apiValue: String) { NEW("new"), REPEAT("repeat"), SHUFFLE("shuffle") }

fun nextMondayOnOrAfter(today: LocalDate): LocalDate = today.plusDays(((8 - today.dayOfWeek.value) % 7).toLong())
fun suggestionForSlot(current: CalendarDay, suggestion: DaySuggestion, slot: String): CalendarDay = when (slot) {
    "top" -> current.copy(top = suggestion.top)
    "bottom" -> current.copy(bottom = suggestion.bottom)
    "shoes" -> current.copy(shoes = suggestion.shoes)
    else -> current.copy(accessory = suggestion.accessory)
}
fun reminderText(day: CalendarDay?): Pair<String, String>? {
    if (day?.top == null || day.bottom == null) return null
    val shoes = day.shoes?.name?.let { ", $it" }.orEmpty()
    return "Tomorrow's outfit is ready" to "${day.top.name}, ${day.bottom.name}$shoes. Lay it out tonight?"
}

class CalendarViewModel(private val repository: CalendarRepository) : ViewModel() {
    private val mutable = MutableStateFlow(CalendarState())
    val state = mutable.asStateFlow()
    fun loadMonth(month: String = mutable.value.month, select: String = mutable.value.selectedDate) {
        mutable.value = mutable.value.copy(month = month, selectedDate = select, loading = true, error = null)
        viewModelScope.launch { runCatching { repository.month(month) }.onSuccess { cal -> mutable.value = mutable.value.copy(calendar = cal, selected = cal.days.firstOrNull { it.date == select }, loading = false) }
            .onFailure { mutable.value = mutable.value.copy(loading = false, error = it.message ?: "Could not load calendar") } }
    }
    fun select(date: String) { val s = mutable.value; mutable.value = s.copy(selectedDate = date, selected = s.calendar?.days?.firstOrNull { it.date == date }, suggestion = null, error = null) }
    fun updateSelection(day: CalendarDay) { mutable.value = mutable.value.copy(selectedDate = day.date, selected = day, error = null) }
    fun planDay(day: CalendarDay? = mutable.value.selected) {
        if (day == null) return
        val previous = mutable.value
        viewModelScope.launch { runCatching { repository.plan(day) }.onSuccess { planned -> updateDay(planned); mutable.value = mutable.value.copy(selected = planned, error = null) }
            .onFailure { mutable.value = mutable.value.copy(selected = previous.selected, error = it.message ?: "Could not save plan") } }
    }
    fun clearDay() { val date = mutable.value.selectedDate; viewModelScope.launch { runCatching { repository.clear(date) }.onSuccess { val old = mutable.value; val blank = CalendarDay(date); updateDay(blank); mutable.value = mutable.value.copy(selected = blank, suggestion = null, error = null) }.onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not clear plan") } } }
    fun suggest(exclude: List<String> = emptyList(), top: String? = null, bottom: String? = null) {
        val date = mutable.value.selectedDate; viewModelScope.launch { runCatching { repository.suggest(date, top, bottom, exclude) }.onSuccess { mutable.value = mutable.value.copy(suggestion = it, error = null) }.onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not suggest an outfit") } }
    }
    fun suggestOutfit() {
        val date = mutable.value.selectedDate
        viewModelScope.launch { runCatching { repository.suggest(date, null, null, emptyList()) }
            .onSuccess { suggestion -> mutable.value = mutable.value.copy(suggestion = suggestion, selected = CalendarDay(date, suggestion.top, suggestion.bottom, suggestion.shoes, suggestion.accessory), error = null) }
            .onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not suggest an outfit") } }
    }
    fun addSuggestion(slot: String) { val s = mutable.value; val day = s.selected ?: CalendarDay(s.selectedDate); s.suggestion?.let { val updated = suggestionForSlot(day, it, slot); mutable.value = s.copy(selected = updated) } }
    fun applySuggestion() { val s = mutable.value; val suggestion = s.suggestion ?: return; mutable.value = s.copy(selected = CalendarDay(s.selectedDate, suggestion.top, suggestion.bottom, suggestion.shoes, suggestion.accessory)) }
    fun skipSuggestion(slot: String) { val s = mutable.value; val day = s.selected ?: return; mutable.value = s.copy(selected = when(slot) { "shoes" -> day.copy(shoes = null); "accessory" -> day.copy(accessory = null); else -> day }) }
    fun other(slot: String) { val item = mutable.value.suggestion?.let { when(slot) { "top" -> it.top; "bottom" -> it.bottom; "shoes" -> it.shoes; else -> it.accessory } }; suggest(exclude = listOfNotNull(item?.id)) }
    fun loadWeek(start: String = mutable.value.weekStart, seed: Int = Random.nextInt(), mode: WeekMode = mutable.value.weekMode) {
        mutable.value = mutable.value.copy(weekStart = start, weekSeed = seed, weekMode = mode, loading = true, error = null, notice = null)
        viewModelScope.launch { runCatching { repository.week(start, seed, mode.apiValue) }
            .onSuccess { mutable.value = mutable.value.copy(week = it.days, notice = it.notice, loading = false) }
            .onFailure { mutable.value = mutable.value.copy(loading = false, error = it.message ?: "Could not plan week") } }
    }
    fun setWeekMode(mode: WeekMode) { if (mode != mutable.value.weekMode) loadWeek(mutable.value.weekStart, mutable.value.weekSeed, mode) }
    fun shuffleWeek() = loadWeek(mutable.value.weekStart, mutable.value.weekSeed + 1, mutable.value.weekMode)
    fun swapWeekDay(index: Int) { val day = mutable.value.week.getOrNull(index) ?: return; viewModelScope.launch { runCatching { repository.suggest(day.date, exclude = listOfNotNull(day.top?.id, day.bottom?.id, day.shoes?.id, day.accessory?.id)) }.onSuccess { suggestion -> mutable.value = mutable.value.copy(week = mutable.value.week.toMutableList().also { it[index] = day.copy(top = suggestion.top, bottom = suggestion.bottom, shoes = suggestion.shoes, accessory = suggestion.accessory) }) } } }
    fun saveWeek() { val days = mutable.value.week; viewModelScope.launch { runCatching { repository.save(days) }.onSuccess { loadMonth(days.firstOrNull()?.date?.take(7) ?: mutable.value.month) }.onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not save plans") } } }
    fun markWorn(date: String = LocalDate.now().toString(), today: String = LocalDate.now().toString()) { viewModelScope.launch { runCatching { repository.worn(date, today) }.onSuccess { mutable.value = mutable.value.copy(wearId = it); loadMonth(date.take(7), date) }.onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not log outfit") } } }
    fun undoWorn() { val id = mutable.value.wearId ?: return; viewModelScope.launch { runCatching { repository.undoWear(id) }.onSuccess { mutable.value = mutable.value.copy(wearId = null); loadMonth(mutable.value.month) }.onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not undo wear log") } } }
    private fun updateDay(day: CalendarDay) { val cal = mutable.value.calendar ?: return; mutable.value = mutable.value.copy(calendar = cal.copy(days = cal.days.map { if (it.date == day.date) day else it })) }
}
