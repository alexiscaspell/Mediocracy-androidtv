package org.jellyfin.androidtv.ui.mediocracy

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.integration.mediocracy.DownloadFilterState
import org.jellyfin.androidtv.integration.mediocracy.MediocracyApi
import org.jellyfin.androidtv.integration.mediocracy.SubtitleLibItem
import org.jellyfin.androidtv.integration.mediocracy.SubtitleSearchHit
import org.jellyfin.androidtv.integration.mediocracy.TorrentHit
import org.jellyfin.androidtv.integration.mediocracy.TorrentJob
import org.jellyfin.androidtv.integration.mediocracy.TorrentVendor
import org.jellyfin.androidtv.integration.mediocracy.TvEpisode
import org.jellyfin.androidtv.integration.mediocracy.TvShow
import org.jellyfin.androidtv.integration.mediocracy.filterTorrentHits
import org.jellyfin.androidtv.integration.mediocracy.pickBestEpisode
import org.jellyfin.androidtv.integration.mediocracy.pickSeasonPack
import org.jellyfin.androidtv.integration.mediocracy.torrentMatchesShow
import org.jellyfin.androidtv.integration.mediocracy.showYear
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.popover.Popover
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.koin.compose.koinInject

private val Bg = Color(0xFF0E0E12)
private val CardBg = Color(0xFF18181F)
private val Muted = Color(0xFF8E8E98)
private val Accent = Color(0xFF8B5CF6)
private val Seed = Color(0xFF46D369)
private val FocusRing = Color.White
private val IdleBorder = Color(0xFF5A5A6A)
private val FocusFill = Color(0xFF2E2E3A)

class MediocracyDownloadFragment : Fragment() {
	companion object {
		const val EXTRA_QUERY = "query"
	}

