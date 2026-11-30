package dev.cfaz.timeclicker.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.cfaz.timeclicker.R
import dev.cfaz.timeclicker.data.CustomColor
import dev.cfaz.timeclicker.data.PresetColor
import dev.cfaz.timeclicker.data.Reminder
import dev.cfaz.timeclicker.data.Rhythm
import dev.cfaz.timeclicker.data.TileColor
import dev.cfaz.timeclicker.data.TileIcon
import dev.cfaz.timeclicker.data.TileSize
import dev.cfaz.timeclicker.data.TileSpec
import dev.cfaz.timeclicker.data.TimeDisplay
import dev.cfaz.timeclicker.data.Tracker
import dev.cfaz.timeclicker.data.TrackerGroup
import dev.cfaz.timeclicker.ui.components.NeuButton
import dev.cfaz.timeclicker.ui.components.NeuTextField
import dev.cfaz.timeclicker.ui.components.PillButton
import dev.cfaz.timeclicker.ui.components.SegmentedControl
import dev.cfaz.timeclicker.ui.icons.IconChooserSheet
import dev.cfaz.timeclicker.ui.icons.IconColumns
import dev.cfaz.timeclicker.ui.icons.iconLabel
import dev.cfaz.timeclicker.ui.theme.AppIcons
import dev.cfaz.timeclicker.ui.theme.TimeClickerTheme
import dev.cfaz.timeclicker.ui.theme.TileColors
import dev.cfaz.timeclicker.ui.theme.rememberIconCatalog
import dev.cfaz.timeclicker.ui.theme.rememberTileIcon
import dev.cfaz.timeclicker.ui.time.TimeDisplayPicker
import dev.cfaz.timeclicker.ui.time.tileTimeInfo
import kotlinx.coroutines.launch
import java.io.File

/** The tile being edited in the sheet. */
data class TileDraft(
    val name: String,
    val groupId: Long?,
    val color: TileColor,
    val icon: TileIcon,
    val size: TileSize,
    val photo: String?,
    val reminder: Reminder? = null,
    /** The tile's own time display; null follows the app setting. */
    val timeDisplay: TimeDisplay? = null,
    /** Restart the press counter at 0 when saved. */
    val resetCount: Boolean = false,
) {
    fun toSpec() = TileSpec(name.trim(), groupId, color, icon, size, photo, reminder, timeDisplay)

    companion object {
        fun of(tracker: Tracker) = TileDraft(
            tracker.name, tracker.groupId, tracker.color, tracker.icon, tracker.size, tracker.photo, tracker.reminder, tracker.timeDisplay,
        )
    }
}

private enum class Background { COLOUR, PHOTO }

