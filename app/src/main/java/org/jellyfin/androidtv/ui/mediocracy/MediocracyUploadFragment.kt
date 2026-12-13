package org.jellyfin.androidtv.ui.mediocracy

import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.integration.mediocracy.MediocracyApi
import org.jellyfin.androidtv.integration.mediocracy.StorageNode
import org.jellyfin.androidtv.integration.mediocracy.inferShowAndSeason
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.popover.Popover
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.koin.compose.koinInject
import java.io.File

/** Visual tokens mirrored from deploy/web/mediocracy-upload.js */
private val Backdrop = Color(0xC7000000)
private val ModalBg = Color(0xFF181818)
private val ModalBorder = Color(0x1FFFFFFF)
private val FieldBg = Color(0xFF333333)
private val FieldBgFocus = Color(0xFF444444)
private val LabelMuted = Color(0xFFB3B3B3)
private val TextPrimary = Color.White
private val NetflixRed = Color(0xFFE50914)
private val DropzoneBg = Color(0xFF141414)
private val DropzoneBorder = Color(0x38FFFFFF)
private val ProgressTrack = Color(0x2EFFFFFF)
private val LanGreen = Color(0xFF46D369)

class MediocracyUploadFragment : Fragment() {
	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		val api = koinInject<MediocracyApi>()
		val nav = koinInject<NavigationRepository>()
		val scope = rememberCoroutineScope()

		var folders by remember { mutableStateOf(listOf("Movies", "Series")) }
		var folder by remember { mutableStateOf("Movies") }
		var folderCustom by remember { mutableStateOf("") }
		var creatingFolder by remember { mutableStateOf(false) }

		var subfolders by remember { mutableStateOf(listOf<String>()) }
		var subfolder by remember { mutableStateOf("__auto__") }
		var subfolderCustom by remember { mutableStateOf("") }
		var creatingShow by remember { mutableStateOf(false) }

		var nodes by remember { mutableStateOf(listOf<StorageNode>()) }
		var autoNode by remember { mutableStateOf(true) }
		var nodeId by remember { mutableStateOf("") }

		var browsing by remember { mutableStateOf(false) }
		var cwd by remember { mutableStateOf(startDir()) }
		var selected by remember { mutableStateOf<File?>(null) }

		var uploading by remember { mutableStateOf(false) }
		var progress by remember { mutableFloatStateOf(0f) }
		var status by remember { mutableStateOf("") }
		val closeFocus = remember { FocusRequester() }

		fun isShowsFolder(name: String): Boolean {
			val low = name.lowercase()
			return low in setOf("series", "shows", "tv", "tvshows", "tv shows")
		}

		fun detectedHint(): String {
			val file = selected ?: return ""
			if (!isShowsFolder(if (creatingFolder) folderCustom else folder)) return ""
			if (subfolder != "__auto__" && !creatingShow) return ""
			val info = inferShowAndSeason(file.name) ?: return ""
			return "Auto-detected: ${info.first}" + if (info.second.isNotBlank()) " / ${info.second}" else ""
		}

		fun loadSubfolders(parent: String) {
			scope.launch {
				if (!isShowsFolder(parent)) {
					subfolders = emptyList()
					subfolder = "__auto__"
					creatingShow = false
					return@launch
				}
				subfolders = api.folders(parent)
				subfolder = "__auto__"
				creatingShow = false
			}
		}

		LaunchedEffect(Unit) {
			closeFocus.requestFocus()
			scope.launch {
				val disk = api.folders().ifEmpty { listOf("Movies", "Series") }
				folders = disk
				if (folder !in disk) folder = disk.firstOrNull() ?: "Movies"
				loadSubfolders(folder)
				nodes = api.nodes().filter { it.healthy || it.status.isBlank() || it.status.equals("healthy", true) }
				if (nodeId.isBlank()) nodeId = nodes.firstOrNull()?.nodeId.orEmpty()
			}
		}