	@OptIn(ExperimentalLayoutApi::class)
	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	) = content {
		val api = koinInject<MediocracyApi>()
		val nav = koinInject<NavigationRepository>()
		val scope = rememberCoroutineScope()
		val keyboard = LocalSoftwareKeyboardController.current
		val focusManager = LocalFocusManager.current
		val view = LocalView.current
		val resultsFocus = remember { FocusRequester() }
		val tabsFocus = remember { FocusRequester() }

		fun dismissKeyboard() {
			keyboard?.hide()
			focusManager.clearFocus(force = true)
			val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
			imm?.hideSoftInputFromWindow(view.windowToken, 0)
		}

		var tab by remember { mutableIntStateOf(0) }
		var query by remember { mutableStateOf(arguments?.getString(EXTRA_QUERY).orEmpty()) }
		var editingQuery by remember { mutableStateOf(false) }
		var queryField by remember {
			mutableStateOf(TextFieldValue(query, TextRange(query.length)))
		}
		val editFocus = remember { FocusRequester() }
		var status by remember { mutableStateOf("") }
		var rawHits by remember { mutableStateOf(listOf<TorrentHit>()) }
		var shows by remember { mutableStateOf(listOf<TvShow>()) }
		var show by remember { mutableStateOf<TvShow?>(null) }
		var season by remember { mutableIntStateOf(1) }
		var episodes by remember { mutableStateOf(listOf<TvEpisode>()) }
		var selectedEps by remember { mutableStateOf(setOf<Int>()) }
		var pickerEp by remember { mutableStateOf<TvEpisode?>(null) }
		var pickerHits by remember { mutableStateOf(listOf<TorrentHit>()) }
		var jobs by remember { mutableStateOf(listOf<TorrentJob>()) }
		var cancelingIds by remember { mutableStateOf(setOf<String>()) }
		var vendors by remember { mutableStateOf(listOf<TorrentVendor>()) }
		var filters by remember { mutableStateOf(DownloadFilterState()) }
		var libItems by remember { mutableStateOf(listOf<SubtitleLibItem>()) }
		var subHits by remember { mutableStateOf(listOf<SubtitleSearchHit>()) }
		var selectedLib by remember { mutableStateOf<SubtitleLibItem?>(null) }
		val destLib = "Series"

		val hits = remember(rawHits, filters) { filterTorrentHits(rawHits, filters) }
		val vendorParam = if (filters.source == "all") "" else filters.source
		val tabs = listOf("Movies", "Series", "Subtitles", "Jobs", "Sources")

		LaunchedEffect(Unit) {
			vendors = api.listVendors().filter { it.enabled }
			tabsFocus.requestFocus()
		}
		LaunchedEffect(show) { if (show != null) dismissKeyboard() }
		LaunchedEffect(tab) {
			if (tab == 3) {
				while (true) {
					val dl = api.torrentJobs()
					val tc = api.transcodeJobs().map { j ->
						TorrentJob(
							id = j.id.ifBlank { j.status.id },
							nodeId = j.nodeId,
							relDir = j.status.outputRelPath,
							title = "[Transcode ${j.status.preset}] ${j.status.title.ifBlank { j.status.outputRelPath }}",
							createdAt = j.status.updatedAt,
							agent = org.jellyfin.androidtv.integration.mediocracy.TorrentAgentStatus(
								state = j.status.state.ifBlank { "queued" },
								progressPct = j.status.progressPct,
								error = j.status.error,
							),
						)
					}
					jobs = (dl + tc)
						.sortedWith(
							compareByDescending<TorrentJob> { it.createdAt.ifBlank { it.id } }
								.thenByDescending { it.id },
						)
					delay(2500)
				}
			}
		}

		fun finishEditing(run: Boolean) {
			query = queryField.text
			editingQuery = false
			dismissKeyboard()
			if (run) {
				scope.launch {
					status = "Searching…"
					when (tab) {
						0 -> {
							rawHits = api.torrentSearch(query, "movies", vendorParam, if (filters.sort == "size") "size" else "seeders")
							status = "${filterTorrentHits(rawHits, filters).size} results"
							resultsFocus.requestFocus()
						}
						1 -> {
							show = null
							shows = api.tvSearch(query)
							status = "${shows.size} shows"
							resultsFocus.requestFocus()
						}
						2 -> {
							selectedLib = null
							libItems = api.subtitleLibrary(query)
							subHits = emptyList()
							status = "${libItems.size} titles"
							resultsFocus.requestFocus()
						}
					}
				}
			}
		}

		fun startEditing() {
			queryField = TextFieldValue(query, TextRange(query.length))
			editingQuery = true
		}

		LaunchedEffect(editingQuery) {
			if (editingQuery) {
				editFocus.requestFocus()
				delay(50)
				keyboard?.show()
				val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
				imm?.showSoftInput(view, InputMethodManager.SHOW_FORCED)
			}
		}

		Column(Modifier.fillMaxSize().background(Bg)) {
			Row(
				Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Chip("← Back", onClick = { if (show != null) show = null else nav.goBack() })
				Text(
					"Download",
					color = Color.White,
					fontSize = 26.sp,
					fontWeight = FontWeight.Bold,
					modifier = Modifier.padding(start = 16.dp).weight(1f),
				)
			}
			Row(Modifier.padding(horizontal = 28.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
				tabs.forEachIndexed { i, label ->
					TabChip(
						label = label,
						selected = tab == i,
						focusRequester = if (i == 0) tabsFocus else null,
						onClick = {
							if (editingQuery) finishEditing(run = false)
							else dismissKeyboard()
							tab = i
							if (i != 1) show = null
							if (i == 2 && filters.language == "any") {
								filters = filters.copy(language = "en")
							}
						},
					)
				}
			}
			Text(status, color = Muted, modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp))

			if (tab in 0..2 && show == null) {
				Row(
					Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					val searchInteraction = remember { MutableInteractionSource() }
					val searchFocused by searchInteraction.collectIsFocusedAsState()
					val placeholder = when (tab) {
						1 -> "Search a TV series"
						2 -> "Search library title"
						else -> "Search or paste magnet"
					}
					if (editingQuery) {
						BasicTextField(
							value = queryField,
							onValueChange = { queryField = it },
							singleLine = true,
							textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 18.sp),
							cursorBrush = SolidColor(Accent),
							keyboardOptions = KeyboardOptions.Default.copy(
								imeAction = ImeAction.Search,
								showKeyboardOnFocus = true,
							),
							keyboardActions = KeyboardActions { finishEditing(run = true) },
							modifier = Modifier
								.weight(1f)
								.focusRequester(editFocus)
								.onPreviewKeyEvent { event ->
									if (event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
									when (event.key) {
										Key.Escape, Key.Back -> {
											finishEditing(run = false)
											true
										}
										else -> false
									}
								}
								.background(Color(0xFF2A1848), RoundedCornerShape(22.dp))
								.border(3.dp, FocusRing, RoundedCornerShape(22.dp))
								.padding(horizontal = 18.dp, vertical = 14.dp),
						)
					} else {
						Box(
							modifier = Modifier
								.weight(1f)
								.scale(if (searchFocused) 1.03f else 1f)
								.background(
									if (searchFocused) Color(0xFF2A1848) else Color(0xFF1A1A22),
									RoundedCornerShape(22.dp),
								)
								.border(
									width = if (searchFocused) 3.dp else 2.dp,
									color = if (searchFocused) FocusRing else IdleBorder,
									shape = RoundedCornerShape(22.dp),
								)
								.clickable(
									interactionSource = searchInteraction,
									indication = null,
									onClick = { startEditing() },
								)
								.focusable(interactionSource = searchInteraction)
								.onPreviewKeyEvent { event ->
									if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
									when (event.key) {
										Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
											startEditing()
											true
										}
										else -> false
									}
								}
								.padding(horizontal = 18.dp, vertical = 14.dp),
						) {
							Text(
								if (query.isBlank()) placeholder else query,
								color = when {
									searchFocused && query.isBlank() -> Color(0xFFE8E8F0)
									query.isBlank() -> Muted
									else -> Color.White
								},
								fontSize = 18.sp,
								fontWeight = if (searchFocused) FontWeight.SemiBold else FontWeight.Normal,
							)
						}
					}
					Chip("Search", primary = true, onClick = {
						query = queryField.text
						finishEditing(run = true)
					})
				}
				FlowRow(
					Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					if (tab == 0) SelectChip("Sort", filters.sort, listOf("seeders", "size", "seeders_size")) { filters = filters.copy(sort = it) }
					if (tab != 2) SelectChip("Quality", filters.resolution, listOf("any", "2160p", "1080p", "720p", "sd")) { filters = filters.copy(resolution = it) }
					if (tab == 0) {
						SelectChip("Min", filters.sizeMin, listOf("any", "1gb", "3gb", "8gb")) { filters = filters.copy(sizeMin = it) }
						SelectChip("Max", filters.sizeMax, listOf("any", "2gb", "5gb", "10gb", "20gb")) { filters = filters.copy(sizeMax = it) }
					}
					SelectChip("Lang", filters.language, if (tab == 2) listOf("en", "es", "fr", "pt") else listOf("any", "en", "es", "multi")) {
						filters = filters.copy(language = it)
					}
					if (tab == 0) SelectChip("Subs", filters.subtitles, listOf("any", "with", "none")) { filters = filters.copy(subtitles = it) }
					if (tab != 2) {
						val src = listOf("all") + vendors.filter {
							it.kind == "apibay" || it.kind == "torznab" || it.kind == "torrentio" || it.kind == "knaben" || it.kind == "yts"
						}.map { it.id }
						if (src.size > 1) SelectChip("Source", filters.source, src) { filters = filters.copy(source = it) }
					}
				}
			}

			when {
				tab == 0 -> LazyRow(
					Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(resultsFocus),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					items(hits, key = { it.magnet.ifBlank { it.title } }) { hit ->
						ResultCard(
							badge = hit.indexer.ifBlank { "torrent" },
							title = hit.title,
							meta = formatSize(hit.sizeBytes),
							seeders = hit.seeders,
							onClick = {
								scope.launch {
									runCatching { api.torrentAdd(hit.magnet, "Movies", hit.title); status = "Queued" }
										.onFailure { status = it.message ?: "failed" }
								}
							},
						)
					}
				}
				tab == 1 && show == null -> LazyRow(
					Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(resultsFocus),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					items(shows, key = { it.id }) { s ->
						ResultCard(
							badge = s.premiered.take(4),
							title = s.name,
							meta = "",
							seeders = 0,
							imageUrl = s.image?.bestUrl().orEmpty(),
							poster = true,
							onClick = {
								dismissKeyboard()
								scope.launch {
									val loaded = api.tvShow(s.id).takeIf { it.id != 0 } ?: s
									show = loaded
									val nums = loaded.seasons.map { it.number }.filter { it > 0 }
									season = nums.firstOrNull() ?: 1
									episodes = api.tvSeason(s.id, season)
									selectedEps = emptySet()
									status = loaded.name
								}
							},
						)
					}
				}
				tab == 1 && show != null -> SeriesDetail(
					show = show!!,
					season = season,
					episodes = episodes,
					selected = selectedEps,
					pickerEp = pickerEp,
					pickerHits = pickerHits,
					onBack = { pickerEp = null; show = null },
					onSeason = { next ->
						season = next
						pickerEp = null
						scope.launch { episodes = api.tvSeason(show!!.id, next); selectedEps = emptySet() }
					},
					onToggle = { n -> selectedEps = if (n in selectedEps) selectedEps - n else selectedEps + n },
					onSelectAll = { selectedEps = episodes.map { it.number }.toSet() },
					onClear = { selectedEps = emptySet() },
					onPack = {
						scope.launch {
							status = "Searching season pack…"
							val s = show!!
							val year = showYear(s.premiered, s.yearSpan)
							val results = filterTorrentHits(api.torrentSearch("${s.name} S${"%02d".format(season)}", "tv", vendorParam), filters)
							val pack = pickSeasonPack(results, s.name, season, year)
							if (pack == null) status = "No season pack found"
							else {
								api.torrentAdd(pack.magnet, "$destLib/${s.name}/Season ${"%02d".format(season)}", pack.title)
								status = "Queued pack"
							}
						}
					},
					onChooseTorrent = {
						if (selectedEps.size != 1) {
							status = "Select exactly one episode to choose its torrent"
						} else {
							val num = selectedEps.first()
							val ep = episodes.firstOrNull { it.number == num }
							if (ep != null) {
								scope.launch {
									val s = show!!
									val year = showYear(s.premiered, s.yearSpan)
									val code = "S${"%02d".format(season)}E${"%02d".format(num)}"
									status = "Searching torrents for $code…"
									val raw = api.torrentSearch("${s.name} $code", "tv", vendorParam)
									val matched = filterTorrentHits(raw, filters)
										.filter { torrentMatchesShow(it.title, s.name, season, num, year) }
										.sortedWith(compareByDescending<TorrentHit> { it.liveSeeders }.thenByDescending { it.seeders })
									pickerEp = ep
									pickerHits = matched
									status = if (matched.isEmpty()) "No torrents found for $code" else "${matched.size} torrents for $code — select one"
								}
							}
						}
					},
					onClosePicker = { pickerEp = null; pickerHits = emptyList(); status = "" },
					onPickTorrent = { hit ->
						scope.launch {
							val s = show!!
							api.torrentAdd(hit.magnet, "$destLib/${s.name}/Season ${"%02d".format(season)}", hit.title)
							pickerEp = null
							pickerHits = emptyList()
							status = "Queued ${hit.title}"
							tab = 3
						}
					},
					onDownloadSelected = {
						scope.launch {
							val s = show!!
							val year = showYear(s.premiered, s.yearSpan)
							var n = 0
							for (num in selectedEps.sorted()) {
								val ep = episodes.firstOrNull { it.number == num } ?: continue
								val results = filterTorrentHits(
									api.torrentSearch("${s.name} S${"%02d".format(season)}E${"%02d".format(num)}", "tv", vendorParam),
									filters,
								)
								val best = pickBestEpisode(results, s.name, season, num, year, ep.name) ?: continue
								api.torrentAdd(best.magnet, "$destLib/${s.name}/Season ${"%02d".format(season)}", best.title)
								n += 1
							}
							status = "Queued $n"
						}
					},
				)
				tab == 2 && selectedLib == null -> LazyRow(
					Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(resultsFocus),
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					items(libItems, key = { it.id }) { item ->
						ResultCard(
							badge = item.type,
							title = item.title,
							meta = item.imdbId.ifBlank { item.relPath },
							seeders = 0,
							onClick = {
								scope.launch {
									selectedLib = item
									subHits = emptyList()
									status = "Searching subtitles for ${item.title}…"
									val lang = filters.language.let { if (it == "any") "en" else it }
									val outcome = api.subtitleSearch(item, lang)
									subHits = outcome.results
									status = when {
										outcome.results.isNotEmpty() -> "${outcome.results.size} subtitles — pick one to attach"
										outcome.error.isNotBlank() -> outcome.error
										else -> "No subtitles found for ${item.title}"
									}
								}
							},
						)
					}
				}
				tab == 2 && selectedLib != null -> Column(
					Modifier.fillMaxSize().padding(horizontal = 28.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Row(
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						Chip("← Library") {
							selectedLib = null
							subHits = emptyList()
							status = "${libItems.size} titles"
						}
						Text(
							selectedLib!!.title,
							color = Color.White,
							fontWeight = FontWeight.Bold,
							fontSize = 20.sp,
						)
					}
					LazyRow(
						Modifier.fillMaxWidth().focusRequester(resultsFocus),
						horizontalArrangement = Arrangement.spacedBy(12.dp),
					) {
						items(subHits, key = { it.id.ifBlank { it.downloadUrl } }) { hit ->
							ResultCard(
								badge = hit.language.ifBlank { hit.source },
								title = hit.release.ifBlank { hit.title },
								meta = listOf(hit.provider, hit.source).filter { it.isNotBlank() }.joinToString(" · "),
								seeders = 0,
								onClick = {
									val lib = selectedLib ?: return@ResultCard
									scope.launch {
										status = "Attaching to ${lib.title}…"
										val lang = filters.language.let { if (it == "any") "en" else it }
										val attached = api.subtitleAttach(lib, hit, lang)
										status = if (attached.ok) {
											"Attached to ${lib.title}" +
												attached.relPath.takeIf { it.isNotBlank() }?.let { " → $it" }.orEmpty()
										} else {
											attached.error.ifBlank { "Attach failed" }
										}
									}
								},
							)
						}
					}
				}
				tab == 3 -> {
					if (jobs.isEmpty()) {
						Text(
							"No downloads yet.",
							color = Muted,
							modifier = Modifier.padding(28.dp),
						)
					} else {
						LazyColumn(
							modifier = Modifier
								.fillMaxSize()
								.padding(horizontal = 28.dp, vertical = 12.dp),
							verticalArrangement = Arrangement.spacedBy(10.dp),
						) {
							item {
								Text(
									"Active and recent downloads",
									color = Muted,
									modifier = Modifier.padding(bottom = 4.dp),
								)
							}
							items(jobs, key = { it.id.ifBlank { it.title } }) { job ->
								JobCard(
									job = job,
									canceling = job.id in cancelingIds,
									onCancel = {
										if (job.id.isBlank() || job.id in cancelingIds) return@JobCard
										scope.launch {
											cancelingIds = cancelingIds + job.id
											val ok = runCatching {
												if (job.id.startsWith("x")) api.transcodeCancel(job.id) else api.torrentCancel(job.id)
											}.getOrDefault(false)
											if (ok) {
												jobs = api.torrentJobs()
													.sortedWith(
														compareByDescending<TorrentJob> { it.createdAt.ifBlank { it.id } }
															.thenByDescending { it.id },
													)
												status = "Canceled ${job.title.ifBlank { job.id }}"
											} else {
												status = "Cancel failed"
											}
											cancelingIds = cancelingIds - job.id
										}
									},
								)
							}
						}
					}
				}
				tab == 4 -> LazyColumn(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
					items(vendors, key = { it.id }) { v ->
						FocusRow(
							label = "${v.name}   ·   ${v.kind}   ·   ${if (v.enabled) "on" else "off"}",
							onClick = {},
						)
					}
				}
			}
		}
	}
}

