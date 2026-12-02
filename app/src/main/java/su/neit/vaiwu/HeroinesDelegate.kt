package su.neit.vaiwu

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Manages downloadable heroine/outfit pack catalog state, preview prefetching,
 * installation, activation, deletion, and pack dialogue/voice lookup.
 */
internal class HeroinesDelegate(
    private val scope: CoroutineScope,
    private val cacheDir: File,
    private val heroineStore: HeroineStore,
    private val heroineClient: HeroineClient,
    private val secretStore: SecretStore,
    private val text: (Int, Array<out Any>) -> String,
    private val postSystemMessage: (String) -> Unit,
    private val postSpeech: (String) -> Unit,
    private val playSfx: (Int?) -> Unit,
) {
    private var catalogEtag: String? = null

    private val _state = MutableStateFlow(
        heroineStore.listInstalled().let { initialInstalled ->
            HeroinesUiState(
                hasAccessKey = secretStore.hasApiKey(),
                installed = initialInstalled,
                previewPaths = collectLocalPreviewPaths(emptyList(), initialInstalled),
                activeHeroineId = heroineStore.getActiveHeroineId(),
            )
        },
    )
    val state: StateFlow<HeroinesUiState> = _state.asStateFlow()

    fun prepareOpen() {
        val installed = heroineStore.listInstalled()
        val catalog = _state.value.catalog
        _state.value = _state.value.copy(
            hasAccessKey = secretStore.hasApiKey(),
            installed = installed,
            previewPaths = collectLocalPreviewPaths(catalog, installed),
            activeHeroineId = heroineStore.getActiveHeroineId(),
            errorMessage = null,
        )
        if (secretStore.hasApiKey()) {
            if (catalog.isEmpty()) {
                refreshCatalog()
            } else {
                prefetchCatalogPreviews(secretStore.readApiKey(), catalog)
            }
        }
    }

    fun refreshCatalog() {
        if (_state.value.loading) return
        val key = secretStore.readApiKey()
        if (key.isBlank()) {
            _state.value = _state.value.copy(
                hasAccessKey = false,
                errorMessage = text(R.string.heroines_key_required, emptyArray()),
            )
            return
        }
        _state.value = _state.value.copy(
            loading = true,
            hasAccessKey = true,
            errorMessage = null,
        )
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    heroineClient.fetchCatalog(key, catalogEtag)
                }
            } catch (error: Exception) {
                CatalogFetchResult.Error(error.message ?: text(R.string.heroines_network_error, emptyArray()))
            }
            when (result) {
                is CatalogFetchResult.Updated -> {
                    catalogEtag = result.etag
                    val installed = heroineStore.listInstalled()
                    _state.value = _state.value.copy(
                        loading = false,
                        catalog = result.heroines,
                        installed = installed,
                        previewPaths = collectLocalPreviewPaths(result.heroines, installed),
                        activeHeroineId = heroineStore.getActiveHeroineId(),
                        errorMessage = null,
                    )
                    prefetchCatalogPreviews(key, result.heroines)
                }
                CatalogFetchResult.NotModified -> {
                    val current = _state.value
                    _state.value = current.copy(
                        loading = false,
                        previewPaths = collectLocalPreviewPaths(current.catalog, current.installed),
                        errorMessage = null,
                    )
                    prefetchCatalogPreviews(key, current.catalog)
                }
                is CatalogFetchResult.AuthError -> {
                    _state.value = _state.value.copy(
                        loading = false,
                        errorMessage = text(R.string.heroines_auth_error, arrayOf(result.httpCode)),
                    )
                }
                is CatalogFetchResult.Error -> {
                    _state.value = _state.value.copy(
                        loading = false,
                        errorMessage = result.message,
                    )
                }
            }
        }
    }

    fun download(heroine: RemoteHeroine) {
        if (_state.value.downloadingId != null) return
        val key = secretStore.readApiKey()
        if (key.isBlank()) {
            postSystemMessage(text(R.string.heroines_key_required, emptyArray()))
            return
        }
        _state.value = _state.value.copy(
            downloadingId = heroine.id,
            downloadProgress = null,
            errorMessage = null,
        )
        scope.launch {
            val tmpZip = File(cacheDir, "heroine_${heroine.id}.zip")
            try {
                val installed = withContext(Dispatchers.IO) {
                    val expectedSha = heroineClient.downloadPack(key, heroine, tmpZip) { received, total ->
                        val fraction = if (total > 0L) (received.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                        _state.value = _state.value.copy(downloadProgress = fraction)
                    }
                    heroineStore.installPack(tmpZip, heroine.id, expectedSha)
                }
                clearSpriteBitmapCache()
                val installedList = heroineStore.listInstalled()
                _state.value = _state.value.copy(
                    downloadingId = null,
                    downloadProgress = null,
                    installed = installedList,
                    previewPaths = collectLocalPreviewPaths(_state.value.catalog, installedList),
                    activeHeroineId = heroineStore.getActiveHeroineId(),
                )
                postSystemMessage(text(R.string.heroines_installed_ok, arrayOf(installed.name)))
                playSfx(Sfx.Win)
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    downloadingId = null,
                    downloadProgress = null,
                    errorMessage = error.message ?: text(R.string.heroines_download_failed, emptyArray()),
                )
                postSystemMessage(text(R.string.heroines_download_failed, emptyArray()))
            } finally {
                tmpZip.delete()
            }
        }
    }

    fun activate(heroineId: String?) {
        heroineStore.setActiveHeroineId(heroineId)
        clearSpriteBitmapCache()
        val active = heroineStore.getActiveHeroineId()
        _state.value = _state.value.copy(activeHeroineId = active)
        postSystemMessage(
            if (active == null) {
                text(R.string.heroines_switched_builtin, emptyArray())
            } else {
                val name = _state.value.installed.firstOrNull { it.id == active }?.name ?: active
                text(R.string.heroines_switched_custom, arrayOf(name))
            },
        )
        if (active != null) {
            heroineStore.loadDialogues(active)
                ?.phrases
                ?.get(phraseContextKey(PhraseContext.Greeting))
                ?.takeIf { it.isNotEmpty() }
                ?.random()
                ?.let(postSpeech)
        }
        playSfx(Sfx.Tap)
    }

    fun delete(heroineId: String) {
        heroineStore.deleteHeroine(heroineId)
        clearSpriteBitmapCache()
        _state.value = _state.value.copy(
            installed = heroineStore.listInstalled(),
            activeHeroineId = heroineStore.getActiveHeroineId(),
        )
        postSystemMessage(text(R.string.heroines_deleted, emptyArray()))
        playSfx(Sfx.Tap)
    }

    fun clearActiveIfMismatched(characterId: Int) {
        val activeId = heroineStore.getActiveHeroineId() ?: return
        val activePack = heroineStore.listInstalled().firstOrNull { it.id == activeId }
        val mismatchedOutfit = activePack == null ||
            (activePack.targetCharacterId != null && activePack.targetCharacterId != characterId)
        if (mismatchedOutfit) {
            clearActive()
        }
    }

    fun clearActive() {
        heroineStore.setActiveHeroineId(null)
        clearSpriteBitmapCache()
        _state.value = _state.value.copy(activeHeroineId = null)
    }

    fun onApiKeyChanged(hasKey: Boolean, clearEtag: Boolean = false) {
        if (clearEtag) catalogEtag = null
        _state.value = _state.value.copy(hasAccessKey = hasKey)
    }

    fun activePackDialogues(): HeroineDialogues? {
        val activeId = _state.value.activeHeroineId ?: heroineStore.getActiveHeroineId() ?: return null
        return heroineStore.loadDialogues(activeId)
    }

    fun activeVoiceFile(text: String): File? {
        val activeId = _state.value.activeHeroineId ?: heroineStore.getActiveHeroineId() ?: return null
        return heroineStore.voiceFile(activeId, text)
    }

    fun activeVoiceSlug(characterId: Int?): String? {
        val activeId = _state.value.activeHeroineId ?: heroineStore.getActiveHeroineId()
        if (!activeId.isNullOrBlank()) {
            val pack = _state.value.installed.firstOrNull { it.id == activeId }
            val targetId = pack?.targetCharacterId
            if (targetId != null) {
                return characterIds.getOrNull(targetId)
            }
            return activeId
        }
        return characterId?.let { characterIds.getOrNull(it) }
    }

    private fun collectLocalPreviewPaths(
        catalog: List<RemoteHeroine>,
        installed: List<InstalledHeroine>,
    ): Map<String, String> {
        val ids = buildSet {
            catalog.forEach { add(it.id) }
            installed.forEach { add(it.id) }
        }
        return buildMap {
            for (id in ids) {
                val installedPreview = heroineStore.installedPreviewFile(id)
                if (installedPreview != null) {
                    put(id, installedPreview.absolutePath)
                    continue
                }
                val cached = heroineStore.cachedPreviewFile(id)
                if (cached.isFile && cached.length() > 0L) {
                    put(id, cached.absolutePath)
                }
            }
        }
    }

    private fun prefetchCatalogPreviews(apiKey: String, catalog: List<RemoteHeroine>) {
        if (apiKey.isBlank() || catalog.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val updated = mutableMapOf<String, String>()
            for (heroine in catalog) {
                if (heroine.previewUrl.isNullOrBlank()) continue
                if (heroineStore.installedPreviewFile(heroine.id) != null) continue
                val dest = heroineStore.cachedPreviewFile(heroine.id)
                if (dest.isFile && dest.length() > 0L) {
                    updated[heroine.id] = dest.absolutePath
                    continue
                }
                if (heroineClient.downloadPreview(apiKey, heroine, dest)) {
                    updated[heroine.id] = dest.absolutePath
                }
            }
            if (updated.isNotEmpty()) {
                val merged = _state.value.previewPaths + updated
                _state.value = _state.value.copy(previewPaths = merged)
            }
        }
    }
}