		fun buildRelPath(file: File): String {
			val folderName = (if (creatingFolder) folderCustom else folder).trim().trim('/')
				.ifBlank { "Movies" }
			val parts = mutableListOf(folderName)
			if (isShowsFolder(folderName)) {
				val detected = inferShowAndSeason(file.name)
				when {
					subfolder == "__auto__" || creatingShow && subfolderCustom.isBlank() -> {
						if (detected != null) {
							parts += detected.first
							if (detected.second.isNotBlank()) parts += detected.second
						}
					}
					creatingShow -> {
						val show = subfolderCustom.trim().trim('/')
						if (show.isNotBlank()) {
							parts += show
							if (detected?.second?.isNotBlank() == true) parts += detected.second
						}
					}
					else -> {
						val show = subfolder.trim().trim('/')
						if (show.isNotBlank() && show != "__auto__" && show != "__new__") {
							parts += show
							if (detected?.second?.isNotBlank() == true) parts += detected.second
						}
					}
				}
			}
			parts += file.name
			return parts.joinToString("/")
		}

		fun startUpload() {
			val file = selected ?: return
			if (uploading) return
			val preferred = if (autoNode) "" else nodeId
			val rel = buildRelPath(file)
			uploading = true
			progress = 0f
			status = if (file.length() > 90L * 1024 * 1024) {
				"Uploading in chunks (Cloudflare-safe)…"
			} else {
				"Uploading…"
			}
			scope.launch {
				val result = withContext(Dispatchers.IO) {
					api.uploadFile(rel, file, preferred) { loaded, total ->
						if (total > 0) progress = (loaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
					}
				}
				uploading = false
				if (result.ok) {
					progress = 1f
					val label = result.nodeId.ifBlank { "auto" }
					status = "Uploaded to node \"$label\"!"
					selected = null
				} else {
					status = result.error.ifBlank { "Upload failed" }
				}
			}
		}

		Box(
			Modifier
				.fillMaxSize()
				.background(Backdrop),
			contentAlignment = Alignment.Center,
		) {
			Column(
				Modifier
					.widthIn(max = 520.dp)
					.fillMaxWidth(0.92f)
					.background(ModalBg, RoundedCornerShape(8.dp))
					.border(1.dp, ModalBorder, RoundedCornerShape(8.dp))
					.padding(horizontal = 28.dp, vertical = 24.dp)
					.verticalScroll(rememberScrollState()),
			) {
				Row(
					Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Text(
						"Upload Media",
						color = TextPrimary,
						fontSize = 22.sp,
						fontWeight = FontWeight.Bold,
						modifier = Modifier.weight(1f),
					)
					UploadIconButton("×", focusRequester = closeFocus) { nav.goBack() }
				}

				Spacer(Modifier.height(16.dp))

				FieldLabel("Library Folder")
				UploadSelect(
					value = if (creatingFolder) "+ Create new folder..." else folder,
					options = folders + "+ Create new folder...",
					enabled = !uploading,
				) { choice ->
					if (choice.startsWith("+ Create")) {
						creatingFolder = true
						folderCustom = ""
						subfolders = emptyList()
					} else {
						creatingFolder = false
						folder = choice
						loadSubfolders(choice)
					}
				}
				if (creatingFolder) {
					Spacer(Modifier.height(8.dp))
					UploadTextField(
						value = folderCustom,
						onValueChange = { folderCustom = it },
						placeholder = "Enter new folder name (e.g. Series)",
						enabled = !uploading,
					)
				}

				val showParent = if (creatingFolder) folderCustom else folder
				if (isShowsFolder(showParent) || (creatingFolder && folderCustom.isNotBlank())) {
					Spacer(Modifier.height(14.dp))
					FieldLabel("Show / Subfolder")
					UploadSelect(
						value = when {
							creatingShow -> "+ Create new show..."
							subfolder == "__auto__" -> "Auto-detect from filename"
							else -> subfolder
						},
						options = listOf("Auto-detect from filename") + subfolders + "+ Create new show...",
						enabled = !uploading,
					) { choice ->
						when {
							choice.startsWith("+ Create") -> {
								creatingShow = true
								subfolderCustom = ""
							}
							choice.startsWith("Auto-detect") -> {
								creatingShow = false
								subfolder = "__auto__"
							}
							else -> {
								creatingShow = false
								subfolder = choice
							}
						}
					}
					if (creatingShow) {
						Spacer(Modifier.height(8.dp))
						UploadTextField(
							value = subfolderCustom,
							onValueChange = { subfolderCustom = it },
							placeholder = "Enter show name (e.g. Avatar The Last Airbender)",
							enabled = !uploading,
						)
					}
					val hint = detectedHint()
					if (hint.isNotBlank()) {
						Text(
							hint,
							color = LanGreen,
							fontSize = 13.sp,
							modifier = Modifier.padding(top = 6.dp),
						)
					}
				}

				Spacer(Modifier.height(14.dp))
				FieldLabel("Storage Node")
				UploadToggle(
					checked = autoNode,
					label = "Auto-select best node",
					enabled = !uploading,
					onCheckedChange = { autoNode = it },
				)
				UploadSelect(
					value = nodes.firstOrNull { it.nodeId == nodeId }?.let { formatNode(it) }
						?: nodes.firstOrNull()?.let { formatNode(it) }
						?: "No nodes",
					options = nodes.map { formatNode(it) },
					enabled = !uploading && !autoNode && nodes.isNotEmpty(),
				) { choice ->
					nodeId = nodes.firstOrNull { formatNode(it) == choice }?.nodeId.orEmpty()
				}

				Spacer(Modifier.height(14.dp))
				Dropzone(
					selected = selected,
					enabled = !uploading,
					onClick = { browsing = true },
				)

				if (progress > 0f || status.isNotBlank()) {
					Spacer(Modifier.height(14.dp))
					Box(
						Modifier
							.fillMaxWidth()
							.height(6.dp)
							.background(ProgressTrack, RoundedCornerShape(3.dp)),
					) {
						Box(
							Modifier
								.fillMaxWidth(progress.coerceIn(0f, 1f))
								.height(6.dp)
								.background(NetflixRed, RoundedCornerShape(3.dp)),
						)
					}
					if (status.isNotBlank()) {
						Text(
							status,
							color = LabelMuted,
							fontSize = 14.sp,
							modifier = Modifier.padding(top = 8.dp),
						)
					}
				}

				Spacer(Modifier.height(16.dp))
				UploadPrimaryButton(
					label = "Upload to Mediocracy",
					enabled = selected != null && !uploading && (!creatingFolder || folderCustom.isNotBlank()),
					onClick = { startUpload() },
				)
			}

			if (browsing) {
				FileBrowserDialog(
					cwd = cwd,
					onCwdChange = { cwd = it },
					onDismiss = { browsing = false },
					onPick = { file ->
						selected = file
						browsing = false
						status = ""
						progress = 0f
					},
				)
			}
		}
	}