@Composable
private fun SeriesDetail(
	show: TvShow,
	season: Int,
	episodes: List<TvEpisode>,
	selected: Set<Int>,
	pickerEp: TvEpisode?,
	pickerHits: List<TorrentHit>,
	onBack: () -> Unit,
	onSeason: (Int) -> Unit,
	onToggle: (Int) -> Unit,
	onSelectAll: () -> Unit,
	onClear: () -> Unit,
	onPack: () -> Unit,
	onChooseTorrent: () -> Unit,
	onClosePicker: () -> Unit,
	onPickTorrent: (TorrentHit) -> Unit,
	onDownloadSelected: () -> Unit,
) {
	val nums = show.seasons.map { it.number }.filter { it > 0 }.ifEmpty { listOf(season) }
	val poster = show.image?.bestUrl().orEmpty()
	Row(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
		Column(Modifier.weight(1.1f)) {
			Chip("← Back to results", onClick = onBack)
			Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
				if (poster.isNotBlank()) {
					AsyncImage(
						model = poster,
						contentDescription = show.name,
						contentScale = ContentScale.Crop,
						modifier = Modifier
							.width(140.dp)
							.aspectRatio(2f / 3f)
							.background(Color(0xFF111111), RoundedCornerShape(10.dp)),
					)
				}
				Column(Modifier.weight(1f)) {
					Text(show.name, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
					Text(show.premiered.take(4), color = Muted, modifier = Modifier.padding(top = 6.dp))
					Text(show.summary.take(420), color = Color(0xC8FFFFFF), modifier = Modifier.padding(top = 12.dp))
				}
			}
		}
		Column(
			Modifier.weight(1f).fillMaxHeight().background(CardBg, RoundedCornerShape(14.dp)).padding(14.dp),
		) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				Text("Season $season", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
				Chip("‹", onClick = {
					val i = (nums.indexOf(season) - 1).coerceAtLeast(0)
					onSeason(nums[i])
				})
				Chip("›", onClick = {
					val i = (nums.indexOf(season) + 1).coerceAtMost(nums.lastIndex)
					onSeason(nums[i])
				})
			}
			FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
				Chip("Select season", primary = true, onClick = onSelectAll)
				Chip("Clear", onClick = onClear)
				Chip("Find season pack", onClick = onPack)
				Chip("Choose torrent", onClick = onChooseTorrent)
				Chip("Download selected (${selected.size})", primary = true, onClick = onDownloadSelected)
			}
			if (pickerEp != null) {
				Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 8.dp)) {
					Chip("← Episodes", onClick = onClosePicker)
					Text("Torrents for S${"%02d".format(season)}E${"%02d".format(pickerEp.number)}", color = Muted, fontSize = 14.sp)
				}
				if (pickerHits.isEmpty()) {
					Text("No torrents found for this episode", color = Muted, modifier = Modifier.padding(8.dp))
				} else {
					LazyColumn(Modifier.weight(1f)) {
						items(pickerHits) { hit ->
							val hitInteraction = remember { MutableInteractionSource() }
							val hitFocused by hitInteraction.collectIsFocusedAsState()
							Row(
								Modifier.fillMaxWidth().padding(vertical = 4.dp)
									.scale(if (hitFocused) 1.02f else 1f)
									.background(if (hitFocused) Color(0xFF3B2A5C) else Color(0xFF121218), RoundedCornerShape(8.dp))
									.border(if (hitFocused) 3.dp else 1.dp, if (hitFocused) FocusRing else IdleBorder, RoundedCornerShape(8.dp))
									.clickable(interactionSource = hitInteraction, indication = null) { onPickTorrent(hit) }
									.focusable(interactionSource = hitInteraction)
									.padding(10.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(Modifier.weight(1f)) {
									Text(hit.title.ifBlank { "Untitled" }, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
									Text(
										"${formatSize(hit.sizeBytes)} · ${hit.indexer.ifBlank { hit.vendorId }} · ${hit.seeders} seeders",
										color = Muted,
										fontSize = 12.sp,
									)
								}
								Spacer(Modifier.width(8.dp))
								Text(
									if (hit.liveSeeders) "LIVE" else "UNVERIFIED",
									color = if (hit.liveSeeders) Color(0xFF46D369) else Muted,
									fontSize = 11.sp,
									fontWeight = FontWeight.Bold,
								)
							}
						}
					}
				}
			} else {
			LazyColumn(Modifier.weight(1f)) {
				items(episodes, key = { it.id }) { ep ->
					val on = ep.number in selected
					val thumb = ep.image?.bestUrl().orEmpty()
					val epInteraction = remember { MutableInteractionSource() }
					val epFocused by epInteraction.collectIsFocusedAsState()
					Row(
						Modifier.fillMaxWidth().padding(vertical = 4.dp)
							.scale(if (epFocused) 1.02f else 1f)
							.background(
								when {
									epFocused -> Color(0xFF3B2A5C)
									on -> Color(0x248B5CF6)
									else -> Color(0xFF121218)
								},
								RoundedCornerShape(8.dp),
							)
							.border(
								width = if (epFocused) 3.dp else 1.dp,
								color = when {
									epFocused -> FocusRing
									on -> Accent
									else -> IdleBorder
								},
								shape = RoundedCornerShape(8.dp),
							)
							.clickable(interactionSource = epInteraction, indication = null) { onToggle(ep.number) }
							.focusable(interactionSource = epInteraction)
							.padding(8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(if (on) "✓" else "○", color = if (on) Accent else Muted, modifier = Modifier.width(28.dp))
						if (thumb.isNotBlank()) {
							AsyncImage(
								model = thumb,
								contentDescription = ep.name,
								contentScale = ContentScale.Crop,
								modifier = Modifier
									.width(88.dp)
									.height(50.dp)
									.background(Color(0xFF111111), RoundedCornerShape(6.dp)),
							)
						} else {
							Box(
								modifier = Modifier
									.width(88.dp)
									.height(50.dp)
									.background(Color(0xFF111111), RoundedCornerShape(6.dp)),
								contentAlignment = Alignment.Center,
							) { Text("—", color = Muted, fontSize = 12.sp) }
						}
						Spacer(Modifier.width(10.dp))
						Column(Modifier.weight(1f)) {
							Text("S${"%02d".format(season)}E${"%02d".format(ep.number)}  ${ep.name}", color = Color.White)
							if (ep.airdate.isNotBlank()) Text(ep.airdate, color = Muted, fontSize = 12.sp)
						}
					}
				}
			}
			}
		}
	}
}

