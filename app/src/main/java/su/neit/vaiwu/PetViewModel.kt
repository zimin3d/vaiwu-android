package su.neit.vaiwu

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import su.neit.vaiwu.combat.CombatAction
import su.neit.vaiwu.combat.CombatActionException
import su.neit.vaiwu.combat.CombatEvent
import su.neit.vaiwu.combat.CombatState
import su.neit.vaiwu.combat.CombatWinner
import su.neit.vaiwu.combat.EncounterBuilder
import su.neit.vaiwu.combat.TacticalBattleSession
import su.neit.vaiwu.combat.TacticalCombat
import su.neit.vaiwu.homestead.FloorStyle
import su.neit.vaiwu.homestead.FurnitureKind
import su.neit.vaiwu.homestead.HomesteadEngine
import su.neit.vaiwu.homestead.HomesteadEvent
import su.neit.vaiwu.homestead.HomesteadSaveState
import su.neit.vaiwu.homestead.HomesteadStore
import su.neit.vaiwu.homestead.WallStyle
import su.neit.vaiwu.party.PartyArmoryState
import su.neit.vaiwu.party.PartyArmoryStore
import su.neit.vaiwu.party.PartyBattleCatalog
import su.neit.vaiwu.party.PartyBattleEngine
import su.neit.vaiwu.party.PartyBattleResult
import su.neit.vaiwu.party.PartySoundEvent
import su.neit.vaiwu.party.PartyStageKind
import su.neit.vaiwu.party.PartyWeaponCatalog
import su.neit.vaiwu.survival.SurvivalEngine
import su.neit.vaiwu.survival.SurvivalMapKind
import su.neit.vaiwu.survival.SurvivalMode
import su.neit.vaiwu.survival.SurvivalMusicPlayer
import su.neit.vaiwu.survival.SurvivalResult
import su.neit.vaiwu.survival.SurvivalSoundEvent
import java.io.File

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object NoUpdate : UpdateUiState
    data class Available(val release: ReleaseInfo) : UpdateUiState
    data class Downloading(
        val release: ReleaseInfo,
        val receivedBytes: Long = 0L,
        val totalBytes: Long = 0L,
    ) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

/** One system message shown through the snackbar. */
data class SystemMessage(val id: Long, val text: String)

/** One phrase of the pet shown in the speech bubble. */
data class PetSpeech(val id: Long, val text: String)

/**
 * Main application ViewModel owning the native [NativePet] handle, periodic
 * simulation/mini-game tickers, atomic save persistence, tactical combat
 * sessions, assistant chat/reminders, and in-app updates.
 */
class PetViewModel(application: Application) : AndroidViewModel(application) {
    private val pet = NativePet()
    private val saveStore = PetSaveStore(File(application.filesDir, "pet.save"))
    private val settingsStore = application.getSharedPreferences("settings", 0)
    private val progressStore = ProgressStore(settingsStore)
    private var storedProgress = progressStore.load()
    private val homesteadStore = HomesteadStore(settingsStore)
    private var homesteadEngineInstance: HomesteadEngine = HomesteadEngine(homesteadStore.load())
    private val partyArmoryStore = PartyArmoryStore(settingsStore)
    private val secretStore = SecretStore(settingsStore)
    private val soundPlayer = SoundPlayer(application.cacheDir)
    private val survivalMusicPlayer = SurvivalMusicPlayer(application.cacheDir)
    private val voiceLinePlayer = VoiceLinePlayer(application)
    private var inForeground = true
    private var backgroundedAt = 0L
    private var backgroundSave: String? = null

    private val _snapshot = MutableStateFlow<PetSnapshot?>(null)
    val snapshot: StateFlow<PetSnapshot?> = _snapshot.asStateFlow()

    private val _systemMessage = MutableStateFlow<SystemMessage?>(null)
    val systemMessage: StateFlow<SystemMessage?> = _systemMessage.asStateFlow()

    private val _speech = MutableStateFlow<PetSpeech?>(null)
    val speech: StateFlow<PetSpeech?> = _speech.asStateFlow()

    private val updateDelegate = UpdateDelegate(
        scope = viewModelScope,
        updater = GitHubUpdateManager(application),
        text = { id -> text(id) },
        postSystemMessage = ::postSystemMessage,
    )
    val updateState: StateFlow<UpdateUiState> = updateDelegate.state

    private val _screen = MutableStateFlow(AppScreen.Home)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _shopCategory = MutableStateFlow(0)
    val shopCategory: StateFlow<Int> = _shopCategory.asStateFlow()

    private val _progressState = MutableStateFlow(
        ProgressUiState(
            stats = storedProgress.stats,
            achievements = AchievementCatalog.evaluate(storedProgress.stats, storedProgress.claimedIds),
        ),
    )
    val progressState: StateFlow<ProgressUiState> = _progressState.asStateFlow()

    private val history = mutableListOf<AppScreen>()
    private var messageCounter = 0L

    private val heroinesDelegate = HeroinesDelegate(
        scope = viewModelScope,
        cacheDir = application.cacheDir,
        heroineStore = HeroineStore(application),
        heroineClient = HeroineClient(),
        secretStore = secretStore,
        text = { id, args -> text(id, *args) },
        postSystemMessage = ::postSystemMessage,
        postSpeech = ::postSpeech,
        playSfx = ::playSfx,
    )
    val heroinesState: StateFlow<HeroinesUiState> = heroinesDelegate.state

    private val assistantDelegate = AssistantDelegate(
        scope = viewModelScope,
        pet = pet,
        assistantClient = AssistantClient(application),
        reminders = ReminderScheduler(application),
        settingsStore = settingsStore,
        secretStore = secretStore,
        nextMessageId = { messageCounter++ },
        currentSnapshot = { _snapshot.value },
        activeSystemPrompt = { heroinesDelegate.activePackDialogues()?.systemPrompt },
        phraseFor = ::phraseFor,
        text = { id, args -> text(id, *args) },
        postSystemMessage = ::postSystemMessage,
        playSfx = ::playSfx,
        onApiKeyChanged = heroinesDelegate::onApiKeyChanged,
    )
    val chatMessages: StateFlow<List<ChatMessage>> = assistantDelegate.chatMessages
    val chatBusy: StateFlow<Boolean> = assistantDelegate.chatBusy
    val assistantSettings: StateFlow<AssistantSettings> = assistantDelegate.settings

    fun consumeSystemMessage() {
        _systemMessage.value = null
    }

    fun dismissSpeech() {
        _speech.value = null
        voiceLinePlayer.stop()
    }

    private fun postSystemMessage(text: String) {
        _systemMessage.value = SystemMessage(messageCounter++, text)
    }

    private fun postSpeech(text: String) {
        _speech.value = PetSpeech(messageCounter++, text)
        playVoiceLine(text)
    }

    private fun playVoiceLine(text: String) {
        if (!_soundEnabled.value || text.isBlank()) return
        val charId = _snapshot.value?.characterId ?: return
        val packFile = heroinesDelegate.activeVoiceFile(text)
        voiceLinePlayer.play(charId, text, packFile)
    }

    private fun text(id: Int, vararg formatArgs: Any): String =
        getApplication<Application>().getString(id, *formatArgs)

    private val _shopItems = MutableStateFlow<List<ShopItemSnapshot>>(emptyList())
    val shopItems: StateFlow<List<ShopItemSnapshot>> = _shopItems.asStateFlow()

    private val _feedMenuOpen = MutableStateFlow(false)
    val feedMenuOpen: StateFlow<Boolean> = _feedMenuOpen.asStateFlow()

    private val _inventory = MutableStateFlow<InventorySnapshot?>(null)
    val inventory: StateFlow<InventorySnapshot?> = _inventory.asStateFlow()

    private val _rpsResult = MutableStateFlow<RpsResult?>(null)
    val rpsResult: StateFlow<RpsResult?> = _rpsResult.asStateFlow()

    private val miniGameEngine = MiniGameEngine()
    private val _miniGame = MutableStateFlow<MiniGameState?>(null)
    val miniGame: StateFlow<MiniGameState?> = _miniGame.asStateFlow()