/**
 * Bottom sheet to edit a tile (new ones are made with [NewTileSheet]). It can't be dragged, so scrolling never
 * closes it by accident: Back or a tap above it closes it, keeping edits.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditTileSheet(
    /** The tile being edited, as saved. */
    saved: Tracker,
    /** How often the tile is usually done, for an automatic reminder; null when it has no regular pace (yet). */
    rhythm: Rhythm?,
    groups: List<TrackerGroup>,
    photoFile: (String) -> File,
    importPhoto: suspend (Uri) -> String?,
    createGroup: suspend (String, TileIcon) -> Long,
    onSave: (TileDraft) -> Unit,
    onDiscard: () -> Unit,
    onDelete: () -> Unit,
    /** Deletes the tile's last counted press, straight away. Returns its time, null if there was none. */
    onRevertLastPress: suspend () -> Long?,
    /** Puts back a press deleted by [onRevertLastPress], given its time. */
    onRestorePress: suspend (Long) -> Unit,
    onAddWidget: (() -> Unit)?,
) {
    val palette = TimeClickerTheme.palette
    val initial = remember { TileDraft.of(saved) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    var draft by remember { mutableStateOf(initial) }
    // Remembered so switching to Colour and back to Photo restores the picked photo.
    var keptPhoto by remember { mutableStateOf(initial.photo) }
    var photoError by remember { mutableStateOf(false) }
    var newGroupDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmResetCount by remember { mutableStateOf(false) }
    var pickingColor by remember { mutableStateOf<CustomColor?>(null) }
    // Times of the presses deleted from here, latest deleted last. Lost when the sheet closes.
    val redoStack = remember { mutableStateListOf<Long>() }

    val canSave = draft.name.isNotBlank()
    fun close(save: Boolean) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (save && canSave) onSave(draft) else onDiscard()
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val name = importPhoto(uri)
                photoError = name == null
                if (name != null) {
                    keptPhoto = name
                    draft = draft.copy(photo = name)
                }
            }
        }
    }
    fun launchPicker() = pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    ModalBottomSheet(
        onDismissRequest = { if (canSave) onSave(draft) else onDiscard() },
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        // No handle: the sheet can't be dragged.
        dragHandle = null,
        containerColor = palette.sheet,
    ) {
        // The title and the preview stay at the top; the options scroll under them.
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, top = 24.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.sheet_edit_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = stringResource(R.string.action_done),
                    enabled = canSave,
                    onClick = { close(save = true) },
                )
            }

            // A fixed height, so the options below don't jump as the preview changes shape.
            // The sheet has the home screen's side margins, so its columns come out the same width as the grid's.
            BoxWithConstraints(Modifier.fillMaxWidth().height(PreviewMaxHeight), contentAlignment = Alignment.Center) {
                val columns = with(LocalDensity.current) {
                    Bento.columnCount(constraints.maxWidth, BentoMinCellWidth.roundToPx(), TileSpacing.roundToPx())
                }
                val cellWidth = (maxWidth - TileSpacing * (columns - 1)) / columns
                TilePreview(saved, draft, photoFile, cellWidth)
            }
        }
        // A line under the header once options have scrolled beneath it.
        val scrolled by animateFloatAsState(if (scrollState.canScrollBackward) 1f else 0f, label = "headerLine")
        HorizontalDivider(Modifier.graphicsLayer { alpha = scrolled }, color = palette.field)

        Column(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(stringResource(R.string.label_name))
                NeuTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it) },
                    label = stringResource(R.string.label_name),
                    placeholder = stringResource(R.string.name_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(stringResource(R.string.label_group))
                // Two rows at most: when there are more groups than fit, they scroll sideways.
                TwoRowFlow(gap = 8.dp, bleed = PillScrollMargin) {
                    OptionPill(stringResource(R.string.group_none), draft.groupId == null) { draft = draft.copy(groupId = null) }
                    groups.forEach { group ->
                        OptionPill(group.name, draft.groupId == group.id, rememberTileIcon(group.icon)) {
                            draft = draft.copy(groupId = group.id)
                        }
                    }
                    Row(
                        Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .border(BorderStroke(1.5.dp, palette.muted), RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) { newGroupDialog = true }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(AppIcons.Add, null, tint = palette.text, modifier = Modifier.size(14.dp))
                        Text(stringResource(R.string.group_new), style = MaterialTheme.typography.titleSmall, color = palette.text)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(stringResource(R.string.label_background))
                val background = if (draft.photo != null) Background.PHOTO else Background.COLOUR
                SegmentedControl(
                    options = Background.entries,
                    selected = background,
                    label = {
                        stringResource(if (it == Background.PHOTO) R.string.background_photo else R.string.background_colour)
                    },
                    onSelect = {
                        when {
                            it == Background.COLOUR -> draft = draft.copy(photo = null)
                            keptPhoto != null -> draft = draft.copy(photo = keptPhoto)
                            else -> launchPicker()
                        }
                    },
                )
                if (background == Background.PHOTO && draft.photo != null) {
                    PhotoRow(
                        file = photoFile(draft.photo!!),
                        onChange = ::launchPicker,
                        onRemove = { keptPhoto = null; draft = draft.copy(photo = null) },
                    )
                } else {
                    ColourSwatches(
                        selected = draft.color,
                        original = initial.color,
                        onSelect = { draft = draft.copy(color = it) },
                        onPickCustom = { pickingColor = it },
                    )
                }
                if (photoError) {
                    Text(stringResource(R.string.photo_error), style = MaterialTheme.typography.bodySmall, color = palette.danger)
                }
            }

            IconPicker(
                selected = draft.icon,
                original = initial.icon,
                accent = palette.tile(draft.color),
                onSelect = { draft = draft.copy(icon = it) },
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(stringResource(R.string.label_size))
                SegmentedControl(
                    options = TileSize.entries,
                    selected = draft.size,
                    label = {
                        stringResource(
                            when (it) {
                                TileSize.SMALL -> R.string.size_small
                                TileSize.WIDE -> R.string.size_wide
                                TileSize.TALL -> R.string.size_tall
                            }
                        )
                    },
                    onSelect = { draft = draft.copy(size = it) },
                    icon = { size, color -> TileSizeGlyph(size, color) },
                )
            }

            // Open from the start when the tile already uses one of them, so they aren't hidden.
            var advanced by remember { mutableStateOf(initial.reminder != null || initial.timeDisplay != null) }
            FoldHeader(stringResource(R.string.edit_advanced), expanded = advanced, onToggle = { advanced = !advanced })
            AnimatedVisibility(visible = advanced, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    val context = LocalContext.current
                    val display = draft.timeDisplay ?: TimeClickerTheme.settings.timeDisplay
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(stringResource(R.string.settings_time_display))
                        TimeDisplayPicker(
                            selected = display,
                            onSelect = { draft = draft.copy(timeDisplay = it) },
                            info = tileTimeInfo(
                                context, display,
                                at = if (saved.hasPressed) saved.lastDoneAt else saved.createdAt,
                                pressed = saved.hasPressed,
                            ),
                        )
                    }

                    val count = if (draft.resetCount) 0 else saved.pressCount
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel(stringResource(R.string.label_counter))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                pluralStringResource(R.plurals.press_count, count, count),
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text,
                                modifier = Modifier.weight(1f),
                            )
                            SheetIconButton(
                                AppIcons.Undo,
                                stringResource(R.string.counter_undo_last),
                                enabled = count > 0,
                                onClick = { scope.launch { onRevertLastPress()?.let { redoStack.add(it) } } },
                            )
                            SheetIconButton(
                                AppIcons.Redo,
                                stringResource(R.string.counter_redo_last),
                                enabled = redoStack.isNotEmpty() && !draft.resetCount,
                                onClick = {
                                    val doneAt = redoStack.removeLastOrNull()
                                    if (doneAt != null) scope.launch { onRestorePress(doneAt) }
                                },
                            )
                            SheetButton(stringResource(R.string.counter_reset), enabled = count > 0, onClick = { confirmResetCount = true })
                        }
                    }

                    ReminderSection(reminder = draft.reminder, rhythm = rhythm, onChange = { draft = draft.copy(reminder = it) })

                    if (onAddWidget != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.field)
                                // Keeps the edits, so the widget shows them and they survive the app closing once it's placed.
                                .clickable(role = Role.Button) { close(save = true); onAddWidget() }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(AppIcons.Widget, null, tint = palette.text, modifier = Modifier.size(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.widget_add), style = MaterialTheme.typography.titleMedium, color = palette.text)
                                Text(stringResource(R.string.widget_add_hint), style = MaterialTheme.typography.bodySmall, color = palette.muted)
                            }
                        }
                    }
                }
            }

            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.delete_tile), style = MaterialTheme.typography.titleMedium, color = palette.danger)
            }
        }
    }

    pickingColor?.let { start ->
        CustomColorDialog(
            initial = start,
            preview = { color -> TilePreview(saved, draft.copy(color = color, photo = null, size = TileSize.SMALL), photoFile) },
            onConfirm = { pickingColor = null; draft = draft.copy(color = it) },
            onDismiss = { pickingColor = null },
        )
    }
    if (newGroupDialog) {
        GroupDialog(
            title = stringResource(R.string.dialog_new_group_title),
            initialName = "",
            initialIcon = TileIcon.NONE,
            onConfirm = { name, icon ->
                newGroupDialog = false
                scope.launch { draft = draft.copy(groupId = createGroup(name, icon)) }
            },
            onDismiss = { newGroupDialog = false },
        )
    }
    if (confirmResetCount) {
        ConfirmDialog(
            title = stringResource(R.string.dialog_reset_counter_title),
            body = stringResource(R.string.dialog_reset_counter_body),
            confirmLabel = stringResource(R.string.counter_reset),
            onConfirm = {
                confirmResetCount = false
                redoStack.clear()
                draft = draft.copy(resetCount = true)
            },
            onDismiss = { confirmResetCount = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_title, saved.name),
            body = stringResource(R.string.dialog_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDelete() }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** A tall tile is shrunk to this height, so the pinned header doesn't take half the screen. */
private val PreviewMaxHeight = 200.dp

/**
 * The tile as it will look once saved: laid out at the size it has on the home screen, with grid cells
 * [cellWidth] wide, then shrunk to fit [PreviewMaxHeight] when taller. It glides from one size to the next.
 */
@Composable
private fun TilePreview(saved: Tracker, draft: TileDraft, photoFile: (String) -> File, cellWidth: Dp = BentoMinCellWidth) {
    val spring = spring<Dp>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
    val columns = draft.size.columns
    val rows = draft.size.rows
    val width by animateDpAsState(cellWidth * columns + TileSpacing * (columns - 1), spring, label = "previewWidth")
    val height by animateDpAsState(TileHeight * rows + TileSpacing * (rows - 1), spring, label = "previewHeight")
    val scale = (PreviewMaxHeight / height).coerceAtMost(1f)
    TileCard(
        tracker = Tracker(
            id = saved.id,
            name = draft.name.ifBlank { stringResource(R.string.tile_preview_name) },
            lastDoneAt = saved.lastDoneAt,
            groupId = draft.groupId,
            color = draft.color,
            icon = draft.icon,
            size = draft.size,
            photo = draft.photo,
            pressCount = if (draft.resetCount) 0 else saved.pressCount,
            reminder = draft.reminder,
            createdAt = saved.createdAt,
            timeDisplay = draft.timeDisplay,
        ),
        photoFile = photoFile,
        onClick = {},
        onLongClick = null,
        enabled = false,
        // Measured at full size, then drawn and laid out [scale] times smaller.
        modifier = Modifier.layout { measurable, _ ->
            val placeable = measurable.measure(Constraints.fixed(width.roundToPx(), height.roundToPx()))
            layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
                placeable.placeWithLayer(0, 0) {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        },
    )
}

/** The row that folds a section of the sheet in and out: its title and a chevron turning down when open. */
@Composable
private fun FoldHeader(text: String, expanded: Boolean, onToggle: () -> Unit) {
    val palette = TimeClickerTheme.palette
    val turn by animateFloatAsState(if (expanded) 90f else 0f, label = "foldChevron")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.field)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = palette.text, modifier = Modifier.weight(1f))
        Icon(AppIcons.Chevron, null, tint = palette.text, modifier = Modifier.size(20.dp).rotate(turn))
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = TimeClickerTheme.palette.muted)
}