private fun jobIsActive(state: String): Boolean {
	val s = state.lowercase()
	return s == "queued" || s == "fetching_metadata" || s == "downloading" || s == "transcoding"
}

private fun formatJobBytes(n: Long): String {
	if (n <= 0) return ""
	val kb = 1024.0
	val mb = kb * 1024
	val gb = mb * 1024
	return when {
		n >= gb -> "%.1f GB".format(n / gb)
		n >= mb -> "%.0f MB".format(n / mb)
		n >= kb -> "%.0f KB".format(n / kb)
		else -> "$n B"
	}
}

private fun formatJobSpeed(bps: Long): String {
	if (bps <= 0) return ""
	return formatJobBytes(bps) + "/s"
}

private fun formatJobEta(seconds: Long): String {
	if (seconds <= 0) return ""
	val h = seconds / 3600
	val m = (seconds % 3600) / 60
	val s = seconds % 60
	return when {
		h > 0 -> "%dh %02dm".format(h, m)
		m > 0 -> "%dm %02ds".format(m, s)
		else -> "%ds".format(s)
	}
}

@Composable
private fun JobCard(
	job: TorrentJob,
	canceling: Boolean,
	onCancel: () -> Unit,
) {
	val agent = job.agent
	val stateName = agent?.state?.ifBlank { "unknown" } ?: "unknown"
	val pct = (agent?.progressPct ?: 0.0).coerceIn(0.0, 100.0)
	val done = agent?.bytesComplete ?: 0L
	val total = agent?.bytesTotal ?: 0L
	val parts = buildList {
		add(stateName)
		add("%.1f%%".format(pct))
		if (total > 0) add("${formatJobBytes(done)} / ${formatJobBytes(total)}")
		formatJobSpeed(agent?.downloadBytesSec ?: 0).takeIf { it.isNotBlank() }?.let(::add)
		if (stateName.equals("downloading", ignoreCase = true)) {
			formatJobEta(agent?.etaSeconds ?: 0).takeIf { it.isNotBlank() }?.let(::add)
		}
		job.nodeId.takeIf { it.isNotBlank() }?.let { add("@ $it") }
		agent?.error?.takeIf { it.isNotBlank() }?.let(::add)
	}
	val barColor = when (stateName.lowercase()) {
		"completed" -> Seed
		"failed" -> Color(0xFFE50914)
		"canceled", "cancelled" -> Color(0xFF6B6B76)
		else -> Accent
	}
	val active = jobIsActive(stateName)
	Column(
		Modifier
			.fillMaxWidth()
			.background(CardBg, RoundedCornerShape(8.dp))
			.padding(14.dp),
	) {
		Row(
			verticalAlignment = Alignment.Top,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Column(Modifier.weight(1f)) {
				Text(
					job.title.ifBlank { job.id.ifBlank { "Download" } },
					color = Color.White,
					fontWeight = FontWeight.Bold,
				)
				Text(
					parts.joinToString(" · "),
					color = Muted,
					fontSize = 13.sp,
					modifier = Modifier.padding(top = 4.dp),
				)
			}
			if (active) {
				Chip(
					label = if (canceling) "Canceling…" else "Cancel",
					onClick = onCancel,
				)
			}
		}
		Box(
			Modifier
				.fillMaxWidth()
				.padding(top = 8.dp)
				.height(8.dp)
				.background(Color(0x1FFFFFFF), RoundedCornerShape(4.dp)),
		) {
			Box(
				Modifier
					.fillMaxWidth(fraction = (pct / 100.0).toFloat().coerceIn(0f, 1f))
					.fillMaxHeight()
					.background(barColor, RoundedCornerShape(4.dp)),
			)
		}
	}
}