    private val _battle = MutableStateFlow<BattleSnapshot?>(null)
    val battle: StateFlow<BattleSnapshot?> = _battle.asStateFlow()

    private val _tacticalBattle = MutableStateFlow<TacticalBattleSession?>(null)
    val tacticalBattle: StateFlow<TacticalBattleSession?> = _tacticalBattle.asStateFlow()

    private val _survivalEngine = MutableStateFlow<SurvivalEngine?>(null)
    val survivalEngine: StateFlow<SurvivalEngine?> = _survivalEngine.asStateFlow()

    private val _survivalSettled = MutableStateFlow(false)
    val survivalSettled: StateFlow<Boolean> = _survivalSettled.asStateFlow()

    private val _selectedSurvivalMode = MutableStateFlow(SurvivalMode.Classic)
    val selectedSurvivalMode: StateFlow<SurvivalMode> = _selectedSurvivalMode.asStateFlow()

    private val _selectedSurvivalMap = MutableStateFlow(SurvivalMapKind.StoneRuins)
    val selectedSurvivalMap: StateFlow<SurvivalMapKind> = _selectedSurvivalMap.asStateFlow()

    private val _partyEngine = MutableStateFlow<PartyBattleEngine?>(null)
    val partyEngine: StateFlow<PartyBattleEngine?> = _partyEngine.asStateFlow()

    private val _partySettled = MutableStateFlow(false)
    val partySettled: StateFlow<Boolean> = _partySettled.asStateFlow()

    private val _selectedPartyStage = MutableStateFlow(PartyStageKind.RuinsExpedition)
    val selectedPartyStage: StateFlow<PartyStageKind> = _selectedPartyStage.asStateFlow()

    private val _selectedPartyIds = MutableStateFlow<List<Int>>(PartyBattleCatalog.defaultPartyIds(0))
    val selectedPartyIds: StateFlow<List<Int>> = _selectedPartyIds.asStateFlow()

    private val _partyArmory = MutableStateFlow(partyArmoryStore.load())
    val partyArmory: StateFlow<PartyArmoryState> = _partyArmory.asStateFlow()

    private val _coachEnabled = MutableStateFlow(settingsStore.getBoolean(CoachPreference, true))
    val coachEnabled: StateFlow<Boolean> = _coachEnabled.asStateFlow()

    private val _battleFastMode = MutableStateFlow(settingsStore.getBoolean(FastModePreference, false))
    val battleFastMode: StateFlow<Boolean> = _battleFastMode.asStateFlow()

    private val _soundEnabled = MutableStateFlow(settingsStore.getBoolean(SoundPreference, true))
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _hour = MutableStateFlow(currentHour())
    val hour: StateFlow<Int> = _hour.asStateFlow()

