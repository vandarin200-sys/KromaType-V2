package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewComfy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.data.ProjectGroup
import com.example.engine.data.ProjectRecord
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.AccentSlate
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.max

private const val FILTER_ALL = "__ALL__"
private const val FILTER_UNGROUPED = "__UNGROUPED__"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LandingScreen(
    projects: List<ProjectRecord>,
    groups: List<ProjectGroup>,
    onOpenProject: (ProjectRecord, String?) -> Unit,
    onCreateBlank: (width: Int, height: Int, label: String, groupId: String?) -> Unit,
    onImportImage: () -> Unit,
    onImportFile: () -> Unit,
    onDeleteProject: (String) -> Unit,
    onRenameProject: (projectId: String, newName: String) -> Unit,
    onCreateGroup: (name: String, colorArgb: Int, onCreated: ((ProjectGroup) -> Unit)?) -> Unit,
    onUpdateGroup: (groupId: String, newName: String, newColorArgb: Int) -> Unit,
    onDeleteGroup: (groupId: String) -> Unit,
    onAssignProjectToGroup: (projectId: String, groupId: String?) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showNewCanvasDialog by remember { mutableStateOf(false) }
    var newCanvasDefaultGroupId by remember { mutableStateOf<String?>(null) }
    var projectPendingOptions by remember { mutableStateOf<ProjectRecord?>(null) }
    var projectPendingDelete by remember { mutableStateOf<ProjectRecord?>(null) }

    var groupDialogVisible by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<ProjectGroup?>(null) }
    var assignAfterCreateProjectId by remember { mutableStateOf<String?>(null) }
    var groupPendingDelete by remember { mutableStateOf<ProjectGroup?>(null) }

    var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var columnCount by remember { mutableIntStateOf(2) }
    var groupViewEnabled by remember { mutableStateOf(true) }
    var collapsedGroupIds by remember { mutableStateOf(setOf<String>()) }

    // Ensure filter stays valid if a group is deleted
    val validFilter = remember(selectedFilter, groups) {
        when {
            selectedFilter == FILTER_ALL || selectedFilter == FILTER_UNGROUPED -> selectedFilter
            groups.any { it.id == selectedFilter } -> selectedFilter
            else -> FILTER_ALL
        }
    }

    val groupById = remember(groups) { groups.associateBy { it.id } }

    val filteredBySearch = remember(projects, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) projects else projects.filter { it.name.lowercase().contains(q) }
    }

    val ungroupedProjects = remember(filteredBySearch, groupById) {
        filteredBySearch.filter { it.groupId == null || it.groupId !in groupById }
    }

    val countByGroup = remember(filteredBySearch) {
        filteredBySearch.groupingBy { it.groupId ?: FILTER_UNGROUPED }.eachCount()
    }

    val visibleFlatProjects = remember(filteredBySearch, validFilter, groupById) {
        when (validFilter) {
            FILTER_ALL -> filteredBySearch
            FILTER_UNGROUPED -> filteredBySearch.filter { it.groupId == null || it.groupId !in groupById }
            else -> filteredBySearch.filter { it.groupId == validFilter }
        }
    }

    val showGroupedSections = validFilter == FILTER_ALL && groupViewEnabled && groups.isNotEmpty() && searchQuery.isBlank()

    // Keep ProjectOptionsSheet data live when user assigns/renames inside it
    val liveOptionsProject = remember(projectPendingOptions?.id, projects) {
        projectPendingOptions?.let { target -> projects.firstOrNull { it.id == target.id } }
    }

    val openCreateGroupDialog: (String?) -> Unit = { assignProjectId ->
        editingGroup = null
        assignAfterCreateProjectId = assignProjectId
        groupDialogVisible = true
    }

    val openEditGroupDialog: (ProjectGroup) -> Unit = { g ->
        editingGroup = g
        assignAfterCreateProjectId = null
        groupDialogVisible = true
    }

    val openNewCanvasFor: (String?) -> Unit = { targetGroupId ->
        newCanvasDefaultGroupId = targetGroupId ?: validFilter.takeIf { it != FILTER_ALL && it != FILTER_UNGROUPED }
        showNewCanvasDialog = true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(StudioBackdrop)
                // Warm studio key-light glow (top-left)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x382B1E1A), Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.05f),
                        radius = max(size.width, size.height) * 0.62f
                    )
                )
                // Cool slate fill-light glow (top-right)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x2E1A222E), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.09f),
                        radius = max(size.width, size.height) * 0.52f
                    )
                )
                // Subtle drafting micro-dot grid across top studio header
                val step = 28.dp.toPx()
                val maxY = size.height * 0.42f
                var y = step
                while (y < maxY) {
                    val alpha = (1f - y / maxY) * 0.055f
                    var x = step * 0.5f
                    while (x < size.width) {
                        drawCircle(
                            color = Color.White.copy(alpha = alpha),
                            radius = 1.1.dp.toPx(),
                            center = Offset(x, y)
                        )
                        x += step
                    }
                    y += step
                }
            }
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. Editorial Studio Header
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "KromaType V2",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.6).sp
                                ),
                                color = InkPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            val subtitle = if (groups.isEmpty()) {
                                "${projects.size} project tersimpan"
                            } else {
                                "${projects.size} project · ${groups.size} grup"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HeaderIconButton(
                                icon = if (searchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (searchVisible) "Tutup pencarian" else "Cari project",
                                highlighted = searchVisible,
                                testTag = "home_search_button",
                                onClick = {
                                    searchVisible = !searchVisible
                                    if (!searchVisible) searchQuery = ""
                                }
                            )
                            HeaderIconButton(
                                icon = Icons.Rounded.Settings,
                                contentDescription = "Pengaturan",
                                highlighted = false,
                                testTag = "home_settings_button",
                                onClick = onOpenSettings
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = searchVisible,
                        enter = expandVertically(spring()) + fadeIn(),
                        exit = shrinkVertically(spring()) + fadeOut()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari nama project...", color = InkMuted, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Hapus kata kunci", tint = InkSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = StudioSheet,
                                unfocusedContainerColor = StudioSheet,
                                focusedBorderColor = AccentIvory.copy(alpha = 0.5f),
                                unfocusedBorderColor = StudioDivider,
                                focusedTextColor = InkPrimary,
                                unfocusedTextColor = InkPrimary,
                                cursorColor = AccentCoral
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp)
                                .testTag("home_search_input")
                        )
                    }
                }
            }

            // 2. Asymmetric Bento Action Deck
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Left Hero Card: Kanvas Baru
                    Box(
                        modifier = Modifier
                            .weight(1.16f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(AccentIvory, Color(0xFFE5E3DC)),
                                    start = Offset.Zero,
                                    end = Offset(420f, 360f)
                                )
                            )
                            .clickable { openNewCanvasFor(null) }
                            .testTag("home_create_new")
                    ) {
                        // Subtle decorative layered-sheet art in bottom-right
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            rotate(degrees = -12f, pivot = Offset(w * 0.88f, h * 0.65f)) {
                                drawRoundRect(
                                    color = StudioBackdrop.copy(alpha = 0.08f),
                                    topLeft = Offset(w * 0.62f, h * 0.24f),
                                    size = Size(w * 0.42f, h * 0.72f),
                                    cornerRadius = CornerRadius(18f, 18f)
                                )
                            }
                            rotate(degrees = 6f, pivot = Offset(w * 0.82f, h * 0.7f)) {
                                drawRoundRect(
                                    color = StudioBackdrop.copy(alpha = 0.14f),
                                    topLeft = Offset(w * 0.66f, h * 0.36f),
                                    size = Size(w * 0.38f, h * 0.62f),
                                    cornerRadius = CornerRadius(16f, 16f),
                                    style = Stroke(width = 2.5f)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(StudioBackdrop),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Buat kanvas baru",
                                    tint = AccentIvory,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Kanvas Baru",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp
                                    ),
                                    color = StudioBackdrop
                                )
                                Text(
                                    text = "Preset atau ukuran kustom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioBackdrop.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }

                    // Right Stacked Pair: Import Gambar & Buka PSD / PSB
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactActionTile(
                            title = "Import Gambar",
                            subtitle = "Satu / banyak",
                            icon = Icons.Rounded.AddPhotoAlternate,
                            iconTint = AccentCoral,
                            iconBg = AccentCoralSoft,
                            cardBg = StudioCardElevated,
                            testTag = "home_import_image",
                            onClick = onImportImage,
                            modifier = Modifier.weight(1f)
                        )
                        CompactActionTile(
                            title = "Buka PSD / PSB",
                            subtitle = "Layer utuh",
                            icon = Icons.Rounded.FolderOpen,
                            iconTint = AccentSlate,
                            iconBg = AccentSlate.copy(alpha = 0.16f),
                            cardBg = StudioCard,
                            testTag = "home_import_psd",
                            onClick = onImportFile,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. Custom Group Filter Chip Bar
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "filter_all") {
                            GroupFilterChip(
                                label = "Semua",
                                count = filteredBySearch.size,
                                dotColor = null,
                                selected = validFilter == FILTER_ALL,
                                testTag = "group_chip_all",
                                onClick = { selectedFilter = FILTER_ALL },
                                onLongClick = null
                            )
                        }

                        items(groups, key = { it.id }) { group ->
                            GroupFilterChip(
                                label = group.name,
                                count = countByGroup[group.id] ?: 0,
                                dotColor = Color(group.colorArgb),
                                selected = validFilter == group.id,
                                testTag = "group_chip_${group.id}",
                                onClick = { selectedFilter = group.id },
                                onLongClick = { openEditGroupDialog(group) }
                            )
                        }

                        if (groups.isNotEmpty() && ungroupedProjects.isNotEmpty()) {
                            item(key = "filter_ungrouped") {
                                GroupFilterChip(
                                    label = "Tanpa Grup",
                                    count = ungroupedProjects.size,
                                    dotColor = null,
                                    selected = validFilter == FILTER_UNGROUPED,
                                    testTag = "group_chip_ungrouped",
                                    onClick = { selectedFilter = FILTER_UNGROUPED },
                                    onLongClick = null
                                )
                            }
                        }

                        item(key = "add_group_chip") {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(50))
                                    .border(1.dp, StudioBorderSubtle, RoundedCornerShape(50))
                                    .background(StudioSheet)
                                    .clickable { openCreateGroupDialog(null) }
                                    .padding(horizontal = 13.dp)
                                    .testTag("home_create_group_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = "Buat grup baru",
                                    tint = AccentIvory,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Grup Baru",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = AccentIvory
                                )
                            }
                        }
                    }

                    // Active section toolbar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (validFilter) {
                                FILTER_ALL -> {
                                    Text(
                                        text = "Gallery Project",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = InkPrimary
                                    )
                                }
                                FILTER_UNGROUPED -> {
                                    Icon(Icons.Rounded.FolderOff, contentDescription = null, tint = InkMuted, modifier = Modifier.size(17.dp))
                                    Text(
                                        text = "Tanpa Grup",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = InkPrimary
                                    )
                                }
                                else -> {
                                    val activeGroup = groupById[validFilter]
                                    if (activeGroup != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(activeGroup.colorArgb))
                                        )
                                        Text(
                                            text = activeGroup.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = InkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        IconButton(
                                            onClick = { openEditGroupDialog(activeGroup) },
                                            modifier = Modifier.testTag("edit_active_group_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit nama grup",
                                                tint = InkSecondary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (validFilter == FILTER_ALL && groups.isNotEmpty() && searchQuery.isBlank()) {
                                IconButton(
                                    onClick = { groupViewEnabled = !groupViewEnabled },
                                    modifier = Modifier.testTag("toggle_group_sections")
                                ) {
                                    Icon(
                                        imageVector = if (groupViewEnabled) Icons.Rounded.Folder else Icons.Rounded.FolderOpen,
                                        contentDescription = if (groupViewEnabled) "Tampilkan tanpa sekat grup" else "Tampilkan per grup",
                                        tint = if (groupViewEnabled) AccentIvory else InkMuted,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { columnCount = if (columnCount == 2) 3 else 2 },
                                modifier = Modifier.testTag("toggle_grid_columns")
                            ) {
                                Icon(
                                    imageVector = if (columnCount == 2) Icons.Rounded.ViewComfy else Icons.Rounded.GridView,
                                    contentDescription = if (columnCount == 2) "Ubah ke 3 kolom" else "Ubah ke 2 kolom",
                                    tint = InkSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Content Gallery: Either Collapsible Grouped Sections OR Flat Grid
            if (projects.isEmpty() && groups.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyStudioState(
                        title = "Ruang kerja masih kosong",
                        subtitle = "Buat kanvas baru, import gambar dari galeri, atau susun project dengan Grup Baru.",
                        actionLabel = "Buat Kanvas Baru",
                        onAction = { openNewCanvasFor(null) }
                    )
                }
            } else if (showGroupedSections) {
                groups.forEach { group ->
                    val groupItems = filteredBySearch.filter { it.groupId == group.id }
                    val isCollapsed = group.id in collapsedGroupIds

                    item(key = "hdr_${group.id}", span = { GridItemSpan(maxLineSpan) }) {
                        GroupSectionHeader(
                            name = group.name,
                            count = groupItems.size,
                            color = Color(group.colorArgb),
                            collapsed = isCollapsed,
                            canEdit = true,
                            testTag = "group_header_${group.id}",
                            onToggleCollapse = {
                                collapsedGroupIds = if (isCollapsed) collapsedGroupIds - group.id else collapsedGroupIds + group.id
                            },
                            onEdit = { openEditGroupDialog(group) }
                        )
                    }

                    if (!isCollapsed) {
                        if (groupItems.isEmpty()) {
                            item(key = "empty_${group.id}", span = { GridItemSpan(maxLineSpan) }) {
                                EmptyGroupBanner(
                                    groupName = group.name,
                                    accentColor = Color(group.colorArgb),
                                    onAddCanvas = { openNewCanvasFor(group.id) }
                                )
                            }
                        } else {
                            items(groupItems, key = { "grp_${group.id}_${it.id}" }) { project ->
                                ProjectGalleryCard(
                                    project = project,
                                    compact = columnCount >= 3,
                                    groupBadgeColor = null,
                                    onOpen = { onOpenProject(project, group.id) },
                                    onOpenOptions = { projectPendingOptions = project }
                                )
                            }
                        }
                    }
                }

                if (ungroupedProjects.isNotEmpty()) {
                    val isCollapsed = FILTER_UNGROUPED in collapsedGroupIds
                    item(key = "hdr_ungrouped", span = { GridItemSpan(maxLineSpan) }) {
                        GroupSectionHeader(
                            name = "Tanpa Grup",
                            count = ungroupedProjects.size,
                            color = InkMuted,
                            collapsed = isCollapsed,
                            canEdit = false,
                            testTag = "group_header_ungrouped",
                            onToggleCollapse = {
                                collapsedGroupIds = if (isCollapsed) collapsedGroupIds - FILTER_UNGROUPED else collapsedGroupIds + FILTER_UNGROUPED
                            },
                            onEdit = {}
                        )
                    }
                    if (!isCollapsed) {
                        items(ungroupedProjects, key = { "un_${it.id}" }) { project ->
                            ProjectGalleryCard(
                                project = project,
                                compact = columnCount >= 3,
                                groupBadgeColor = null,
                                onOpen = { onOpenProject(project, null) },
                                onOpenOptions = { projectPendingOptions = project }
                            )
                        }
                    }
                }
            } else {
                if (visibleFlatProjects.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val activeGroupName = groupById[validFilter]?.name
                        EmptyStudioState(
                            title = if (searchQuery.isNotBlank()) "Tidak ditemukan" else "Belum ada project",
                            subtitle = when {
                                searchQuery.isNotBlank() -> "Tidak ada project yang cocok dengan \"$searchQuery\"."
                                activeGroupName != null -> "Tambahkan kanvas baru atau pindahkan project ke grup \"$activeGroupName\" lewat tombol ⋮."
                                else -> "Ketuk Kanvas Baru untuk mulai menggambar."
                            },
                            actionLabel = if (searchQuery.isNotBlank()) "Reset Pencarian" else "Kanvas Baru",
                            onAction = {
                                if (searchQuery.isNotBlank()) searchQuery = ""
                                else openNewCanvasFor(validFilter.takeIf { it != FILTER_ALL && it != FILTER_UNGROUPED })
                            }
                        )
                    }
                } else {
                    items(visibleFlatProjects, key = { it.id }) { project ->
                        val gColor = project.groupId?.let { gid -> groupById[gid]?.colorArgb?.let(::Color) }
                        val enteredGroupId = validFilter.takeIf { it != FILTER_ALL && it != FILTER_UNGROUPED }
                        ProjectGalleryCard(
                            project = project,
                            compact = columnCount >= 3,
                            groupBadgeColor = if (validFilter == FILTER_ALL) gColor else null,
                            onOpen = { onOpenProject(project, enteredGroupId) },
                            onOpenOptions = { projectPendingOptions = project }
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showNewCanvasDialog) {
        NewCanvasDialog(
            groups = groups,
            defaultGroupId = newCanvasDefaultGroupId,
            onDismiss = { showNewCanvasDialog = false },
            onCreateBlank = { w, h, label, gid ->
                showNewCanvasDialog = false
                onCreateBlank(w, h, label, gid)
            }
        )
    }

    if (groupDialogVisible) {
        GroupEditorDialog(
            editingGroup = editingGroup,
            onDismiss = {
                groupDialogVisible = false
                assignAfterCreateProjectId = null
            },
            onSave = { name, colorArgb ->
                val targetEdit = editingGroup
                val targetAssignId = assignAfterCreateProjectId
                groupDialogVisible = false
                assignAfterCreateProjectId = null
                if (targetEdit != null) {
                    onUpdateGroup(targetEdit.id, name, colorArgb)
                } else {
                    onCreateGroup(name, colorArgb) { created ->
                        if (targetAssignId != null) {
                            onAssignProjectToGroup(targetAssignId, created.id)
                        }
                    }
                }
            },
            onDelete = editingGroup?.let { target ->
                {
                    groupDialogVisible = false
                    groupPendingDelete = target
                }
            }
        )
    }

    liveOptionsProject?.let { target ->
        ProjectOptionsSheet(
            project = target,
            groups = groups,
            onDismiss = { projectPendingOptions = null },
            onRename = { newName -> onRenameProject(target.id, newName) },
            onAssignGroup = { gid -> onAssignProjectToGroup(target.id, gid) },
            onCreateGroupAndAssign = {
                val pid = target.id
                projectPendingOptions = null
                openCreateGroupDialog(pid)
            },
            onRequestDelete = {
                projectPendingOptions = null
                projectPendingDelete = target
            }
        )
    }

    projectPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            containerColor = StudioCardElevated,
            title = { Text("Hapus project?", style = MaterialTheme.typography.titleMedium, color = InkPrimary) },
            text = { Text("Project \"${target.name}\" akan dihapus permanen dari perangkat.", style = MaterialTheme.typography.bodyMedium, color = InkSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    projectPendingDelete = null
                    onDeleteProject(target.id)
                }) {
                    Text("Hapus", color = AccentCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text("Batal", color = InkSecondary)
                }
            }
        )
    }

    groupPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            containerColor = StudioCardElevated,
            title = { Text("Hapus grup \"${target.name}\"?", style = MaterialTheme.typography.titleMedium, color = InkPrimary) },
            text = { Text("Semua project di dalam grup ini tetap aman dan akan dipindahkan ke Tanpa Grup.", style = MaterialTheme.typography.bodyMedium, color = InkSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    groupPendingDelete = null
                    if (selectedFilter == target.id) selectedFilter = FILTER_ALL
                    onDeleteGroup(target.id)
                }) {
                    Text("Hapus Grup", color = AccentCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { groupPendingDelete = null }) {
                    Text("Batal", color = InkSecondary)
                }
            }
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (highlighted) AccentIvory else StudioCardElevated)
            .border(1.dp, if (highlighted) Color.Transparent else StudioDivider, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (highlighted) StudioBackdrop else AccentIvory,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun CompactActionTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    iconBg: Color,
    cardBg: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, StudioDivider, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupFilterChip(
    label: String,
    count: Int,
    dotColor: Color?,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val bg = when {
        selected && dotColor != null -> dotColor.copy(alpha = 0.2f)
        selected -> AccentIvory
        else -> StudioCard
    }
    val stroke = when {
        selected && dotColor != null -> dotColor.copy(alpha = 0.72f)
        selected -> Color.Transparent
        else -> StudioDivider
    }
    val fg = when {
        selected && dotColor != null -> InkPrimary
        selected -> StudioBackdrop
        else -> InkSecondary
    }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(50))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 13.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = count.toString(),
            style = NumericReadoutStyle.copy(fontSize = 10.sp),
            color = fg.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun GroupSectionHeader(
    name: String,
    count: Int,
    color: Color,
    collapsed: Boolean,
    canEdit: Boolean,
    testTag: String,
    onToggleCollapse: () -> Unit,
    onEdit: () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (collapsed) -90f else 0f,
        animationSpec = spring(),
        label = "groupChevron"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioSheet)
            .border(1.dp, StudioDivider, RoundedCornerShape(12.dp))
            .clickable(onClick = onToggleCollapse)
            .padding(start = 10.dp, end = 2.dp)
            .height(48.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = if (canEdit) Icons.Rounded.Folder else Icons.Rounded.FolderOff,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
            color = InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(StudioCard)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = "$count",
                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                color = InkSecondary
            )
        }
        if (canEdit) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("edit_${testTag}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Ubah nama grup $name",
                    tint = InkSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (collapsed) "Buka grup" else "Tutup grup",
                tint = InkMuted,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
        }
    }
}

@Composable
private fun EmptyGroupBanner(
    groupName: String,
    accentColor: Color,
    onAddCanvas: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioCard.copy(alpha = 0.7f))
            .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Grup \"$groupName\" masih kosong",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .background(accentColor.copy(alpha = 0.16f))
                .clickable(onClick = onAddCanvas)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
            Text("Kanvas", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = accentColor)
        }
    }
}