@Composable
private fun ResultCard(
	badge: String,
	title: String,
	meta: String,
	seeders: Int,
	onClick: () -> Unit,
	imageUrl: String = "",
	poster: Boolean = false,
) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Column(
		Modifier
			.width(if (poster) 160.dp else 220.dp)
			.heightIn(min = if (poster) 260.dp else 160.dp)
			.scale(if (focused) 1.06f else 1f)
			.background(if (focused) FocusFill else CardBg, RoundedCornerShape(10.dp))
			.border(
				width = if (focused) 3.dp else 1.dp,
				color = if (focused) FocusRing else IdleBorder,
				shape = RoundedCornerShape(10.dp),
			)
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction),
	) {
		if (poster) {
			if (imageUrl.isNotBlank()) {
				AsyncImage(
					model = imageUrl,
					contentDescription = title,
					contentScale = ContentScale.Crop,
					modifier = Modifier
						.fillMaxWidth()
						.aspectRatio(2f / 3f)
						.background(Color(0xFF111111)),
				)
			} else {
				Box(
					modifier = Modifier
						.fillMaxWidth()
						.aspectRatio(2f / 3f)
						.background(Color(0xFF111111)),
					contentAlignment = Alignment.Center,
				) { Text("No art", color = Muted, fontSize = 12.sp) }
			}
			Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
				Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2)
				if (badge.isNotBlank()) Text(badge, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
			}
		} else {
			Column(Modifier.padding(14.dp)) {
				if (badge.isNotBlank()) {
					Text(badge, color = Color(0xFFD6D6DE), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.background(Color(0x14FFFFFF), RoundedCornerShape(99.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
				}
				Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 4, modifier = Modifier.padding(top = 10.dp))
				if (meta.isNotBlank()) Text(meta, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
				if (seeders > 0) Text("▲ $seeders", color = Seed, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
			}
		}
	}
}

@Composable
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit, focusRequester: FocusRequester? = null) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val bg = when {
		focused -> Accent
		selected -> Color(0xFF3B2A5C)
		else -> Color(0xFF1A1A22)
	}
	val border = when {
		focused -> FocusRing
		selected -> Accent
		else -> IdleBorder
	}
	Text(
		label,
		color = Color.White,
		fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.SemiBold,
		fontSize = 16.sp,
		modifier = Modifier
			.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
			.scale(if (focused) 1.08f else 1f)
			.background(bg, RoundedCornerShape(10.dp))
			.border(if (focused) 3.dp else 2.dp, border, RoundedCornerShape(10.dp))
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(horizontal = 18.dp, vertical = 12.dp),
	)
}

