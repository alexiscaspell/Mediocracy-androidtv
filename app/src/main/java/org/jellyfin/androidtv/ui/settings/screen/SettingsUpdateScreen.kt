package org.jellyfin.androidtv.ui.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.integration.mediocracy.AppUpdateInfo
import org.jellyfin.androidtv.integration.mediocracy.AppUpdater
import org.jellyfin.androidtv.integration.mediocracy.AppVersions
import org.jellyfin.androidtv.ui.base.Icon
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.base.list.ListButton
import org.jellyfin.androidtv.ui.base.list.ListSection
import org.jellyfin.androidtv.ui.navigation.focus.focusKey
import org.jellyfin.androidtv.ui.settings.composable.SettingsColumn
import org.koin.compose.koinInject

private sealed class UpdateUiState {
	data object Checking : UpdateUiState()
	data class Ready(val info: AppUpdateInfo, val newer: Boolean) : UpdateUiState()
	data class Downloading(val info: AppUpdateInfo, val copied: Long, val total: Long) : UpdateUiState()
	data class Failed(val message: String) : UpdateUiState()
}

@Composable
fun SettingsUpdateScreen() {
	val context = LocalContext.current
	val updater = koinInject<AppUpdater>()
	val scope = rememberCoroutineScope()
	var state by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Checking) }
	var actionsEnabled by remember { mutableStateOf(false) }
	val current = remember { updater.currentVersion() }

	fun check() {
		state = UpdateUiState.Checking
		scope.launch {
			updater.checkLatest()
				.onSuccess { info ->
					state = UpdateUiState.Ready(info, AppVersions.isNewer(current, info.version.ifBlank { info.tag }))
				}
				.onFailure { error ->
					state = UpdateUiState.Failed(error.message ?: "Update check failed")
				}
		}
	}

	LaunchedEffect(Unit) {
		check()
		kotlinx.coroutines.delay(500)
		actionsEnabled = true
	}

	SettingsColumn {
		item {
			ListSection(
				overlineContent = { Text(stringResource(R.string.settings).uppercase()) },
				headingContent = { Text(stringResource(R.string.pref_update_app)) },
				captionContent = { Text(stringResource(R.string.pref_update_app_description)) },
			)
		}

		item {
			ListButton(
				leadingContent = { Icon(painterResource(R.drawable.ic_jellyfin), contentDescription = null) },
				headingContent = { Text(stringResource(R.string.pref_update_current)) },
				captionContent = { Text(current) },
				onClick = {},
				modifier = Modifier.focusKey("update_current"),
			)
		}

		when (val ui = state) {
			UpdateUiState.Checking -> item {
				ListButton(
					leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
					headingContent = { Text(stringResource(R.string.pref_update_checking)) },
					captionContent = { Text(stringResource(R.string.pref_update_checking_github)) },
					onClick = {},
					modifier = Modifier.focusKey("update_checking"),
				)
			}

			is UpdateUiState.Failed -> {
				item {
					ListButton(
						leadingContent = { Icon(painterResource(R.drawable.ic_error), contentDescription = null) },
						headingContent = { Text(stringResource(R.string.pref_update_failed)) },
						captionContent = { Text(ui.message) },
						onClick = { check() },
						modifier = Modifier.focusKey("update_failed"),
					)
				}
				item {
					ListButton(
						leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
						headingContent = { Text(stringResource(R.string.pref_update_check)) },
						onClick = { check() },
						modifier = Modifier.focusKey("update_retry"),
					)
				}
			}

			is UpdateUiState.Ready -> {
				item {
					ListButton(
						leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
						headingContent = { Text(stringResource(R.string.pref_update_latest)) },
						captionContent = {
							Text(
								buildString {
									append(ui.info.tag.ifBlank { ui.info.version })
									if (ui.info.assetName.isNotBlank()) {
										append(" · ")
										append(ui.info.assetName)
									}
								}
							)
						},
						onClick = { check() },
						modifier = Modifier.focusKey("update_latest"),
					)
				}
				item {
					val heading = if (ui.newer) {
						stringResource(R.string.pref_update_download)
					} else {
						stringResource(R.string.pref_update_current_latest)
					}
					val caption = if (ui.newer) {
						stringResource(R.string.pref_update_download_description, ui.info.version.ifBlank { ui.info.tag })
					} else {
						stringResource(R.string.pref_update_uptodate_description)
					}
					ListButton(
						leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
						headingContent = { Text(heading) },
						captionContent = { Text(caption) },
						onClick = {
							if (!actionsEnabled) return@ListButton
							if (!ui.newer) {
								check()
								return@ListButton
							}
							if (!updater.canInstall(context)) {
								updater.openInstallPermission(context)
								state = UpdateUiState.Failed(context.getString(R.string.pref_update_allow_installs))
								return@ListButton
							}
							state = UpdateUiState.Downloading(ui.info, 0, ui.info.assetSize)
							scope.launch {
								updater.download(context, ui.info) { copied, total ->
									state = UpdateUiState.Downloading(ui.info, copied, total)
								}.onSuccess { apk ->
									state = UpdateUiState.Ready(ui.info, true)
									updater.install(context, apk)
								}.onFailure { error ->
									state = UpdateUiState.Failed(error.message ?: "Download failed")
								}
							}
						},
						modifier = Modifier.focusKey("update_action"),
					)
				}
			}

			is UpdateUiState.Downloading -> item {
				val percent = if (ui.total > 0) ((ui.copied * 100) / ui.total).toInt().coerceIn(0, 100) else 0
				ListButton(
					leadingContent = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
					headingContent = { Text(stringResource(R.string.pref_update_downloading)) },
					captionContent = {
						Text(
							if (ui.total > 0) stringResource(R.string.pref_update_download_progress, percent)
							else stringResource(R.string.pref_update_downloading)
						)
					},
					onClick = {},
					modifier = Modifier.focusKey("update_downloading"),
				)
			}
		}
	}
}