@Composable
private fun EmptyStudioState(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(20.dp))
            .padding(vertical = 36.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(StudioCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Image, contentDescription = null, tint = InkMuted, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = InkPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .background(AccentIvory)
                .clickable(onClick = onAction)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioBackdrop, modifier = Modifier.size(16.dp))
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = StudioBackdrop
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectGalleryCard(
    project: ProjectRecord,
    compact: Boolean,
    groupBadgeColor: Color?,
    onOpen: () -> Unit,
    onOpenOptions: () -> Unit
) {
    val thumbBitmap = remember(project.thumbnailPath, project.updatedAtMs) {
        project.thumbnailPath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }
    val ratioLabel = remember(project.width, project.height) {
        formatAspectRatioBadge(project.width, project.height)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onOpenOptions
            )
            .testTag("project_card_${project.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (compact) 0.86f else 1.02f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(StudioBackdrop),
            contentAlignment = Alignment.Center
        ) {
            if (thumbBitmap != null && !thumbBitmap.isRecycled) {
                Image(
                    bitmap = thumbBitmap.asImageBitmap(),
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Image, contentDescription = null, tint = InkMuted, modifier = Modifier.size(26.dp))
            }

            // Ratio pill (top-left)
            if (!compact && ratioLabel.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB30E0F12))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = ratioLabel,
                        style = NumericReadoutStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                        color = InkPrimary
                    )
                }
            }

            // Layer count badge (bottom-right)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(if (compact) 5.dp else 7.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB30E0F12))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${project.layerCount}L",
                    style = NumericReadoutStyle.copy(fontSize = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.SemiBold),
                    color = AccentIvory
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (compact) 7.dp else 10.dp, end = 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = if (compact) 6.dp else 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (groupBadgeColor != null) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(groupBadgeColor)
                        )
                    }
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (compact) 11.sp else 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!compact) {
                    Text(
                        text = formatRelativeTime(project.updatedAtMs),
                        style = NumericReadoutStyle.copy(fontSize = 10.sp),
                        color = InkMuted,
                        maxLines = 1
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onOpenOptions)
                    .testTag("project_more_${project.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Opsi project ${project.name}",
                    tint = InkSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