@Composable
private fun Chip(label: String, primary: Boolean = false, onClick: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val bg = when {
		focused -> Accent
		primary -> Color(0xFF6D28D9)
		else -> Color(0xFF2A2A34)
	}
	Text(
		label,
		color = Color.White,
		fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
		modifier = Modifier
			.scale(if (focused) 1.08f else 1f)
			.background(bg, RoundedCornerShape(8.dp))
			.border(
				width = if (focused) 3.dp else 1.dp,
				color = if (focused) FocusRing else IdleBorder,
				shape = RoundedCornerShape(8.dp),
			)
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(horizontal = 14.dp, vertical = 10.dp),
	)
}

@Composable
private fun FocusRow(label: String, onClick: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Text(
		label,
		color = Color.White,
		fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
		modifier = Modifier
			.fillMaxWidth()
			.scale(if (focused) 1.02f else 1f)
			.background(if (focused) Color(0xFF3B2A5C) else CardBg, RoundedCornerShape(10.dp))
			.border(if (focused) 3.dp else 1.dp, if (focused) FocusRing else IdleBorder, RoundedCornerShape(10.dp))
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.focusable(interactionSource = interaction)
			.padding(horizontal = 16.dp, vertical = 14.dp),
	)
}

@Composable
private fun SelectChip(
	label: String,
	value: String,
	options: List<String>,
	onChange: (String) -> Unit,
) {
	var expanded by remember { mutableStateOf(false) }
	Box {
		Chip("$label: $value ▾") { expanded = true }
		Popover(
			expanded = expanded,
			onDismissRequest = { expanded = false },
			alignment = Alignment.BottomStart,
			offset = DpOffset(0.dp, 8.dp),
			backgroundColor = CardBg,
			shape = RoundedCornerShape(10.dp),
		) {
			Column(
				Modifier
					.widthIn(min = 180.dp, max = 320.dp)
					.heightIn(max = 360.dp)
					.padding(8.dp),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				Text(
					label,
					color = Muted,
					fontSize = 12.sp,
					fontWeight = FontWeight.Bold,
					modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
				)
				options.forEach { option ->
					val selected = option == value
					val interaction = remember { MutableInteractionSource() }
					val focused by interaction.collectIsFocusedAsState()
					Text(
						option,
						color = Color.White,
						fontWeight = when {
							focused || selected -> FontWeight.Bold
							else -> FontWeight.SemiBold
						},
						modifier = Modifier
							.fillMaxWidth()
							.background(
								when {
									focused -> Accent
									selected -> Color(0xFF3B2A5C)
									else -> Color.Transparent
								},
								RoundedCornerShape(8.dp),
							)
							.border(
								width = if (focused) 2.dp else 0.dp,
								color = if (focused) FocusRing else Color.Transparent,
								shape = RoundedCornerShape(8.dp),
							)
							.clickable(
								interactionSource = interaction,
								indication = null,
								onClick = {
									onChange(option)
									expanded = false
								},
							)
							.focusable(interactionSource = interaction)
							.padding(horizontal = 14.dp, vertical = 12.dp),
					)
				}
			}
		}
	}
}

private fun formatSize(bytes: Long): String {
	if (bytes <= 0) return ""
	val gb = bytes / (1024.0 * 1024.0 * 1024.0)
	return if (gb >= 1) "%.1f GB".format(gb) else "%.0f MB".format(bytes / (1024.0 * 1024.0))
}