	private fun startDir(): File {
		val candidates = listOf(
			File("/storage"),
			File("/mnt/media_rw"),
			Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
			Environment.getExternalStorageDirectory(),
		)
		return candidates.firstOrNull { it.exists() } ?: File("/")
	}
}

private fun formatNode(n: StorageNode): String {
	val gb = if (n.freeBytes > 0) "%.1f GB free".format(n.freeBytes / (1024.0 * 1024.0 * 1024.0)) else "healthy"
	return "${n.nodeId} ($gb)"
}

@Composable
private fun FieldLabel(text: String) {
	Text(
		text,
		color = LabelMuted,
		fontSize = 14.sp,
		fontWeight = FontWeight.SemiBold,
		modifier = Modifier.padding(bottom = 6.dp),
	)
}

@Composable
private fun UploadTextField(
	value: String,
	onValueChange: (String) -> Unit,
	placeholder: String,
	enabled: Boolean,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Box(
		Modifier
			.fillMaxWidth()
			.background(if (focused) FieldBgFocus else FieldBg, RoundedCornerShape(4.dp))
			.border(
				1.dp,
				if (focused) Color.White else Color.Transparent,
				RoundedCornerShape(4.dp),
			)
			.padding(horizontal = 12.dp, vertical = 12.dp),
	) {
		if (value.isBlank()) {
			Text(placeholder, color = LabelMuted, fontSize = 15.sp)
		}
		BasicTextField(
			value = value,
			onValueChange = onValueChange,
			enabled = enabled,
			singleLine = true,
			textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
			cursorBrush = SolidColor(NetflixRed),
			interactionSource = interaction,
			modifier = Modifier.fillMaxWidth(),
		)
	}
}