/** A pill to pick one option, with an [icon] before its text. Once picked, it scrolls itself into view. */
@Composable
private fun OptionPill(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val palette = TimeClickerTheme.palette
    val shape = RoundedCornerShape(999.dp)
    val bringIntoView = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { PillScrollMargin.toPx() }
    // With room on its sides, so it stops at the sheet's margin rather than against the screen's edge.
    LaunchedEffect(selected, size) {
        if (selected && size != IntSize.Zero) {
            bringIntoView.bringIntoView(Rect(-margin, 0f, size.width + margin, size.height.toFloat()))
        }
    }
    val content: @Composable () -> Unit = {
        Row(
            Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val color = if (selected) palette.onAccent else palette.text
            icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(18.dp)) }
            Text(text, style = MaterialTheme.typography.titleSmall, color = color)
        }
    }
    if (selected) {
        Box(
            Modifier
                .bringIntoViewRequester(bringIntoView)
                .onSizeChanged { size = it }
                .height(40.dp)
                .clip(shape)
                .background(palette.accent)
                .selectable(selected = true, role = Role.RadioButton, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { content() }
    } else {
        NeuButton(
            onClick = onClick,
            shape = shape,
            background = palette.sheet,
            distance = 4.dp,
            blur = 10.dp,
            modifier = Modifier.height(40.dp),
        ) { content() }
    }
}

/** The sheet's side margin, which the group pills scroll past. */
private val PillScrollMargin = 20.dp

/**
 * Lays its items out in rows like a FlowRow, but never more than two: when they'd need more, they're split in two
 * rows of about the same width, in order, and the rows scroll sideways together. It reaches [bleed] past the
 * parent's padding on both sides, so the items scroll to the sheet's edges and their shadows aren't cut off.
 */
@Composable
private fun TwoRowFlow(gap: Dp, bleed: Dp, content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier.layout { measurable, constraints ->
            val extra = (bleed * 2).roundToPx()
            val placeable = measurable.measure(constraints.offset(horizontal = extra))
            layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
        },
    ) {
        val width = maxWidth - bleed * 2
        Layout(content, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = bleed)) { measurables, _ ->
            val limit = width.roundToPx()
            val gapPx = gap.roundToPx()
            val items = measurables.map { it.measure(Constraints()) }
            if (items.isEmpty()) return@Layout layout(0, 0) {}
            fun rowWidth(from: Int, to: Int) = (from until to).sumOf { items[it].width } + gapPx * (to - from - 1)

            // Where each row starts when wrapping at the width, as a FlowRow would.
            val starts = mutableListOf(0)
            for (i in 1 until items.size) if (rowWidth(starts.last(), i + 1) > limit) starts += i
            // Too many for two rows: split them where the wider of the two rows is the narrowest.
            val rowStarts = if (starts.size <= 2) starts else {
                listOf(0, (1 until items.size).minBy { maxOf(rowWidth(0, it), rowWidth(it, items.size)) })
            }
            val rows = (rowStarts + items.size).zipWithNext { from, to -> from until to }
            val heights = rows.map { row -> row.maxOf { items[it].height } }
            val totalWidth = rows.maxOf { rowWidth(it.first, it.last + 1) }
            val totalHeight = heights.sum() + gapPx * (rows.size - 1)

            layout(totalWidth, totalHeight) {
                var y = 0
                rows.forEachIndexed { r, row ->
                    var x = 0
                    row.forEach {
                        val item = items[it]
                        item.placeRelative(x, y + (heights[r] - item.height) / 2)
                        x += item.width + gapPx
                    }
                    y += heights[r] + gapPx
                }
            }
        }
    }
}

