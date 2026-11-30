package dev.cfaz.timeclicker.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.cfaz.timeclicker.TimeClickerApplication
import dev.cfaz.timeclicker.data.PendingUndo
import dev.cfaz.timeclicker.data.PresetColor
import dev.cfaz.timeclicker.data.Rhythm
import dev.cfaz.timeclicker.data.SettingsRepository
import dev.cfaz.timeclicker.data.TileIcon
import dev.cfaz.timeclicker.data.TilePresses
import dev.cfaz.timeclicker.data.TileSize
import dev.cfaz.timeclicker.data.TileSpec
import dev.cfaz.timeclicker.data.Tracker
import dev.cfaz.timeclicker.data.TrackerGroup
import dev.cfaz.timeclicker.data.TrackerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** Which tiles the home screen shows. */
sealed interface GroupFilter {
    data object All : GroupFilter
    data class Group(val id: Long) : GroupFilter

    /** Stable and saveable, for lazy layout keys. */
    val key: String
        get() = when (this) {
            All -> "all"
            is Group -> "group-$id"
        }
}

data class FilterChipUi(val filter: GroupFilter, val label: String?, val count: Int, val icon: TileIcon = TileIcon.NONE)

sealed interface SectionTitle {
    data class Group(val name: String, val icon: TileIcon) : SectionTitle
    /** Tiles without a group: a plain grid without a heading, only on the All page. */
    data object None : SectionTitle
}

/**
 * One group's tiles on a page ([groupId] null: tiles without a group).
 * An [onlyWhileReordering] section is empty and only shown in reorder mode, as a place to drop tiles.
 */
data class SectionUi(
    val key: String,
    val title: SectionTitle,
    val groupId: Long?,
    val trackers: List<Tracker>,
    val onlyWhileReordering: Boolean = false,
)

/** One swipeable page of the home screen: what one chip shows. */
data class PageUi(val chip: FilterChipUi, val sections: List<SectionUi>)

data class HomeUiState(
    val trackers: List<Tracker>,
    val groups: List<TrackerGroup>,
    /** In chip order: All, then each group. */
    val pages: List<PageUi>,
    /** The page shown; falls back to All when its group is deleted. */
    val filter: GroupFilter,
) {
    val selectedPage: Int get() = pages.indexOfFirst { it.chip.filter == filter }.coerceAtLeast(0)
}