@Composable
private fun UploadSelect(
	value: String,
	options: List<String>,
	enabled: Boolean,
	onChange: (String) -> Unit,
) {
	var expanded by remember { mutableStateOf(false) }
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Box {
		Row(
			Modifier
				.fillMaxWidth()
				.scale(if (focused) 1.02f else 1f)
				.background(
					when {
						!enabled -> FieldBg.copy(alpha = 0.45f)
						focused -> FieldBgFocus
						else -> FieldBg
					},
					RoundedCornerShape(4.dp),
				)
				.border(1.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(4.dp))
				.clickable(
					enabled = enabled,
					interactionSource = interaction,
					indication = null,
					onClick = { expanded = true },
				)
				.focusable(enabled, interaction)
				.padding(horizontal = 12.dp, vertical = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(value, color = TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
			Text("▾", color = LabelMuted, fontSize = 14.sp)
		}
		Popover(
			expanded = expanded,
			onDismissRequest = { expanded = false },
			alignment = Alignment.BottomStart,
			offset = DpOffset(0.dp, 8.dp),
			backgroundColor = ModalBg,
			shape = RoundedCornerShape(8.dp),
		) {
			Column(
				Modifier
					.widthIn(min = 280.dp, max = 420.dp)
					.heightIn(max = 320.dp)
					.padding(8.dp),
				verticalArrangement = Arrangement.spacedBy(2.dp),
			) {
				options.forEach { option ->
					val optInteraction = remember { MutableInteractionSource() }
					val optFocused by optInteraction.collectIsFocusedAsState()
					val selected = option == value
					Text(
						option,
						color = TextPrimary,
						fontWeight = if (selected || optFocused) FontWeight.Bold else FontWeight.Normal,
						modifier = Modifier
							.fillMaxWidth()
							.background(
								when {
									optFocused -> NetflixRed
									selected -> Color(0xFF3A1515)
									else -> Color.Transparent
								},
								RoundedCornerShape(4.dp),
							)
							.clickable(
								interactionSource = optInteraction,
								indication = null,
								onClick = {
									onChange(option)
									expanded = false
								},
							)
							.focusable(interactionSource = optInteraction)
							.padding(horizontal = 12.dp, vertical = 12.dp),
					)
				}
			}
		}
	}
}

@Composable
private fun UploadToggle(
	checked: Boolean,
	label: String,
	enabled: Boolean,
	onCheckedChange: (Boolean) -> Unit,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Row(
		Modifier
			.padding(bottom = 8.dp)
			.scale(if (focused) 1.03f else 1f)
			.clickable(
				enabled = enabled,
				interactionSource = interaction,
				indication = null,
				onClick = { onCheckedChange(!checked) },
			)
			.focusable(enabled, interaction)
			.padding(vertical = 4.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Box(
			Modifier
				.background(if (checked) NetflixRed else FieldBg, RoundedCornerShape(4.dp))
				.border(1.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(4.dp))
				.padding(horizontal = 8.dp, vertical = 4.dp),
		) {
			Text(if (checked) "✓" else " ", color = TextPrimary, fontSize = 14.sp)
		}
		Text(label, color = TextPrimary, fontSize = 14.sp)
	}
}

@Composable
private fun Dropzone(
	selected: File?,
	enabled: Boolean,
	onClick: () -> Unit,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val border = when {
		focused -> NetflixRed
		else -> DropzoneBorder
	}
	val bg = when {
		focused -> Color(0xFF1E1414)
		else -> DropzoneBg
	}
	Column(
		Modifier
			.fillMaxWidth()
			.background(bg, RoundedCornerShape(6.dp))
			.border(2.dp, border, RoundedCornerShape(6.dp))
			.clickable(
				enabled = enabled,
				interactionSource = interaction,
				indication = null,
				onClick = onClick,
			)
			.focusable(enabled, interaction)
			.padding(horizontal = 16.dp, vertical = 26.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		if (selected == null) {
			Text(
				"Click to choose a video file",
				color = LabelMuted,
				fontSize = 15.sp,
			)
			Text(
				"USB storage or Downloads",
				color = LabelMuted.copy(alpha = 0.7f),
				fontSize = 13.sp,
				modifier = Modifier.padding(top = 6.dp),
			)
		} else {
			val mb = selected.length() / (1024.0 * 1024.0)
			Text(
				"${selected.name} (${"%.1f".format(mb)} MB)",
				color = TextPrimary,
				fontSize = 15.sp,
				fontWeight = FontWeight.SemiBold,
			)
			Text(
				"Press to choose another file",
				color = LabelMuted,
				fontSize = 13.sp,
				modifier = Modifier.padding(top = 6.dp),
			)
		}
	}
}

@Composable
private fun UploadPrimaryButton(
	label: String,
	enabled: Boolean,
	onClick: () -> Unit,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Text(
		label,
		color = TextPrimary,
		fontSize = 16.sp,
		fontWeight = FontWeight.Bold,
		textAlign = TextAlign.Center,
		modifier = Modifier
			.fillMaxWidth()
			.scale(if (focused && enabled) 1.03f else 1f)
			.background(
				when {
					!enabled -> NetflixRed.copy(alpha = 0.45f)
					focused -> Color(0xFFF6121D)
					else -> NetflixRed
				},
				RoundedCornerShape(4.dp),
			)
			.clickable(
				enabled = enabled,
				interactionSource = interaction,
				indication = null,
				onClick = onClick,
			)
			.focusable(enabled, interaction)
			.padding(vertical = 14.dp),
	)
}

@Composable
private fun UploadIconButton(
	label: String,
	focusRequester: FocusRequester? = null,
	onClick: () -> Unit,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Text(
		label,
		color = if (focused) TextPrimary else LabelMuted,
		fontSize = 28.sp,
		modifier = Modifier
			.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(8.dp),
	)
}

@Composable
private fun FileBrowserDialog(
	cwd: File,
	onCwdChange: (File) -> Unit,
	onDismiss: () -> Unit,
	onPick: (File) -> Unit,
) {
	Box(
		Modifier
			.fillMaxSize()
			.background(Backdrop)
			.clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onDismiss() },
		contentAlignment = Alignment.Center,
	) {
		Column(
			Modifier
				.widthIn(max = 560.dp)
				.fillMaxWidth(0.94f)
				.heightIn(max = 480.dp)
				.background(ModalBg, RoundedCornerShape(8.dp))
				.border(1.dp, ModalBorder, RoundedCornerShape(8.dp))
				.clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
				.padding(20.dp),
		) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text(
					"Choose a file",
					color = TextPrimary,
					fontWeight = FontWeight.Bold,
					fontSize = 18.sp,
					modifier = Modifier.weight(1f),
				)
				UploadIconButton("×", onClick = onDismiss)
			}
			Text(
				cwd.absolutePath,
				color = LabelMuted,
				fontSize = 12.sp,
				modifier = Modifier.padding(bottom = 10.dp),
			)
			LazyColumn(
				Modifier
					.fillMaxWidth()
					.weight(1f, fill = false)
					.heightIn(max = 360.dp),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				item {
					BrowserRow("..") {
						cwd.parentFile?.let(onCwdChange)
					}
				}
				items(
					cwd.listFiles()
						.orEmpty()
						.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }),
				) { file ->
					val label = if (file.isDirectory) "📁 ${file.name}" else file.name
					BrowserRow(label) {
						if (file.isDirectory) onCwdChange(file)
						else if (isUploadable(file)) onPick(file)
					}
				}
			}
		}
	}
}

@Composable
private fun BrowserRow(label: String, onClick: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Text(
		label,
		color = TextPrimary,
		fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
		modifier = Modifier
			.fillMaxWidth()
			.background(if (focused) NetflixRed else FieldBg, RoundedCornerShape(4.dp))
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(horizontal = 12.dp, vertical = 12.dp),
	)
}

private fun isUploadable(file: File): Boolean {
	val ext = file.extension.lowercase()
	return ext in setOf("mkv", "mp4", "m4v", "mov", "avi", "webm", "srt", "vtt", "ts", "m2ts")
}