@Composable
private fun PhotoRow(file: File, onChange: () -> Unit, onRemove: () -> Unit) {
    val palette = TimeClickerTheme.palette
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            model = file,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SheetButton(stringResource(R.string.photo_change), onClick = onChange)
                TextButton(onClick = onRemove) {
                    Text(stringResource(R.string.photo_remove), style = MaterialTheme.typography.titleSmall, color = palette.muted)
                }
            }
            Text(stringResource(R.string.photo_hint), style = MaterialTheme.typography.bodySmall, color = palette.muted)
        }
    }
}

/** A small raised button on the sheet. */
@Composable
internal fun SheetButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = TimeClickerTheme.palette
    NeuButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        background = palette.sheet,
        distance = 4.dp,
        blur = 10.dp,
        modifier = Modifier.height(40.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = palette.text, modifier = Modifier.padding(horizontal = 14.dp))
    }
}

/** A [SheetButton] with an icon instead of text. */
@Composable
private fun SheetIconButton(icon: ImageVector, contentDescription: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = TimeClickerTheme.palette
    NeuButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        background = palette.sheet,
        distance = 4.dp,
        blur = 10.dp,
        modifier = Modifier.size(40.dp),
    ) {
        Icon(icon, contentDescription, tint = palette.text, modifier = Modifier.size(20.dp))
    }
}

