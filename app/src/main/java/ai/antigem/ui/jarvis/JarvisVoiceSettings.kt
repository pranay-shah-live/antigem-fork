package ai.antigem.ui.jarvis

import ai.antigem.data.jarvis.JarvisPreferences as P
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.antigem.ui.settings.home.DirectoryLinks
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import ai.antigem.data.jarvis.JarvisVoice
import ai.antigem.ui.settings.search.searchableSetting
import kotlinx.coroutines.launch

@Composable
internal fun VoiceOutput(open: (SettingsSection) -> Unit) {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_VOICE, L.jarvis.settings.quietMode, hint = L.jarvis.settings.jarvisShowsItsAnswersOnThe, keywords = "silent mute text only", jarvis = "jarvis_quiet_mode") {
            SettingsSwitch(L.jarvis.settings.quietMode, P.quietMode.state.collectAsState().value, P.quietMode::set, hint = L.jarvis.settings.jarvisShowsItsAnswersOnThe)
        }
    }
    val scope = rememberCoroutineScope()
    val engine by P.ttsEngine.state.collectAsState()
    SettingsCardRow {
        if (engine != "android") {
            val base by P.ttsBaseUrl.state.collectAsState()
            val service = if (engine == "google_cloud") L.jarvis.settings.googleCloud
                else android.net.Uri.parse(base.ifBlank { "https://api.openai.com/v1" }).host ?: L.settings.targets.openAi
            JarvisHint(L.settings.assistants.externalVoice(service))
        }
        JarvisInset {
            TextButton(modifier = Modifier.searchableSetting(SettingsSection.JARVIS_VOICE, L.jarvis.settings.testVoice),
                onClick = { scope.launch { JarvisVoice.speak(L.jarvis.settings.helloImJarvisThisIsHow, wait = false) } }) {
                Text(L.jarvis.settings.testVoice)
            }
            JarvisVoice.lastError.collectAsState().value?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    DirectoryLinks(SettingsSection.JARVIS_ENGINE to Icons.Outlined.SettingsVoice,
        SettingsSection.JARVIS_DELIVERY to Icons.Outlined.Speed, open = open)
}

@Composable
internal fun VoiceEngine() {
    val engine by P.ttsEngine.state.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(true, "settings.targets.voiceEngine", L.settings.targets.voiceEngine) {
        when (it) {
            "common.apiKey" -> engine == "android"
            "common.voice", "jarvis.settings.languageOptionalEGEnUs" -> engine != "android"
            "jarvis.settings.voiceNameEGEnUs", "jarvis.settings.languageCodeEGEnUs" -> engine != "google_cloud"
            "settings.targets.voiceUrl", "jarvis.settings.modelDefaultTts1", "jarvis.settings.voiceDefaultAlloy" -> engine != "openai"
            else -> false
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_ENGINE, L.settings.targets.voiceEngine, jarvis = "jarvis_voice_engine") {
            SettingsChoice(L.settings.targets.voiceEngine, engine,
                listOf("android" to L.jarvis.settings.thisDevice,
                    "google_cloud" to L.jarvis.settings.googleCloud, "openai" to L.settings.targets.openAi), P.ttsEngine::set)
        }
    }
    if (engine == "android") {
        val voice by P.ttsVoice.state.collectAsState()
        val language by P.ttsLanguage.state.collectAsState()
        var voiceInfos by remember { mutableStateOf<List<JarvisVoice.DeviceVoiceInfo>>(emptyList()) }
        LaunchedEffect(Unit) { voiceInfos = runCatching { JarvisVoice.deviceVoiceInfos() }.getOrDefault(emptyList()) }
        val languageGroups = remember(voiceInfos) { voiceInfos.groupBy { it.localeDisplayName }.toSortedMap() }
        val currentVoiceInfo = remember(voice, voiceInfos) { voiceInfos.firstOrNull { it.name == voice } }
        val selectedLanguageName = currentVoiceInfo?.localeDisplayName
            ?: languageGroups.entries.firstOrNull { (_, list) -> list.any { it.localeTag.equals(language, true) } }?.key
            ?: ""
        val languageOptions = remember(languageGroups) {
            listOf("" to L.jarvis.settings.systemDefault) + languageGroups.keys.map { it to it }
        }
        val filteredVoices = remember(selectedLanguageName, languageGroups, voiceInfos) {
            val list = if (selectedLanguageName.isNotBlank()) languageGroups[selectedLanguageName].orEmpty() else voiceInfos
            listOf("" to L.jarvis.settings.systemDefault) + list.map { it.name to it.voiceVariant }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.JARVIS_ENGINE, L.jarvis.settings.languageOptionalEGEnUs, keywords = "tts locale accent") {
                SettingsChoice(L.jarvis.settings.languageOptionalEGEnUs, selectedLanguageName, languageOptions,
                    L.jarvis.settings.systemDefault) { langName ->
                    if (langName.isBlank()) {
                        P.ttsVoice.set("")
                        P.ttsLanguage.set("")
                    } else {
                        val first = languageGroups[langName]?.firstOrNull()
                        P.ttsLanguage.set(first?.localeTag.orEmpty())
                        if (voiceInfos.none { it.name == voice && it.localeDisplayName == langName }) {
                            P.ttsVoice.set(first?.name.orEmpty())
                        }
                    }
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.JARVIS_ENGINE, L.common.voice) {
                SettingsChoice(L.common.voice, voice, filteredVoices,
                    L.jarvis.settings.systemDefault, P.ttsVoice::set)
            }
        }
    } else {
        JarvisNote(L.jarvis.settings.ifTheOnlineVoiceFailsJarvis)
        JarvisNote(L.settings.assistants.voiceCredentials)
        SettingsCardRow {
            SearchableSetting(SettingsSection.JARVIS_ENGINE, L.common.apiKey, keywords = "tts google cloud openai token") {
                JarvisInset {
                    SettingsField(L.common.apiKey, P.ttsApiKey.state.collectAsState().value, Modifier.fillMaxWidth(),
                        secret = true, changed = P.ttsApiKey::set)
                }
            }
        }
        if (engine == "google_cloud") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.JARVIS_ENGINE, L.jarvis.settings.voiceNameEGEnUs, keywords = "tts google cloud neural") {
                    JarvisInset {
                        SettingsField(L.jarvis.settings.voiceNameEGEnUs, P.ttsVoice.state.collectAsState().value, Modifier.fillMaxWidth(),
                            secret = false, changed = P.ttsVoice::set)
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.JARVIS_ENGINE, L.jarvis.settings.languageCodeEGEnUs, keywords = "tts locale accent") {
                    JarvisInset {
                        SettingsField(L.jarvis.settings.languageCodeEGEnUs, P.ttsLanguage.state.collectAsState().value, Modifier.fillMaxWidth(),
                            secret = false, changed = P.ttsLanguage::set)
                    }
                }
            }
        } else {
            SettingsCardRow {
                SearchableSetting(SettingsSection.JARVIS_ENGINE, L.settings.targets.voiceUrl) {
                    JarvisInset {
                        SettingsField(L.settings.targets.voiceUrl, P.ttsBaseUrl.state.collectAsState().value, Modifier.fillMaxWidth(),
                            secret = false, changed = P.ttsBaseUrl::set)
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.JARVIS_ENGINE, L.jarvis.settings.modelDefaultTts1, keywords = "tts openai") {
                    JarvisInset {
                        SettingsField(L.jarvis.settings.modelDefaultTts1, P.ttsModel.state.collectAsState().value, Modifier.fillMaxWidth(),
                            secret = false, changed = P.ttsModel::set)
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.JARVIS_ENGINE, L.jarvis.settings.voiceDefaultAlloy, keywords = "tts openai") {
                    JarvisInset {
                        SettingsField(L.jarvis.settings.voiceDefaultAlloy, P.ttsVoice.state.collectAsState().value, Modifier.fillMaxWidth(),
                            secret = false, changed = P.ttsVoice::set)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Delivery() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_DELIVERY, L.common.speed, keywords = "voice rate talking fast slow", jarvis = "jarvis_voice_speed") {
            JarvisInset {
                SettingsSlider(L.common.speed, P.ttsRate.state.collectAsState().value.toFloat(), 0.5f..2f, 0,
                    format = { L.settings.assistants.speedValue("%.1f".format(it)) }, adjustment = .1f, onChange = { P.ttsRate.set(it) })
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_DELIVERY, L.jarvis.settings.pitch, keywords = "voice tone high low", jarvis = "jarvis_voice_pitch") {
            JarvisInset {
                SettingsSlider(L.jarvis.settings.pitch, P.ttsPitch.state.collectAsState().value.toFloat(), 0.5f..2f, 0,
                    format = { "%.1f".format(it) }, adjustment = .1f, onChange = { P.ttsPitch.set(it) })
            }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_DELIVERY, L.jarvis.settings.speakProgressUpdates, hint = L.jarvis.settings.jarvisSaysAShortLineWhile, keywords = "status announce long work", jarvis = "jarvis_speak_progress") {
            SettingsSwitch(L.jarvis.settings.speakProgressUpdates, P.speakProgress.state.collectAsState().value, P.speakProgress::set, hint = L.jarvis.settings.jarvisSaysAShortLineWhile)
        }
    }
}