    init {
        soundPlayer.enabled = _soundEnabled.value
        survivalMusicPlayer.setEnabled(_soundEnabled.value)
        loadSavedPet()
        viewModelScope.launch {
            while (isActive) {
                delay(PetTickIntervalMs)
                if (!inForeground || _snapshot.value == null) continue
                val now = System.currentTimeMillis()
                _hour.value = currentHour()
                pet.tick(now)
                refreshPet()
                if (now - saveStore.lastSaveAt >= SaveIntervalMs) {
                    savePet()
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(MiniGameTickIntervalMs)
                val current = _miniGame.value ?: continue
                if (!inForeground || current.finished) continue
                val next = miniGameEngine.tick(current, MiniGameTickIntervalMs.toInt())
                _miniGame.value = next
                settleMiniGame(current, next)
            }
        }
    }

    /** Resumes simulation when the activity enters the foreground, applying capped offline decay. */
    fun onForeground() {
        _hour.value = currentHour()
        if (inForeground) return
        inForeground = true
        val core = backgroundSave
        val startedAt = backgroundedAt
        backgroundSave = null
        backgroundedAt = 0L
        val current = _snapshot.value
        if (core == null || current == null || startedAt <= 0L) return

        val now = System.currentTimeMillis()
        val effectiveStart = OfflineDecay.effectiveSaveTime(startedAt, now, current.hunger)
        if (pet.load(core, effectiveStart)) {
            pet.tick(now)
            refreshPet()
            // Loading resets the in-progress round, so the RPS screen would
            // otherwise accept a choice that the native side rejects.
            if (_screen.value == AppScreen.Rps || _screen.value == AppScreen.MiniGame ||
                _screen.value == AppScreen.Battle || _screen.value == AppScreen.Survival ||
                _screen.value == AppScreen.PartyBattle
            ) {
                _screen.value = AppScreen.Home
            }
            _rpsResult.value = null
            _miniGame.value = null
            _battle.value = null
            _tacticalBattle.value = null
            _survivalEngine.value = null
            _survivalSettled.value = false
            _partyEngine.value = null
            _partySettled.value = false
        }
    }

    /** Snapshots and saves the pet when the activity leaves the foreground. */
    fun onBackground() {
        if (!inForeground) return
        inForeground = false
        survivalMusicPlayer.stop()
        backgroundedAt = System.currentTimeMillis()
        backgroundSave = if (_snapshot.value != null) pet.save() else null
        if (backgroundSave != null) {
            savePet()
        }
    }

    /** Creates a new pet for [characterId] with sanitized [name] (up to [MaxPetNameLength] chars). */
    fun createPet(characterId: Int, name: String = "") {
        heroinesDelegate.clearActiveIfMismatched(characterId)
        val profile = pet.characterProfile(characterId)
        val safeName = name.filter { it != '\n' && it != '\r' }.take(MaxPetNameLength).trim()
        val petName = safeName.ifBlank { profile?.name.orEmpty() }
        pet.startNew(characterId, petName, System.currentTimeMillis())
        refreshPet()
        refreshEconomy()
        postSpeech(phraseFor(PhraseContext.Greeting) ?: text(R.string.pet_greeting))
        playSfx(Sfx.Win)
        savePet()
    }

    /** Fetches static character traits and starting RPG stats for onboarding cards. */
    fun characterProfile(characterId: Int): CharacterProfile? = pet.characterProfile(characterId)

    /** Clears all in-memory state and deletes the persisted save file so the user returns to onboarding. */
    fun resetPet() {
        backgroundSave = null
        backgroundedAt = 0L
        _snapshot.value = null
        _screen.value = AppScreen.Home
        _shopItems.value = emptyList()
        _inventory.value = null
        _feedMenuOpen.value = false
        _rpsResult.value = null
        _miniGame.value = null
        _battle.value = null
        _tacticalBattle.value = null
        assistantDelegate.clearChatHistory()
        _speech.value = null
        _systemMessage.value = null
        heroinesDelegate.clearActive()
        homesteadStore.clear()
        homesteadEngineInstance = HomesteadEngine(su.neit.vaiwu.homestead.HomesteadCatalog.defaultSaveState())
        partyArmoryStore.clear()
        _partyArmory.value = PartyArmoryState.defaultState()
        saveStore.deleteAsync()
    }

    fun openTab(tab: AppTab) {
        playSfx(Sfx.Tap)
        leaveRoundIfNeeded()
        history.clear()
        // The Pet tab shows the carried items, so make sure the bag snapshot
        // is fresh even if the shop was never opened in this session.
        if (tab.screen == AppScreen.Pet) {
            refreshEconomy()
        }
        _screen.value = tab.screen
    }

    fun openHome() {
        leaveRoundIfNeeded()
        history.clear()
        _screen.value = AppScreen.Home
    }

    fun openFocus(screen: AppScreen) {
        if (_screen.value == screen) return
        history += _screen.value
        _screen.value = screen
    }

    fun openShop() {
        playSfx(Sfx.Tap)
        refreshEconomy()
        openFocus(AppScreen.Shop)
    }

    /** Opens the feed menu (free rice + paid dishes, like the ESP firmware). */
    fun openFeedMenu() {
        if (_snapshot.value?.lifeState != LifeState.Awake) return
        playSfx(Sfx.Tap)
        refreshEconomy()
        _feedMenuOpen.value = true
    }

    fun closeFeedMenu() {
        _feedMenuOpen.value = false
    }

    fun openSettings() {
        playSfx(Sfx.Tap)
        openFocus(AppScreen.Settings)
    }

    fun openHeroines() {
        playSfx(Sfx.Tap)
        heroinesDelegate.prepareOpen()
        openFocus(AppScreen.Heroines)
    }

    fun refreshHeroinesCatalog() = heroinesDelegate.refreshCatalog()

    fun downloadHeroine(heroine: RemoteHeroine) = heroinesDelegate.download(heroine)

    fun activateHeroine(heroineId: String?) = heroinesDelegate.activate(heroineId)

    private fun phraseFor(context: Int): String? {
        val key = phraseContextKey(context)
        val custom = if (key != null) {
            heroinesDelegate.activePackDialogues()?.phrases?.get(key)?.takeIf { it.isNotEmpty() }?.random()
        } else {
            null
        }
        return custom ?: pet.phrase(context)
    }

    fun deleteHeroine(heroineId: String) = heroinesDelegate.delete(heroineId)

    fun activeVoiceSlug(): String? = heroinesDelegate.activeVoiceSlug(_snapshot.value?.characterId)

    fun synthesizeChatSpeech(text: String, voice: String, destFile: File): Boolean =
        assistantDelegate.synthesizeSpeech(text, voice, destFile)

    fun openHelp() {
        playSfx(Sfx.Tap)
        openFocus(AppScreen.Help)
    }

    fun openProgress() {
        playSfx(Sfx.Tap)
        updateProgressStats { it }
        openFocus(AppScreen.Progress)
    }

    fun homesteadEngine(): HomesteadEngine = homesteadEngineInstance

    fun openHomestead() {
        playSfx(Sfx.Tap)
        openFocus(AppScreen.Homestead)
    }

    fun saveHomesteadState(state: HomesteadSaveState) {
        homesteadStore.save(state)
    }

    fun buyHomesteadFurniture(kind: FurnitureKind): Boolean {
        if (!pet.spendCoins(kind.price)) {
            postSystemMessage(text(R.string.homestead_not_enough_coins))
            playSfx(Sfx.Tap)
            return false
        }
        refreshPet()
        refreshEconomy()
        updateProgressStats { s -> s.copy(coinsSpent = s.coinsSpent + kind.price, itemsBought = s.itemsBought + 1) }
        playSfx(Sfx.Win)
        postSystemMessage(text(R.string.homestead_bought_toast))
        savePet()
        return true
    }

    fun buyHomesteadFloor(style: FloorStyle): Boolean {
        if (style.price > 0 && !pet.spendCoins(style.price)) {
            postSystemMessage(text(R.string.homestead_not_enough_coins))
            playSfx(Sfx.Tap)
            return false
        }
        refreshPet()
        refreshEconomy()
        if (style.price > 0) {
            updateProgressStats { s -> s.copy(coinsSpent = s.coinsSpent + style.price, itemsBought = s.itemsBought + 1) }
        }
        playSfx(Sfx.Win)
        postSystemMessage(text(R.string.homestead_bought_toast))
        savePet()
        return true
    }

    fun buyHomesteadWall(style: WallStyle): Boolean {
        if (style.price > 0 && !pet.spendCoins(style.price)) {
            postSystemMessage(text(R.string.homestead_not_enough_coins))
            playSfx(Sfx.Tap)
            return false
        }
        refreshPet()
        refreshEconomy()
        if (style.price > 0) {
            updateProgressStats { s -> s.copy(coinsSpent = s.coinsSpent + style.price, itemsBought = s.itemsBought + 1) }
        }
        playSfx(Sfx.Win)
        postSystemMessage(text(R.string.homestead_bought_toast))
        savePet()
        return true
    }

    fun handleHomesteadEvent(event: HomesteadEvent) {
        when (event) {
            HomesteadEvent.EnteredYard -> {
                playSfx(Sfx.PlayStart)
                postSystemMessage(text(R.string.homestead_entered_yard))
            }
            HomesteadEvent.EnteredHouse -> {
                playSfx(Sfx.Tap)
                postSystemMessage(text(R.string.homestead_entered_house))
            }
            HomesteadEvent.OpenSleep -> {
                val cur = _snapshot.value
                if (cur?.lifeState == LifeState.Sleeping) {
                    performAction(PetAction.Wake)
                } else {
                    performAction(PetAction.Sleep)
                }
            }
            HomesteadEvent.OpenFeed -> {
                openFeedMenu()
                openHome()
            }
            HomesteadEvent.OpenWardrobe -> {
                openTab(AppTab.Pet)
            }
            HomesteadEvent.OpenInventory -> Unit
            HomesteadEvent.CheckMailbox -> {
                playSfx(Sfx.Talk)
                postSystemMessage(text(R.string.homestead_mailbox_note))
            }
        }
    }

    fun postHomesteadHint(message: String) {
        postSystemMessage(message)
        playSfx(Sfx.Tap)
    }

    fun claimAchievement(achievementId: String) {
        val def = AchievementCatalog.all.firstOrNull { it.id == achievementId } ?: return
        if (achievementId in storedProgress.claimedIds) return
        val current = def.progressOf(storedProgress.stats)
        if (current < def.target) return
        if (!pet.grantBonusCoins(def.rewardCoins)) return
        val nextClaimed = storedProgress.claimedIds + achievementId
        val nextStats = storedProgress.stats.copy(
            coinsEarned = storedProgress.stats.coinsEarned + def.rewardCoins,
        )
        storedProgress = storedProgress.copy(
            stats = nextStats,
            claimedIds = nextClaimed,
            announcedIds = storedProgress.announcedIds + achievementId,
        )
        progressStore.save(storedProgress)
        emitProgressState()
        refreshPet()
        refreshEconomy()
        playSfx(Sfx.Win)
        postSystemMessage(text(R.string.progress_reward_claimed_toast, def.rewardCoins))
        savePet()
    }

    private fun updateProgressStats(transform: (ProfileStats) -> ProfileStats) {
        val updated = transform(storedProgress.stats).withLiveMilestones(_snapshot.value, _inventory.value)
        val evaluated = AchievementCatalog.evaluate(updated, storedProgress.claimedIds)
        val newlyUnlocked = evaluated.filter { it.unlocked && it.definition.id !in storedProgress.announcedIds }
        val nextAnnounced = if (newlyUnlocked.isNotEmpty()) {
            storedProgress.announcedIds + newlyUnlocked.map { it.definition.id }
        } else {
            storedProgress.announcedIds
        }
        if (updated != storedProgress.stats || nextAnnounced != storedProgress.announcedIds) {
            storedProgress = storedProgress.copy(stats = updated, announcedIds = nextAnnounced)
            progressStore.save(storedProgress)
            emitProgressState()
            newlyUnlocked.firstOrNull()?.let { ach ->
                postSystemMessage(text(R.string.progress_unlocked_toast, text(ach.definition.titleRes)))
            }
        }
    }

    private fun emitProgressState() {
        _progressState.value = ProgressUiState(
            stats = storedProgress.stats,
            achievements = AchievementCatalog.evaluate(storedProgress.stats, storedProgress.claimedIds),
        )
    }

    fun goBack() {
        val current = _screen.value
        val target = backTarget(current, history.toList()) ?: return
        leaveRoundIfNeeded()
        if (target.tab != null) {
            history.clear()
        } else {
            val index = history.lastIndexOf(target)
            if (index >= 0) {
                history.subList(index, history.size).clear()
            }
        }
        _screen.value = target
    }

    fun openPet() {
        playSfx(Sfx.Tap)
        openTab(AppTab.Pet)
    }

    fun selectShopCategory(index: Int) {
        _shopCategory.value = index
    }

    private fun leaveRoundIfNeeded() {
        if (_screen.value == AppScreen.Rps || _screen.value == AppScreen.MiniGame) {
            pet.cancelPlay()
        }
        if (_screen.value == AppScreen.Battle) {
            pet.leaveBattle()
            _battle.value = null
            _tacticalBattle.value = null
            savePet()
        }
        if (_screen.value == AppScreen.Survival) {
            if (!_survivalSettled.value) {
                pet.cancelPlay()
            }
            survivalMusicPlayer.stop()
            _survivalEngine.value = null
            _survivalSettled.value = false
            savePet()
        }
        if (_screen.value == AppScreen.PartyBattle) {
            if (_partyEngine.value != null && !_partySettled.value) {
                pet.cancelPlay()
            }
            survivalMusicPlayer.stop()
            _partyEngine.value = null
            _partySettled.value = false
            savePet()
        }
        _rpsResult.value = null
        _miniGame.value = null
    }

    fun startRps() {
        val result = pet.startPlay()
        refreshPet()
        val awake = _snapshot.value?.lifeState == LifeState.Awake
        if (result == ActionResult.Ok && awake) {
            _rpsResult.value = null
            openFocus(AppScreen.Rps)
            postSystemMessage(text(R.string.rps_prompt))
        } else {
            if (result == ActionResult.Ok) {
                pet.cancelPlay()
            }
            postSystemMessage(actionMessage(result))
        }
        playSfx(if (result == ActionResult.Ok && awake) Sfx.PlayStart else Sfx.Tap)
        savePet()
    }

    fun playRps(choice: Int) {
        if (_screen.value != AppScreen.Rps || _rpsResult.value != null) return
        val result = pet.playRps(choice)
        if (result == null) {
            openHome()
            postSystemMessage(text(R.string.rps_unavailable))
            return
        }
        _rpsResult.value = result
        refreshPet()
        refreshEconomy()
        updateProgressStats { s ->
            when (result.outcome) {
                RpsOutcome.Win -> {
                    val streak = s.rpsCurrentStreak + 1
                    s.copy(
                        miniGamesWon = s.miniGamesWon + 1,
                        coinsEarned = s.coinsEarned + result.reward.coerceAtLeast(0),
                        rpsCurrentStreak = streak,
                        rpsBestStreak = maxOf(s.rpsBestStreak, streak),
                    )
                }
                RpsOutcome.Loss -> s.copy(rpsCurrentStreak = 0)
                else -> s
            }
        }
        postSystemMessage(
            if (result.outcome == RpsOutcome.Win) {
                quantity(R.plurals.rps_win, result.reward, result.reward)
            } else {
                text(if (result.outcome == RpsOutcome.Draw) R.string.rps_draw else R.string.rps_lose)
            },
        )
        playSfx(sfxForOutcome(result.outcome))
        savePet()
    }

    /** Starts a new mini-game round of [kind] after paying the upfront energy cost. */
    fun startMiniGame(kind: MiniGameKind, melodyLength: Int = MELODY_DEFAULT_LENGTH) {
        val result = pet.startPlay()
        refreshPet()
        if (result != ActionResult.Ok || _snapshot.value?.lifeState != LifeState.Awake) {
            pet.cancelPlay()
            postSystemMessage(
                if (_snapshot.value?.lifeState == LifeState.Sleeping) {
                    text(R.string.not_enough_energy)
                } else {
                    actionMessage(result)
                },
            )
            playSfx(Sfx.Tap)
            savePet()
            return
        }
        _miniGame.value = miniGameEngine.start(kind, melodyLength)
        openFocus(AppScreen.MiniGame)
        postSystemMessage(text(R.string.minigame_started))
        playSfx(Sfx.PlayStart)
        savePet()
    }

    fun chooseMiniGame(choice: Int) {
        val current = _miniGame.value ?: return
        val next = miniGameEngine.choose(current, choice)
        _miniGame.value = next
        if (current.kind == MiniGameKind.Hearts) playSfx(Sfx.Tap)
        settleMiniGame(current, next)
    }

    private fun settleMiniGame(previous: MiniGameState, current: MiniGameState) {
        if (previous.finished || !current.finished) return
        if (!pet.finishGame(current.outcome, current.reward)) {
            postSystemMessage(text(R.string.round_finished))
            return
        }
        refreshPet()
        refreshEconomy()
        if (current.outcome > 0) {
            updateProgressStats { s ->
                s.copy(
                    miniGamesWon = s.miniGamesWon + 1,
                    coinsEarned = s.coinsEarned + current.reward.coerceAtLeast(0),
                )
            }
        }
        postSystemMessage(
            when {
                current.outcome > 0 -> quantity(R.plurals.rps_win, current.reward, current.reward)
                current.outcome < 0 -> text(R.string.rps_lose)
                else -> text(R.string.rps_draw)
            },
        )
        playSfx(sfxForOutcome(current.outcome))
        savePet()
    }

    /** Launches a new tactical Adventure (`dungeon = false`) or multi-room Dungeon (`dungeon = true`). */
    fun startBattle(dungeon: Boolean) {
        val result = pet.startPlay()
        refreshPet()
        val currentPet = _snapshot.value
        if (result != ActionResult.Ok || currentPet == null || currentPet.lifeState != LifeState.Awake) {
            if (result == ActionResult.Ok) {
                pet.cancelPlay()
            }
            postSystemMessage(
                if (currentPet?.lifeState == LifeState.Sleeping) {
                    text(R.string.not_enough_energy_adventure)
                } else {
                    actionMessage(result)
                },
            )
            playSfx(Sfx.Tap)
        } else {
            val inv = pet.inventory()
            _inventory.value = inv
            val hero = EncounterBuilder.heroBuildFromSnapshots(currentPet, inv)
            _tacticalBattle.value = EncounterBuilder.startSession(
                hero = hero,
                dungeon = dungeon,
                seed = System.nanoTime(),
            )
            _battle.value = null
            openFocus(AppScreen.Battle)
            postSystemMessage(
                text(if (dungeon) R.string.battle_started_dungeon else R.string.battle_started_adventure),
            )
            playSfx(Sfx.Encounter)
        }
        savePet()
    }

    /** Executes a player tactical combat action, resolves enemy AI turns, and settles the room if finished. */
    fun performTacticalAction(action: CombatAction) {
        if (_screen.value != AppScreen.Battle) return
        val session = _tacticalBattle.value ?: return
        if (session.isOver || !session.state.isPlayerTurn) return

        val nextState = try {
            TacticalCombat.performAndResolve(session.state, action)
        } catch (_: CombatActionException) {
            playSfx(Sfx.Tap)
            return
        }

        if (nextState.winner != null) {
            _tacticalBattle.value = settleTacticalRoom(session, nextState)
            refreshPet()
            refreshEconomy()
            savePet()
        } else {
            val nextUndo = if (action is CombatAction.EndTurn) {
                emptyList()
            } else {
                session.undoStack + session.state
            }
            _tacticalBattle.value = session.copy(state = nextState, undoStack = nextUndo)
        }
    }

    fun undoTacticalAction() {
        val session = _tacticalBattle.value ?: return
        if (session.isOver || session.undoStack.isEmpty()) return
        val previous = session.undoStack.last().copy(events = emptyList())
        _tacticalBattle.value = session.copy(
            state = previous,
            undoStack = session.undoStack.dropLast(1),
        )
        playSfx(Sfx.Tap)
    }

    fun setCoachEnabled(enabled: Boolean) {
        _coachEnabled.value = enabled
        settingsStore.edit().putBoolean(CoachPreference, enabled).apply()
        playSfx(Sfx.Tap)
    }

    fun setBattleFastMode(fast: Boolean) {
        _battleFastMode.value = fast
        settingsStore.edit().putBoolean(FastModePreference, fast).apply()
        playSfx(Sfx.Tap)
    }

    fun playCombatEventSfx(event: CombatEvent) {
        playSfx(sfxForCombatEvent(event))
    }

    /** Opens the Survival pre-run menu where the player chooses mode and map. */
    fun openSurvivalMenu() {
        survivalMusicPlayer.stop()
        _survivalEngine.value = null
        _survivalSettled.value = false
        if (_screen.value != AppScreen.Survival) {
            openFocus(AppScreen.Survival)
        }
        playSfx(Sfx.Tap)
    }

    fun setSurvivalMusicDucked(ducked: Boolean) {
        survivalMusicPlayer.setDucked(ducked)
    }

    fun selectSurvivalMode(mode: SurvivalMode) {
        _selectedSurvivalMode.value = mode
        playSfx(Sfx.Tap)
    }

    fun selectSurvivalMap(mapKind: SurvivalMapKind) {
        _selectedSurvivalMap.value = mapKind
        playSfx(Sfx.Tap)
    }

    /** Launches a new real-time Survival run using the pet's RPG stats, gear, and potions. */
    fun startSurvival(
        mode: SurvivalMode = _selectedSurvivalMode.value,
        mapKind: SurvivalMapKind = _selectedSurvivalMap.value,
    ) {
        _selectedSurvivalMode.value = mode
        _selectedSurvivalMap.value = mapKind
        val result = pet.startPlay()
        refreshPet()
        val currentPet = _snapshot.value
        if (result != ActionResult.Ok || currentPet == null || currentPet.lifeState != LifeState.Awake) {
            if (result == ActionResult.Ok) {
                pet.cancelPlay()
            }
            postSystemMessage(
                if (currentPet?.lifeState == LifeState.Sleeping) {
                    text(R.string.not_enough_energy_adventure)
                } else {
                    actionMessage(result)
                },
            )
            playSfx(Sfx.Tap)
        } else {
            val inv = pet.inventory()
            _inventory.value = inv
            val hero = EncounterBuilder.heroBuildFromSnapshots(currentPet, inv)
            _survivalEngine.value = SurvivalEngine(
                hero = hero,
                seed = System.nanoTime(),
                mode = mode,
                mapKind = mapKind,
            )
            _survivalSettled.value = false
            if (_screen.value != AppScreen.Survival) {
                openFocus(AppScreen.Survival)
            }
            survivalMusicPlayer.play(mapKind, duck = false)
            postSystemMessage(text(R.string.survival_started))
            playSfx(Sfx.Encounter)
        }
        savePet()
    }

    /** Settles a completed Survival run into native pet RPG state (HP, potions, XP, coins). */
    fun finishSurvival(result: SurvivalResult) {
        if (_survivalSettled.value) return
        _survivalSettled.value = true
        survivalMusicPlayer.stop()
        val inv = _inventory.value ?: pet.inventory()
        val outcome = if (result.victory) BattleOutcome.Victory else BattleOutcome.Defeat
        pet.settleTacticalBattle(
            outcome = outcome,
            hpLeft = result.hpLeft,
            mpLeft = inv.mp,
            potionsLeft = result.potionsLeft,
            mpPotionsLeft = inv.mpPotions,
            xpGained = result.xpEarned,
            goldDelta = result.coinsEarned,
            applyPlayOutcome = true,
        )
        refreshPet()
        refreshEconomy()
        updateProgressStats { s ->
            val sec = result.elapsedSec.toInt().coerceAtLeast(0)
            s.copy(
                survivalRuns = s.survivalRuns + 1,
                survivalWins = s.survivalWins + if (result.victory) 1 else 0,
                survivalBestTimeSec = maxOf(s.survivalBestTimeSec, sec),
                survivalTotalKills = s.survivalTotalKills + result.kills.coerceAtLeast(0),
                survivalBestKills = maxOf(s.survivalBestKills, result.kills.coerceAtLeast(0)),
                survivalTotalEvolutions = s.survivalTotalEvolutions + result.evolutionsUnlocked.coerceAtLeast(0),
                survivalBestEvolutions = maxOf(s.survivalBestEvolutions, result.evolutionsUnlocked.coerceAtLeast(0)),
                coinsEarned = s.coinsEarned + result.coinsEarned.coerceAtLeast(0),
            )
        }
        if (result.victory) {
            postSpeech(phraseFor(PhraseContext.Victory) ?: text(R.string.survival_result_victory))
        } else {
            postSpeech(phraseFor(PhraseContext.Fainted) ?: text(R.string.survival_result_defeat))
        }
        savePet()
    }

    fun playSurvivalSfx(event: SurvivalSoundEvent) {
        val sfx = when (event) {
            SurvivalSoundEvent.Hit -> Sfx.Hit
            SurvivalSoundEvent.Crit -> Sfx.Crit
            SurvivalSoundEvent.Magic, SurvivalSoundEvent.Skill -> Sfx.Magic
            SurvivalSoundEvent.Hurt -> Sfx.Hurt
            SurvivalSoundEvent.Pickup -> Sfx.Tap
            SurvivalSoundEvent.LevelUp -> Sfx.PlayStart
            SurvivalSoundEvent.BossSpawn -> Sfx.Encounter
            SurvivalSoundEvent.Victory -> Sfx.Win
            SurvivalSoundEvent.Defeat -> Sfx.Lose
            SurvivalSoundEvent.Potion -> Sfx.Feed
        }
        playSfx(sfx)
    }

    /** Opens the KonoSuba-style ATB Party Battle lobby (Stage Waves & 60s Damage Arena). */
    fun openPartyBattleMenu() {
        survivalMusicPlayer.stop()
        if (_partyEngine.value != null && !_partySettled.value) {
            pet.cancelPlay()
        }
        _partyEngine.value = null
        _partySettled.value = false
        val leaderId = _snapshot.value?.characterId ?: 0
        if (_selectedPartyIds.value.size < PartyBattleCatalog.FRONTLINE_SIZE) {
            _selectedPartyIds.value = PartyBattleCatalog.defaultPartyIds(leaderId)
        }
        if (_screen.value != AppScreen.PartyBattle) {
            openFocus(AppScreen.PartyBattle)
        }
        playSfx(Sfx.Tap)
    }

    fun selectPartyStage(stage: PartyStageKind) {
        _selectedPartyStage.value = stage
        playSfx(Sfx.Tap)
    }

    fun togglePartyMember(characterId: Int) {
        val current = _selectedPartyIds.value
        _selectedPartyIds.value = when {
            characterId in current -> current.filterNot { it == characterId }
            current.size < PartyBattleCatalog.MAX_PARTY_SIZE -> current + characterId
            else -> current
        }
        playSfx(Sfx.Tap)
    }

    fun autoSelectPartyForStage() {
        _selectedPartyIds.value = PartyBattleCatalog.recommendedPartyForStage(_selectedPartyStage.value)
        playSfx(Sfx.PlayStart)
    }

    /** Launches a real-time ATB Party Battle run with the selected 3+2 squad. */
    fun startPartyBattle(stage: PartyStageKind = _selectedPartyStage.value) {
        _selectedPartyStage.value = stage
        val result = pet.startPlay()
        refreshPet()
        val currentPet = _snapshot.value
        if (result != ActionResult.Ok || currentPet == null || currentPet.lifeState != LifeState.Awake) {
            if (result == ActionResult.Ok) {
                pet.cancelPlay()
            }
            postSystemMessage(
                if (currentPet?.lifeState == LifeState.Sleeping) {
                    text(R.string.not_enough_energy_adventure)
                } else {
                    actionMessage(result)
                },
            )
            playSfx(Sfx.Tap)
        } else {
            val inv = pet.inventory()
            _inventory.value = inv
            val squad = _selectedPartyIds.value.ifEmpty {
                PartyBattleCatalog.defaultPartyIds(currentPet.characterId)
            }
            _partyEngine.value = PartyBattleEngine(
                stage = stage,
                partyCharacterIds = squad,
                heroLevel = inv.level.coerceAtLeast(1),
                seed = System.nanoTime(),
                weaponLoadout = _partyArmory.value.loadoutMap(),
            )
            _partySettled.value = false
            if (_screen.value != AppScreen.PartyBattle) {
                openFocus(AppScreen.PartyBattle)
            }
            val bgmMap = when (stage) {
                PartyStageKind.RuinsExpedition, PartyStageKind.ArenaGolem -> SurvivalMapKind.StoneRuins
                PartyStageKind.ForestAmbush -> SurvivalMapKind.TwilightForest
                PartyStageKind.DragonLair, PartyStageKind.ArenaDragon -> SurvivalMapKind.AncientLabyrinth
            }
            survivalMusicPlayer.play(bgmMap, duck = false)
            postSystemMessage(text(R.string.party_started))
            playSfx(Sfx.Encounter)
        }
        savePet()
    }

    /** Settles a finished ATB Party Battle into native pet coins & XP. */
    fun finishPartyBattle(result: PartyBattleResult) {
        if (_partySettled.value) return
        _partySettled.value = true
        survivalMusicPlayer.stop()
        val inv = _inventory.value ?: pet.inventory()
        val outcome = if (result.victory) BattleOutcome.Victory else BattleOutcome.Defeat
        pet.settleTacticalBattle(
            outcome = outcome,
            hpLeft = inv.hp,
            mpLeft = inv.mp,
            potionsLeft = inv.potions,
            mpPotionsLeft = inv.mpPotions,
            xpGained = result.xpEarned,
            goldDelta = result.coinsEarned,
            applyPlayOutcome = true,
        )
        refreshPet()
        refreshEconomy()
        updateProgressStats { s ->
            s.copy(
                coinsEarned = s.coinsEarned + result.coinsEarned.coerceAtLeast(0),
            )
        }
        if (result.victory) {
            postSpeech(phraseFor(PhraseContext.Victory) ?: text(R.string.party_result_victory))
        } else {
            postSpeech(phraseFor(PhraseContext.Fainted) ?: text(R.string.party_result_defeat))
        }
        savePet()
    }

    fun playPartyBattleSounds(events: List<PartySoundEvent>) {
        val top = events.firstOrNull() ?: return
        val sfx = when (top) {
            PartySoundEvent.Hit -> Sfx.Hit
            PartySoundEvent.WeakHit -> Sfx.Crit
            PartySoundEvent.Heal, PartySoundEvent.Buff -> Sfx.Magic
            PartySoundEvent.Ultimate -> Sfx.PlayStart
            PartySoundEvent.WaveClear, PartySoundEvent.HeroSubIn -> Sfx.Encounter
            PartySoundEvent.Victory -> Sfx.Win
            PartySoundEvent.Defeat -> Sfx.Lose
        }
        playSfx(sfx)
    }

    /** Forges (unlocks at Lv. 1) a specialty weapon for coins. */
    fun craftPartyWeapon(weaponId: String) {
        val weapon = PartyWeaponCatalog.byId(weaponId) ?: return
        val current = _partyArmory.value
        if (current.isOwned(weaponId)) return
        if (weapon.craftPrice > 0 && !pet.spendCoins(weapon.craftPrice)) {
            postSystemMessage(text(R.string.homestead_not_enough_coins))
            playSfx(Sfx.Tap)
            return
        }
        val next = current.withCrafted(weaponId)
        _partyArmory.value = next
        partyArmoryStore.save(next)
        refreshPet()
        refreshEconomy()
        if (weapon.craftPrice > 0) {
            updateProgressStats { s ->
                s.copy(coinsSpent = s.coinsSpent + weapon.craftPrice, itemsBought = s.itemsBought + 1)
            }
        }
        playSfx(Sfx.Win)
        postSystemMessage(text(R.string.party_armory_crafted_toast, text(weapon.nameRes)))
        savePet()
    }

    /** Upgrades an owned party weapon by +1 level (up to [PartyWeaponCatalog.MAX_WEAPON_LEVEL]) for coins. */
    fun upgradePartyWeapon(weaponId: String) {
        val weapon = PartyWeaponCatalog.byId(weaponId) ?: return
        val current = _partyArmory.value
        val level = current.levelOf(weaponId)
        if (level <= 0 || level >= PartyWeaponCatalog.MAX_WEAPON_LEVEL) return
        val cost = weapon.upgradeCost(level)
        if (cost > 0 && !pet.spendCoins(cost)) {
            postSystemMessage(text(R.string.homestead_not_enough_coins))
            playSfx(Sfx.Tap)
            return
        }
        val next = current.withUpgraded(weaponId)
        _partyArmory.value = next
        partyArmoryStore.save(next)
        refreshPet()
        refreshEconomy()
        if (cost > 0) {
            updateProgressStats { s -> s.copy(coinsSpent = s.coinsSpent + cost) }
        }
        playSfx(Sfx.PlayStart)
        postSystemMessage(text(R.string.party_armory_upgraded_toast, text(weapon.nameRes), level + 1))
        savePet()
    }

    /** Equips an owned weapon onto [characterId] if its [su.neit.vaiwu.party.PartyWeaponType] matches her specialty. */
    fun equipPartyWeapon(characterId: Int, weaponId: String) {
        val current = _partyArmory.value
        if (!current.canEquip(characterId, weaponId)) return
        val next = current.withEquipped(characterId, weaponId)
        _partyArmory.value = next
        partyArmoryStore.save(next)
        playSfx(Sfx.Tap)
    }

    /** Commits a finished tactical room's HP/MP, potions, XP, gold, and dungeon chest rewards to native state. */
    private fun settleTacticalRoom(
        session: TacticalBattleSession,
        finished: CombatState,
    ): TacticalBattleSession {
        val player = finished.player
        val winner = finished.winner ?: return session
        return when (winner) {
            CombatWinner.Player -> {
                val isFinalDungeonRoom = session.dungeon && session.room >= session.rooms
                val chest = if (isFinalDungeonRoom) {
                    EncounterBuilder.computeDungeonChestGold(
                        rooms = session.rooms,
                        seed = finished.rng.seed xor DungeonChestSeedSalt,
                    )
                } else {
                    0
                }
                val goldTotal = finished.goldDelta + chest
                val applyPlayBonus = !session.dungeon || isFinalDungeonRoom
                val levels = pet.settleTacticalBattle(
                    outcome = BattleOutcome.Victory,
                    hpLeft = player.hp,
                    mpLeft = player.mp,
                    potionsLeft = finished.hpPotions,
                    mpPotionsLeft = finished.mpPotions,
                    xpGained = finished.xpEarned,
                    goldDelta = goldTotal,
                    applyPlayOutcome = applyPlayBonus,
                ).coerceAtLeast(0)

                if (applyPlayBonus) {
                    postSpeech(phraseFor(PhraseContext.Victory) ?: text(R.string.battle_victory))
                }
                updateProgressStats { s ->
                    s.copy(
                        battlesWon = s.battlesWon + 1,
                        dungeonsCleared = s.dungeonsCleared + if (isFinalDungeonRoom) 1 else 0,
                        flawlessBattleWins = s.flawlessBattleWins + if (player.hp >= player.maxHp) 1 else 0,
                        coinsEarned = s.coinsEarned + goldTotal.coerceAtLeast(0),
                    )
                }
                session.copy(
                    state = finished,
                    undoStack = emptyList(),
                    awaitingRest = session.dungeon && !isFinalDungeonRoom,
                    dungeonCleared = isFinalDungeonRoom,
                    chestGold = chest,
                    bankedGold = session.bankedGold + goldTotal,
                    bankedXp = session.bankedXp + finished.xpEarned,
                    totalXpThisRoom = finished.xpEarned,
                    totalGoldThisRoom = goldTotal,
                    levelsGainedThisRoom = levels,
                    settled = true,
                )
            }
            CombatWinner.Enemy -> {
                val defeatPenalty = -(DefeatGoldPenaltyBase + player.level * DefeatGoldPenaltyPerLevel)
                val netGold = (finished.goldDelta + defeatPenalty).coerceAtMost(0)
                pet.settleTacticalBattle(
                    outcome = BattleOutcome.Defeat,
                    hpLeft = 0,
                    mpLeft = player.mp,
                    potionsLeft = finished.hpPotions,
                    mpPotionsLeft = finished.mpPotions,
                    xpGained = 0,
                    goldDelta = netGold,
                    applyPlayOutcome = true,
                )
                postSpeech(phraseFor(PhraseContext.Fainted) ?: text(R.string.battle_fainted))
                updateProgressStats { s -> s.copy(battlesLost = s.battlesLost + 1) }
                session.copy(
                    state = finished,
                    undoStack = emptyList(),
                    awaitingRest = false,
                    dungeonCleared = false,
                    totalXpThisRoom = 0,
                    totalGoldThisRoom = netGold,
                    levelsGainedThisRoom = 0,
                    settled = true,
                )
            }
            CombatWinner.Escaped -> {
                pet.settleTacticalBattle(
                    outcome = BattleOutcome.Escaped,
                    hpLeft = player.hp.coerceAtLeast(1),
                    mpLeft = player.mp,
                    potionsLeft = finished.hpPotions,
                    mpPotionsLeft = finished.mpPotions,
                    xpGained = finished.xpEarned,
                    goldDelta = finished.goldDelta,
                    applyPlayOutcome = false,
                )
                postSystemMessage(text(R.string.battle_loot_saved))
                session.copy(
                    state = finished,
                    undoStack = emptyList(),
                    awaitingRest = false,
                    dungeonCleared = false,
                    totalXpThisRoom = finished.xpEarned,
                    totalGoldThisRoom = finished.goldDelta,
                    levelsGainedThisRoom = 0,
                    settled = true,
                )
            }
        }
    }

    fun battleAction(action: Int) {
        if (_screen.value != AppScreen.Battle) return
        val before = _battle.value
        val result = pet.battleAction(action) ?: return
        _battle.value = result
        refreshPet()
        _inventory.value = pet.inventory()
        playSfx(
            if (before == null) {
                Sfx.Encounter
            } else {
                sfxForBattleAction(
                    action = action,
                    previousFoeHp = before.foeHp,
                    foeHp = result.foeHp,
                    previousHp = before.hp,
                    hp = result.hp,
                    previousMp = before.mp,
                    mp = result.mp,
                    outcome = result.outcome,
                    awaitingRest = result.awaitingRest,
                    cleared = result.cleared,
                )
            },
        )
        if (result.over && !result.awaitingRest) {
            when (result.outcome) {
                BattleOutcome.Victory -> {
                    postSpeech(phraseFor(PhraseContext.Victory) ?: text(R.string.battle_victory))
                }
                BattleOutcome.Defeat -> {
                    postSpeech(phraseFor(PhraseContext.Fainted) ?: text(R.string.battle_fainted))
                }
                else -> postSystemMessage(text(R.string.battle_loot_saved))
            }
        }
        savePet()
    }

    /** Rests between dungeon rooms (native HP/MP recovery) and builds the next room's combat encounter. */
    fun nextDungeonRoom() {
        val session = _tacticalBattle.value ?: return
        if (!session.dungeon || !session.awaitingRest || session.dungeonCleared) return
        if (!pet.restDungeonRoom()) return
        refreshPet()
        val currentPet = _snapshot.value ?: return
        val inv = pet.inventory()
        _inventory.value = inv
        val nextRoom = session.room + 1
        val hero = EncounterBuilder.heroBuildFromSnapshots(currentPet, inv)
        val nextState = EncounterBuilder.buildRoomCombat(
            hero = hero,
            dungeon = true,
            room = nextRoom,
            rooms = session.rooms,
            seed = System.nanoTime() xor (nextRoom.toLong() * DungeonRoomSeedSalt),
        )
        _tacticalBattle.value = session.copy(
            room = nextRoom,
            isBossRoom = nextRoom >= session.rooms,
            state = nextState,
            undoStack = emptyList(),
            awaitingRest = false,
            settled = false,
            totalXpThisRoom = 0,
            totalGoldThisRoom = 0,
            levelsGainedThisRoom = 0,
        )
        playSfx(Sfx.Encounter)
        savePet()
    }

    /** Spends one unallocated RPG level-up stat point on attribute [stat] (0=STR..4=LUCK). */
    fun allocateStat(stat: Int) {
        if (stat !in RpgStatRange) return
        pet.allocateStat(stat)
        _inventory.value = pet.inventory()
        _battle.value = pet.battleSnapshot()
        refreshPet()
        savePet()
    }

    fun setSpeechEnabled(enabled: Boolean) = assistantDelegate.setSpeechEnabled(enabled)

    fun clearApiKey() = assistantDelegate.clearApiKey()

    fun saveAssistantSettings(apiKey: String, latitudeRaw: String, longitudeRaw: String): Boolean =
        assistantDelegate.saveSettings(apiKey, latitudeRaw, longitudeRaw)

    fun setSoundEnabled(enabled: Boolean) {
        soundPlayer.enabled = enabled
        survivalMusicPlayer.setEnabled(enabled)
        _soundEnabled.value = enabled
        settingsStore.edit().putBoolean(SoundPreference, enabled).apply()
        // Confirm that turning sound back on actually works.
        if (enabled) playSfx(Sfx.Tap)
    }

    fun playNote(note: Int) {
        playSfx(sfxForNote(note))
    }

    /** Parses a user chat message for local intents (alarms, timers, weather, jokes) or sends it to OpenRouter. */
    fun submitChat(rawText: String) {
        if (rawText.isNotBlank()) {
            updateProgressStats { s -> s.copy(chatMessagesSent = s.chatMessagesSent + 1) }
        }
        assistantDelegate.submitChat(rawText)
    }

    /** Purchases one shop item into the bag (or unlocks equipment) and posts status feedback. */
    fun buyItem(itemId: Int) {
        val item = _shopItems.value.firstOrNull { it.id == itemId } ?: return
        val bought = pet.buy(itemId)
        if (bought) {
            val isPotion = item.kind == ShopItemKind.Potion || item.kind == ShopItemKind.MpPotion
            updateProgressStats { s ->
                s.copy(
                    coinsSpent = s.coinsSpent + item.price.coerceAtLeast(0),
                    itemsBought = s.itemsBought + 1,
                    potionsBought = s.potionsBought + if (isPotion) 1 else 0,
                )
            }
        }
        _systemMessage.value = when {
            bought && item.kind == ShopItemKind.Consumable ->
                SystemMessage(messageCounter++, text(R.string.shop_bought_bag, item.name))
            bought -> SystemMessage(messageCounter++, text(R.string.shop_bought, item.name))
            item.owned -> SystemMessage(messageCounter++, text(R.string.shop_already_bought))
            item.kind == ShopItemKind.Consumable && item.count >= MaxConsumableStack ->
                SystemMessage(messageCounter++, text(R.string.shop_bag_full))
            else -> SystemMessage(messageCounter++, text(R.string.shop_not_enough))
        }
        playSfx(if (bought) Sfx.Feed else Sfx.Tap)
        refreshPet()
        refreshEconomy()
        savePet()
    }

    /** Feed from the menu: `itemId < 0` is the free rice, otherwise a dish. */
    fun feedWith(itemId: Int) {
        val result = pet.feedWith(itemId)
        _feedMenuOpen.value = false
        val message: String? = when (result) {
            UseResult.Ok -> null
            UseResult.NotOwned -> text(R.string.item_not_owned)
            UseResult.NotApplicable -> text(R.string.item_not_applicable)
            UseResult.NoCoins -> text(R.string.shop_not_enough)
            UseResult.RefusedDead,
            UseResult.FreeRiceRefusedDead -> text(R.string.pet_left)
            UseResult.FreeRiceRefusedSleeping -> text(R.string.action_still_sleeping)
            UseResult.FreeRiceRefusedCaprice -> text(R.string.action_caprice)
            UseResult.FreeRiceNotHungry -> text(R.string.action_already_full)
            else -> text(R.string.action_unavailable)
        }
        val speechText = if (result == UseResult.Ok) phraseFor(PhraseContext.Fed) else null
        if (message != null) {
            _systemMessage.value = SystemMessage(messageCounter++, message)
        }
        if (speechText != null) {
            postSpeech(speechText)
        }
        playSfx(if (result == UseResult.Ok) Sfx.Feed else Sfx.Tap)
        refreshPet()
        refreshEconomy()
        if (result == UseResult.Ok) {
            updateProgressStats { s ->
                s.copy(careActions = s.careActions + 1, feeds = s.feeds + 1)
            }
        }
        savePet()
    }

    /** Use a carried consumable from the bag. */
    fun useItem(itemId: Int) {
        val item = _shopItems.value.firstOrNull { it.id == itemId } ?: return
        val result = pet.useItem(itemId)
        val message = when (result) {
            UseResult.Ok -> text(R.string.item_used, item.name)
            UseResult.NotOwned -> text(R.string.item_not_owned)
            UseResult.NotApplicable -> text(R.string.item_not_applicable)
            UseResult.RefusedDead -> text(R.string.pet_left)
            else -> text(R.string.action_unavailable)
        }
        _systemMessage.value = SystemMessage(messageCounter++, message)
        playSfx(if (result == UseResult.Ok) Sfx.Feed else Sfx.Tap)
        refreshPet()
        refreshEconomy()
        savePet()
    }

    fun equip(slot: Int, itemId: Int) {
        val changed = pet.equip(slot, itemId)
        _inventory.value = pet.inventory()
        _shopItems.value = pet.shop().toList()
        _systemMessage.value = when {
            !changed -> SystemMessage(messageCounter++, text(R.string.equip_failed))
            itemId >= 0 -> SystemMessage(messageCounter++, text(R.string.equip_done))
            else -> SystemMessage(messageCounter++, text(R.string.slot_freed))
        }
        playSfx(Sfx.Tap)
        if (changed) {
            updateProgressStats { it }
        }
        savePet()
    }

    fun sell(itemId: Int) {
        val gold = pet.sell(itemId)
        _systemMessage.value = if (gold > 0) {
            SystemMessage(messageCounter++, quantity(R.plurals.sell, gold, gold))
        } else {
            SystemMessage(messageCounter++, text(R.string.sell_not_allowed))
        }
        playSfx(if (gold > 0) Sfx.Feed else Sfx.Tap)
        refreshPet()
        refreshEconomy()
        savePet()
    }

    fun performAction(action: Int) {
        val wasSick = _snapshot.value?.isSick == true
        val result = pet.action(action)
        refreshPet()
        val petNow = _snapshot.value
        // Wake and Medicine have no detailed native result, so their feedback
        // is derived from the actual state after the call.
        val feedback = careFeedback(
            action = action,
            wasSick = wasSick,
            lifeState = petNow?.lifeState ?: LifeState.Dead,
            isSick = petNow?.isSick == true,
        )
        val message: String? = when (feedback) {
            CareFeedback.Dead -> text(R.string.pet_left)
            CareFeedback.Woken -> text(R.string.pet_woken)
            CareFeedback.StillSleeping -> text(R.string.pet_still_sleeping)
            CareFeedback.FellAsleep -> text(R.string.pet_fell_asleep)
            CareFeedback.NotTired -> text(R.string.pet_not_tired)
            CareFeedback.MedicineTaken -> text(R.string.medicine_taken)
            CareFeedback.MedicineNotNeeded -> text(R.string.medicine_not_needed)
            null -> when (result) {
                ActionResult.Ok -> null
                ActionResult.RefusedDead -> text(R.string.pet_left)
                ActionResult.RefusedSleeping -> text(R.string.action_still_sleeping)
                ActionResult.RefusedCaprice -> text(R.string.action_caprice)
                else -> actionMessage(result)
            }
        }
        val speechText: String? = if (feedback == null && result == ActionResult.Ok) {
            val context = when (action) {
                PetAction.Feed -> PhraseContext.Fed
                PetAction.Wash -> PhraseContext.Washed
                PetAction.Clean -> PhraseContext.Toilet
                PetAction.Talk -> PhraseContext.Talked
                PetAction.Hug -> PhraseContext.Hugged
                else -> null
            }
            context?.let { phraseFor(it) }
        } else {
            null
        }
        if (message != null) {
            _systemMessage.value = SystemMessage(messageCounter++, message)
        }
        if (speechText != null) {
            postSpeech(speechText)
        }
        playSfx(
            sfxForCareAction(
                action = action,
                result = result,
                wasSick = wasSick,
                lifeState = petNow?.lifeState ?: LifeState.Dead,
                isSick = petNow?.isSick == true,
            ),
        )
        if (feedback == CareFeedback.MedicineTaken) {
            updateProgressStats { s -> s.copy(careActions = s.careActions + 1, cures = s.cures + 1) }
        } else if (feedback == null && result == ActionResult.Ok) {
            updateProgressStats { s ->
                s.copy(
                    careActions = s.careActions + 1,
                    feeds = s.feeds + if (action == PetAction.Feed) 1 else 0,
                    hugsAndTalks = s.hugsAndTalks + if (action == PetAction.Hug || action == PetAction.Talk) 1 else 0,
                )
            }
        }
        savePet()
    }

    fun reportError(text: String) {
        _systemMessage.value = SystemMessage(messageCounter++, text)
    }

    fun savePet() = enqueueSave()

    fun flushSave() = enqueueSave()

    fun checkForUpdates() = updateDelegate.checkForUpdates()

    fun downloadUpdate() = updateDelegate.downloadUpdate()

    fun dismissUpdate() = updateDelegate.dismissUpdate()

    private fun enqueueSave() {
        if (_snapshot.value == null) return
        saveStore.enqueueSave(pet.save()) {
            postSystemMessage(text(R.string.save_failed))
        }
    }

    private fun loadSavedPet() {
        val loaded = try {
            saveStore.readSavedPet()
        } catch (_: Exception) {
            postSystemMessage(text(R.string.save_corrupted))
            return
        } ?: return
        if (!pet.load(loaded.coreSave, loaded.savedAt)) {
            postSystemMessage(text(R.string.save_corrupted))
            return
        }
        val now = System.currentTimeMillis()
        // Hunger is only known after parsing, so reload with a capped start
        // time: offline decay must not starve the pet to death.
        val effectiveStart = OfflineDecay.effectiveSaveTime(loaded.savedAt, now, pet.snapshot().hunger)
        if (effectiveStart != loaded.savedAt && !pet.load(loaded.coreSave, effectiveStart)) return
        pet.tick(now)
        refreshPet()
        refreshEconomy()
        postSystemMessage(text(R.string.pet_welcome_back))
    }

    private fun refreshPet() {
        val previous = _snapshot.value
        val next = pet.snapshot()
        _snapshot.value = next
        if (previous == null) return
        // Play state transitions once, not on every one-second tick.
        if (next.lifeState == LifeState.Dead && previous.lifeState != LifeState.Dead) {
            playSfx(Sfx.Death)
        } else if (next.isSick && !previous.isSick) {
            playSfx(Sfx.Sick)
        }
    }

    private fun playSfx(effect: Int?) {
        if (effect != null) soundPlayer.play(effect)
    }

    private fun refreshEconomy() {
        if (_snapshot.value == null) return
        _shopItems.value = pet.shop().toList()
        _inventory.value = pet.inventory()
    }

    private fun actionMessage(result: Int): String = when (result) {
        ActionResult.RefusedDead -> text(R.string.pet_left)
        ActionResult.RefusedSleeping -> text(R.string.action_still_sleeping)
        ActionResult.RefusedCaprice -> text(R.string.action_caprice)
        ActionResult.NotHungry -> text(R.string.action_already_full)
        ActionResult.TooTired -> text(R.string.action_low_energy)
        else -> text(R.string.action_unavailable)
    }

    private fun quantity(id: Int, quantity: Int, vararg formatArgs: Any): String =
        getApplication<Application>().resources.getQuantityString(id, quantity, *formatArgs)

    override fun onCleared() {
        // Enqueue the final save, then let the executor drain queued writes.
        // Cancelling the scope here would drop the save.
        flushSave()
        saveStore.close()
        soundPlayer.close()
        survivalMusicPlayer.close()
        voiceLinePlayer.release()
        super.onCleared()
        pet.close()
    }

    private companion object {
        const val SaveIntervalMs = 15_000L
        const val PetTickIntervalMs = 1_000L
        const val MiniGameTickIntervalMs = 100L
        const val MaxPetNameLength = 24
        const val MaxConsumableStack = 99
        val RpgStatRange = 0..4
        /** Defeat gold loss formula (`5 + level * 2`), mirroring native RPG defeat penalty. */
        const val DefeatGoldPenaltyBase = 5
        const val DefeatGoldPenaltyPerLevel = 2
        /** Murmur/golden-ratio mixing salts so dungeon rooms and chest rolls diverge cleanly. */
        const val DungeonChestSeedSalt = 0x85EBCA6BL
        const val DungeonRoomSeedSalt = 0x9E3779B9L
        const val SoundPreference = "sound"
        const val CoachPreference = "tactical_coach"
        const val FastModePreference = "tactical_fast"
    }
}