/**
 * The pastel colours, in rows of six cells the same size as the icon picker's. The last row ends with a custom colour
 * and the eyedropper opening [CustomColorDialog]. That custom cell holds the tile's colour when it isn't a preset on
 * offer (a custom colour, or one no longer offered), else the custom colour last given to a tile.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourSwatches(
    selected: TileColor,
    original: TileColor,
    onSelect: (TileColor) -> Unit,
    onPickCustom: (start: CustomColor) -> Unit,
) {
    val palette = TimeClickerTheme.palette
    val lastCustom = TimeClickerTheme.settings.lastCustomColor ?: CustomColor.DEFAULT
    val extra = listOf(selected, original).firstOrNull { it !in PresetColor.pickable } ?: lastCustom
    val choices = PresetColor.pickable + extra
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PickerGap),
        verticalArrangement = Arrangement.spacedBy(PickerGap),
        maxItemsInEachRow = PickerColumns,
    ) {
        choices.forEach { color ->
            val isSelected = color == selected
            val colors = palette.tile(color)
            val name = stringResource(colorName(color))
            Box(
                Modifier
                    .weight(1f)
                    .height(PickerCellHeight)
                    .clip(PickerCellShape)
                    .background(colors.background)
                    .then(if (isSelected) Modifier.border(2.dp, colors.content, PickerCellShape) else Modifier)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(color) })
                    .semantics { contentDescription = name },
            )
        }
        val chooseLabel = stringResource(R.string.color_custom_choose)
        Box(
            Modifier
                .weight(1f)
                .height(PickerCellHeight)
                .clip(PickerCellShape)
                .background(palette.field)
                .clickable(role = Role.Button, onClickLabel = chooseLabel) {
                    onPickCustom(selected as? CustomColor ?: extra as? CustomColor ?: lastCustom)
                }
                .semantics { contentDescription = chooseLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.Eyedropper, null, tint = palette.text, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * The section's label, with an "All icons" link to the full list, then rows of six: "No icon" first, then the
 * whole of the user's icon palette (chosen from the home screen's menu), then the tile's own icon and those just
 * picked from the full list when they aren't in the palette. The last row is aligned to the start.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconPicker(selected: TileIcon, original: TileIcon, accent: TileColors, onSelect: (TileIcon) -> Unit) {
    val palette = TimeClickerTheme.palette
    val resources = LocalResources.current
    val catalog = rememberIconCatalog()
    val settings = TimeClickerTheme.settings
    // Icons chosen from the full list, in the order picked: kept in view even after tapping another icon.
    var picked by remember { mutableStateOf(emptyList<TileIcon>()) }
    var showAll by remember { mutableStateOf(false) }
    val icons = (settings.iconPalette + original + picked).distinct()
        .filter { !it.isNone && catalog?.get(it) != null }
    val choices = listOf(TileIcon.NONE) + icons

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(R.string.label_icon))
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button) { showAll = true }
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(stringResource(R.string.icon_all), style = MaterialTheme.typography.titleSmall, color = palette.text)
                Icon(AppIcons.Chevron, null, tint = palette.text, modifier = Modifier.size(16.dp))
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PickerGap),
            verticalArrangement = Arrangement.spacedBy(PickerGap),
            maxItemsInEachRow = PickerColumns,
        ) {
            choices.forEach { icon ->
                val isSelected = icon == selected
                val description = stringResource(R.string.icon_choice, iconLabel(resources, icon))
                Box(
                    Modifier
                        .weight(1f)
                        .height(PickerCellHeight)
                        .clip(PickerCellShape)
                        .background(if (isSelected) accent.background else palette.field)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(icon) })
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) {
                    val vector = if (icon.isNone) AppIcons.NoIcon else catalog?.let { AppIcons.tile(it, icon) }
                    if (vector != null) {
                        Icon(vector, null, tint = if (isSelected) accent.content else palette.text, modifier = Modifier.size(22.dp))
                    }
                }
            }
            // Empty cells keep the last row's icons the same width as the others.
            repeat((PickerColumns - choices.size % PickerColumns) % PickerColumns) { Spacer(Modifier.weight(1f)) }
        }
    }

    if (showAll) {
        IconChooserSheet(
            selected = selected,
            accent = accent,
            onSelect = { icon ->
                // Added after the palette, where it can be seen.
                if (icon !in choices) picked = picked + icon
                onSelect(icon)
            },
            onDismiss = { showAll = false },
        )
    }
}

// Shared by the colour and icon pickers so their cells line up.
private const val PickerColumns = IconColumns
private val PickerGap = 8.dp
private val PickerCellHeight = 46.dp
private val PickerCellShape = RoundedCornerShape(14.dp)

/** Tiny shape previewing a tile size: a square, a horizontal bar or a vertical bar. */
@Composable
private fun TileSizeGlyph(size: TileSize, color: Color) {
    val (width, height) = when (size) {
        TileSize.SMALL -> 12.dp to 12.dp
        TileSize.WIDE -> 18.dp to 8.dp
        TileSize.TALL -> 8.dp to 18.dp
    }
    Box(Modifier.size(width, height).clip(RoundedCornerShape(3.dp)).background(color))
}

private fun colorName(color: TileColor) = when (color) {
    is CustomColor -> R.string.color_custom
    PresetColor.SAGE -> R.string.color_sage
    PresetColor.LAVENDER -> R.string.color_lavender
    PresetColor.PEACH -> R.string.color_peach
    PresetColor.SKY -> R.string.color_sky
    PresetColor.BUTTER -> R.string.color_butter
    PresetColor.ROSE -> R.string.color_rose
    PresetColor.TEAL -> R.string.color_teal
    PresetColor.ORCHID -> R.string.color_orchid
    PresetColor.CORAL -> R.string.color_coral
    PresetColor.SLATE -> R.string.color_slate
    PresetColor.LIME -> R.string.color_lime
    PresetColor.SAND -> R.string.color_sand
    PresetColor.PRIMARY -> R.string.color_system_primary
    PresetColor.SECONDARY -> R.string.color_system_secondary
    PresetColor.TERTIARY -> R.string.color_system_tertiary
}