class HomeViewModel(
    private val repository: TrackerRepository,
    private val settings: SettingsRepository,
    private val presses: TilePresses,
) : ViewModel() {

    private val filter = MutableStateFlow<GroupFilter>(GroupFilter.All)

    /** `null` while the first database read is in flight. */
    val state: StateFlow<HomeUiState?> =
        combine(repository.observeTrackers(), repository.observeGroups(), filter, ::buildState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** By tracker id: the tiles a press would undo rather than mark done. */
    val undoable: StateFlow<Map<Long, PendingUndo>> = presses.undoable

    fun select(newFilter: GroupFilter) {
        filter.value = newFilter
    }

    /** A tile was tapped: marks it done now, or undoes that if it is still in its undo window. */
    fun press(tracker: Tracker) {
        viewModelScope.launch { presses.press(tracker.id) }
    }

    /** A new small tile from the "+" button: a random colour, no icon, filed in the group currently shown. */
    fun create(name: String) {
        val groupId = (state.value?.filter as? GroupFilter.Group)?.id
        viewModelScope.launch {
            repository.addTracker(TileSpec(name.trim(), groupId, PresetColor.pickable.random(), TileIcon.NONE, TileSize.SMALL, photo = null))
        }
    }

    /** Deletes the tile's last counted press, from the edit sheet. Returns its time, for [restorePress]; null if none. */
    suspend fun revertLastPress(tracker: Tracker): Long? = presses.revertLast(tracker.id)

    /** Puts back a press deleted by [revertLastPress], from the edit sheet. */
    suspend fun restorePress(tracker: Tracker, doneAt: Long) = presses.restore(tracker.id, doneAt)

    /** Saves the edit sheet's [draft] of the [saved] tile. */
    fun save(draft: TileDraft, saved: Tracker) {
        // Only a newly given icon counts as used: reopening a tile to rename it doesn't reorder the history.
        if (draft.icon != saved.icon) settings.recordIconUse(draft.icon)
        if (draft.color != saved.color) settings.recordColorUse(draft.color)
        // A tile moved to another group is followed there; without a group it only shows on All.
        if (draft.groupId != saved.groupId) filter.value = draft.groupId?.let(GroupFilter::Group) ?: GroupFilter.All
        viewModelScope.launch {
            repository.updateTracker(saved.id, draft.toSpec())
            if (draft.resetCount) repository.resetCount(saved.id)
        }
    }

    /** The sheet closed without saving: drop any photo picked for it. */
    fun discard() {
        viewModelScope.launch { repository.cleanUpPhotos() }
    }

    fun delete(trackerId: Long) {
        viewModelScope.launch { repository.delete(trackerId) }
    }

    /** The tiles of one section, dragged into a new order. */
    fun reorder(orderedIds: List<Long>) {
        viewModelScope.launch { repository.reorderTrackers(orderedIds) }
    }

    /** A tile dragged into the section of [groupId] (null: no group), which then holds [orderedIds] in that order. */
    fun move(trackerId: Long, groupId: Long?, orderedIds: List<Long>) {
        viewModelScope.launch { repository.moveTracker(trackerId, groupId, orderedIds) }
    }

    /** A tile dropped on a group's chip, or moved from the accessibility actions: it goes last in that group. */
    fun moveToGroup(trackerId: Long, groupId: Long?) {
        val trackers = state.value?.trackers ?: return
        move(trackerId, groupId, trackers.filter { it.groupId == groupId && it.id != trackerId }.map { it.id } + trackerId)
    }

    suspend fun createGroup(name: String, icon: TileIcon): Long = repository.createGroup(name.trim(), icon)

    fun updateGroup(group: TrackerGroup, name: String, icon: TileIcon) {
        viewModelScope.launch { repository.updateGroup(group.id, name.trim(), icon) }
    }

    suspend fun importPhoto(uri: Uri): String? = repository.importPhoto(uri)

    /** How often the tile is usually done, for its automatic reminder; null when it has no regular pace yet. */
    suspend fun rhythm(trackerId: Long): Rhythm? = repository.rhythm(trackerId)

    fun photoFile(name: String): File = repository.photoFile(name)

    private fun buildState(trackers: List<Tracker>, groups: List<TrackerGroup>, requested: GroupFilter): HomeUiState {
        val byGroup = trackers.groupBy { it.groupId }
        val ungrouped = byGroup[null].orEmpty()
        // A deleted group falls back to everything.
        val current = when (requested) {
            is GroupFilter.Group -> if (groups.any { it.id == requested.id }) requested else GroupFilter.All
            GroupFilter.All -> requested
        }

        val pages = buildList {
            // Tiles without a group only show on All, first and without a heading, so they don't read as part of a group.
            // Empty sections only show while reordering, as places to drop a tile into (or out of a group).
            val all = buildList {
                if (ungrouped.isNotEmpty() || groups.isNotEmpty()) {
                    add(SectionUi("ungrouped", SectionTitle.None, null, ungrouped, onlyWhileReordering = ungrouped.isEmpty()))
                }
                groups.forEach { g ->
                    val inGroup = byGroup[g.id].orEmpty()
                    add(SectionUi(g.sectionKey, SectionTitle.Group(g.name, g.icon), g.id, inGroup, onlyWhileReordering = inGroup.isEmpty()))
                }
            }
            add(PageUi(FilterChipUi(GroupFilter.All, null, trackers.size), all))
            groups.forEach { g ->
                val inGroup = byGroup[g.id].orEmpty()
                val section = SectionUi(g.sectionKey, SectionTitle.Group(g.name, g.icon), g.id, inGroup)
                add(PageUi(FilterChipUi(GroupFilter.Group(g.id), g.name, inGroup.size, g.icon), listOf(section)))
            }
        }
        return HomeUiState(trackers, groups, pages, current)
    }

    private val TrackerGroup.sectionKey get() = "group-$id"

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as TimeClickerApplication
                HomeViewModel(app.container.trackerRepository, app.container.settingsRepository, app.container.tilePresses)
            }
        }
    }
}
