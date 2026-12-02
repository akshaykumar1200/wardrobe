package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {
    private lateinit var repo: FakeCalendarRepository
    @Before fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); repo = FakeCalendarRepository() }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun loadingMonthMapsSelectedDay() { val vm = CalendarViewModel(repo); vm.loadMonth("2026-11", "2026-11-27"); assertEquals("2026-11-27", vm.state.value.selected?.date) }
    @Test fun planSuccessUpdatesMonth() { val vm = CalendarViewModel(repo); vm.loadMonth("2026-11", "2026-11-27"); vm.planDay(repo.day.copy(top = item("changed"))); assertEquals("changed", vm.state.value.calendar?.days?.single()?.top?.id) }
    @Test fun planFailureKeepsOldPlanAndShowsError() { val vm = CalendarViewModel(repo); vm.loadMonth("2026-11", "2026-11-27"); repo.failure = IllegalStateException("offline"); vm.planDay(repo.day.copy(top = item("new"))); assertEquals("Top", vm.state.value.selected?.top?.name); assertEquals("offline", vm.state.value.error) }
    @Test fun addSkipAndOtherReduceSuggestion() { val vm = CalendarViewModel(repo); vm.loadMonth("2026-11", "2026-11-27"); vm.suggest(); vm.addSuggestion("shoes"); assertEquals("Shoes", vm.state.value.selected?.shoes?.name); vm.skipSuggestion("shoes"); assertNull(vm.state.value.selected?.shoes); vm.other("top"); assertEquals(listOf("top"), repo.excludes.last()) }
    @Test fun weekShuffleChangesSeedAndSaveSendsItemIds() { val vm = CalendarViewModel(repo); vm.loadWeek("2026-11-30", 8); val first = vm.state.value.weekSeed; vm.shuffleWeek(); assertNotEquals(first, vm.state.value.weekSeed); vm.saveWeek(); assertEquals("top", repo.saved.single().first().top?.id) }
    @Test fun settingRepeatModeReloadsSameStart() { val vm = CalendarViewModel(repo); vm.loadWeek("2026-11-30", 8); vm.setWeekMode(WeekMode.REPEAT); assertEquals("2026-11-30", repo.weekRequests.last().first); assertEquals("repeat", repo.weekRequests.last().third); assertEquals(WeekMode.REPEAT, vm.state.value.weekMode) }
    @Test fun shuffleInShuffleModeKeepsModeAndChangesSeed() { val vm = CalendarViewModel(repo); vm.loadWeek("2026-11-30", 8, WeekMode.SHUFFLE); val first = vm.state.value.weekSeed; vm.shuffleWeek(); assertEquals(WeekMode.SHUFFLE, vm.state.value.weekMode); assertNotEquals(first, vm.state.value.weekSeed); assertEquals("shuffle", repo.weekRequests.last().third) }
    @Test fun markWornThenUndoDeletesWear() { val vm = CalendarViewModel(repo); vm.loadMonth("2026-11", "2026-11-27"); vm.markWorn("2026-11-27"); assertEquals("wear-1", vm.state.value.wearId); vm.undoWorn(); assertEquals(listOf("wear-1"), repo.deleted) }
    @Test fun picksNextMondayOnOrAfterToday() { assertEquals(LocalDate.parse("2026-11-30"), nextMondayOnOrAfter(LocalDate.parse("2026-11-27"))); assertEquals(LocalDate.parse("2026-11-30"), nextMondayOnOrAfter(LocalDate.parse("2026-11-30"))) }
    @Test fun reminderNeedsACompletePlan() { assertNull(reminderText(null)); assertNull(reminderText(CalendarDay("2026-11-28", top = item("top")))); assertEquals("Tomorrow's outfit is ready", reminderText(repo.day)?.first) }

    private class FakeCalendarRepository : CalendarRepository {
        val day = CalendarDay("2026-11-27", item("top"), item("bottom"))
        var failure: Throwable? = null; val excludes = mutableListOf<List<String>>(); val saved = mutableListOf<List<CalendarDay>>(); val deleted = mutableListOf<String>(); val weekRequests = mutableListOf<Triple<String, Int, String>>(); var seed = 0
        override suspend fun month(month: String) = CalendarMonth(month, listOf(day))
        override suspend fun plan(day: CalendarDay): CalendarDay { failure?.let { throw it }; return day }
        override suspend fun clear(date: String) = Unit
        override suspend fun suggest(date: String, top: String?, bottom: String?, exclude: List<String>): DaySuggestion { excludes.add(exclude); return DaySuggestion(item("top"), item("bottom"), item("shoes"), item("accessory"), 88, listOf("Good colour match"), emptyList()) }
        override suspend fun week(start: String, seed: Int, mode: String): WeekPlan { this.seed = seed; weekRequests.add(Triple(start, seed, mode)); return WeekPlan(listOf(day.copy(date = start))) }
        override suspend fun save(days: List<CalendarDay>) { saved.add(days) }
        override suspend fun worn(date: String, today: String) = "wear-1"
        override suspend fun undoWear(id: String) { deleted.add(id) }
    }
    companion object { private fun item(id: String) = CalendarItem(id, id.replaceFirstChar(Char::uppercase), if (id == "shoes") "shoes" else "topwear") }
}
