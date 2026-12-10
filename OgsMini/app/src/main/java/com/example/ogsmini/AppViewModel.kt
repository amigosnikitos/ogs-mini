package com.example.ogsmini

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ogsmini.core.Auth
import com.example.ogsmini.core.ChallengeFilter
import com.example.ogsmini.core.ChallengeRow
import com.example.ogsmini.core.ChallengeWire
import com.example.ogsmini.core.Coord
import com.example.ogsmini.core.CreatedChallenge
import com.example.ogsmini.core.GameSession
import com.example.ogsmini.core.GameSummary
import com.example.ogsmini.core.GameTree
import com.example.ogsmini.core.Joseki
import com.example.ogsmini.core.JosekiChild
import com.example.ogsmini.core.JosekiPath
import com.example.ogsmini.core.JosekiPosition
import com.example.ogsmini.core.JosekiSource
import com.example.ogsmini.core.JosekiViewport
import com.example.ogsmini.core.Mark
import com.example.ogsmini.core.MarkShape
import com.example.ogsmini.core.NewChallenge
import com.example.ogsmini.core.NodeInfo
import com.example.ogsmini.core.PlayCheck
import com.example.ogsmini.core.Pkce
import com.example.ogsmini.core.Ranks
import com.example.ogsmini.core.RemovedEvent
import com.example.ogsmini.core.Seek
import com.example.ogsmini.core.SeekGraph
import com.example.ogsmini.core.SeekMessage
import com.example.ogsmini.core.Stone
import com.example.ogsmini.core.Tokens
import com.example.ogsmini.core.TreeLayout
import com.example.ogsmini.core.Wire
import com.example.ogsmini.net.ApiException
import com.example.ogsmini.net.JosekiApi
import com.example.ogsmini.net.OgsApi
import com.example.ogsmini.net.OgsSocket
import com.example.ogsmini.net.TokenInterceptor
import com.example.ogsmini.net.TokenManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

sealed interface Screen {
    data object Login : Screen
    data object Games : Screen
    data class Game(val id: Long) : Screen
    data object Challenges : Screen
    data object CreateChallenge : Screen
    data object Waiting : Screen
    data object Joseki : Screen
}

data class LoginUi(val busy: Boolean = false, val error: String? = null)

data class GamesUi(
    val loading: Boolean = false,
    val games: List<GameSummary> = emptyList(),
    val error: String? = null,
)

/** Список открытых вызовов: уже отфильтрованный и разложенный по вкладкам. */
data class ChallengesUi(
    val connected: Boolean = false,
    val live: List<ChallengeRow> = emptyList(),
    val correspondence: List<ChallengeRow> = emptyList(),
    /** Сколько вызовов скрыто фильтрами. */
    val hiddenCount: Int = 0,
    /** Сколько командных (рэнго) вызовов не показано: такие партии приложение пока не умеет. */
    val rengoHidden: Int = 0,
    val filter: ChallengeFilter = ChallengeFilter(),
    val tab: Int = 0,
    /** Вызов, который сейчас принимается или снимается. */
    val busyId: Long? = null,
    val error: String? = null,
    val myRank: Int = 18,
)

data class CreateUi(
    val form: NewChallenge = NewChallenge(),
    val busy: Boolean = false,
    val error: String? = null,
    val myRank: Int = 18,
)

/** Ожидание соперника для только что созданного вызова. */
data class WaitingUi(
    val challengeId: Long,
    val gameId: Long,
    val summary: String,
    /** Кому адресован вызов; null — открытый вызов. */
    val opponent: String?,
    val seconds: Int = 0,
    val connected: Boolean = true,
    val error: String? = null,
)

/** Инструмент режима анализа: что делает нажатие на доску. */
/** Раздел «Джосеки»: путь по позициям выбранной базы и всё, что нужно для рисования доски и описания. */
data class JosekiUi(
    val source: JosekiSource = JosekiSource.OGS,
    val path: JosekiPath? = null,
    val position: JosekiPosition? = null,
    /** Сколько линий доски показано: угол с запасом или вся доска (19). */
    val lines: Int = Joseki.DEFAULT_LINES,
    /** Грузится корень базы или позиция, в которую только что перешли. */
    val loading: Boolean = false,
    val error: String? = null,
    val showNumbers: Boolean = true,
    val fullBoard: Boolean = false,
)

enum class AnalysisTool { ALTERNATE, BLACK, WHITE, LETTERS, NUMBERS, TRIANGLE, SQUARE, CIRCLE, CROSS }

/** Всё, что нужно экрану партии, одним неизменяемым снимком. */
data class GameUi(
    val gameId: Long,
    val loaded: Boolean = false,
    val title: String = "",
    val width: Int = 19,
    val height: Int = 19,
    val cells: IntArray = IntArray(0), // 0 — пусто, 1 — чёрный, 2 — белый
    val lastMove: Int = -1,
    val removed: Set<Int> = emptySet(),
    val pending: Int = -1,
    val blackName: String = "",
    val blackRank: String = "",
    val whiteName: String = "",
    val whiteRank: String = "",
    val blackCaptures: Int = 0,
    val whiteCaptures: Int = 0,
    val blackClock: String? = null,
    val whiteClock: String? = null,
    val toPlay: Stone = Stone.BLACK,
    val myColor: Stone? = null,
    val phase: String = "loading",
    val moveCount: Int = 0,
    val status: String = "Загрузка партии…",
    val canMove: Boolean = false,
    /** Сейчас ваш ход в партии, даже если на экране анализ или история. */
    val yourTurn: Boolean = false,
    val canRemove: Boolean = false,
    // --- листание истории и анализ (варианты, пометки) ---
    /** Номер показанной позиции: сколько ходов сыграно от начала. */
    val viewMove: Int = 0,
    /** Сколько ходов в показанной линии (для ползунка). */
    val lineLength: Int = 0,
    /** Сколько ходов в самой партии. */
    val trunkLength: Int = 0,
    /** Показана текущая позиция партии: можно ходить, видны пробный камень и отметки подсчёта. */
    val live: Boolean = true,
    val analysis: Boolean = false,
    /** Анализ в этой партии разрешён (сайт запрещает его участникам идущей партии, если так настроено). */
    val canAnalyze: Boolean = true,
    /** Показанная позиция лежит в варианте, а не в партии. */
    val inVariation: Boolean = false,
    val canPrev: Boolean = false,
    val canNext: Boolean = false,
    val canDelete: Boolean = false,
    val hasVariations: Boolean = false,
    /** Каким цветом ляжет следующий камень в анализе. */
    val analysisColor: Stone = Stone.BLACK,
    val tool: AnalysisTool = AnalysisTool.ALTERNATE,
    /** Пометки показанной позиции (только в анализе): индекс точки → пометка. */
    val marks: Map<Int, Mark> = emptyMap(),
    /** Схема дерева ходов (только в анализе). */
    val layout: TreeLayout? = null,
    /** Идёт автоход. */
    val autoplaying: Boolean = false,
    /** Открыто окно со списком ходов и вариантов. */
    val showTree: Boolean = false,
    /** Содержимое этого окна; заполняется, только пока оно открыто. */
    val outline: List<NodeInfo> = emptyList(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        const val REDIRECT_URI = "gobo://callback"
        private const val TAG = "OgsMini"
        const val VERSION = "0.8.1"
        private const val AUTOPLAY_MS = 1000L
    }

    private val store = Store(app)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
    // Вход и продление идут через authApi (без перехватчика); остальные запросы — через api: он сам продлевает токен
    private val authApi = OgsApi(http)
    private val tokenManager = TokenManager(store) { clientId, refresh -> authApi.refresh(clientId, refresh) }
    private val api = OgsApi(http.newBuilder().addInterceptor(TokenInterceptor(store, tokenManager)).build())
    private val socket = OgsSocket(http, object : OgsSocket.Listener {
        override fun onReady() {
            viewModelScope.launch { handleReady() }
        }

        override fun onEvent(name: String, data: JsonElement) {
            viewModelScope.launch { handleEvent(name, data) }
        }

        override fun onDisconnected(reason: String) {
            viewModelScope.launch { handleDisconnected(reason) }
        }
    })

    private val _screen = MutableStateFlow<Screen>(if (store.accessToken != null) Screen.Games else Screen.Login)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _login = MutableStateFlow(LoginUi())
    val login: StateFlow<LoginUi> = _login.asStateFlow()

    private val _games = MutableStateFlow(GamesUi())
    val games: StateFlow<GamesUi> = _games.asStateFlow()

    private val _game = MutableStateFlow<GameUi?>(null)
    val game: StateFlow<GameUi?> = _game.asStateFlow()

    private val _challenges = MutableStateFlow(
        ChallengesUi(
            filter = ChallengeFilter.fromBits(store.challengeFilterBits),
            tab = store.challengeTab.coerceIn(0, 1),
            myRank = store.userRank,
        )
    )
    val challenges: StateFlow<ChallengesUi> = _challenges.asStateFlow()

    private val _create = MutableStateFlow(
        CreateUi(form = NewChallenge.decode(store.challengeForm) ?: NewChallenge(), myRank = store.userRank)
    )
    val create: StateFlow<CreateUi> = _create.asStateFlow()

    private val _waiting = MutableStateFlow<WaitingUi?>(null)
    val waiting: StateFlow<WaitingUi?> = _waiting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Выбранная тема: null — следовать системной, true — тёмная, false — светлая. */
    private val _darkTheme = MutableStateFlow(store.darkTheme)
    val darkTheme: StateFlow<Boolean?> = _darkTheme.asStateFlow()

    fun setDarkTheme(on: Boolean) {
        store.darkTheme = on
        _darkTheme.value = on
    }

    /** Листание под доской: false — кнопки «в начало, −10, +10, в конец», true — ползунок. */
    private val _sliderMode = MutableStateFlow(store.sliderMode)
    val sliderMode: StateFlow<Boolean> = _sliderMode.asStateFlow()

    fun setSliderMode(on: Boolean) {
        store.sliderMode = on
        _sliderMode.value = on
    }

    /** Свой Client ID из «Дополнительно» на экране входа; пусто — используется встроенный. */
    val customClientId: String get() = store.customClientId
    val username: String get() = store.username

    private var jwt: String? = null
    private var session: GameSession? = null
    private var socketReady = false
    private var pending = -1
    private var awaitingMove = false
    private var treeOpen = false
    private var tool = AnalysisTool.ALTERNATE
    private var autoplaying = false
    private var autoplayJob: Job? = null
    private var lastResyncMs = 0L
    private var tickJob: Job? = null
    private var moveTimeoutJob: Job? = null

    private val graph = SeekGraph()
    private var seekSubscribed = false
    private var keepaliveJob: Job? = null
    private var goneJob: Job? = null
    private var waitingStartedMs = 0L
    private var lastGamesLoadMs = 0L
    private var createFromGames = false

    private val josekiApi = JosekiApi(http, app.cacheDir)
    private val josekiPaths = HashMap<JosekiSource, JosekiPath>()
    private var josekiSource: JosekiSource =
        JosekiSource.values().firstOrNull { it.name == store.josekiSource } ?: JosekiSource.OGS
    private var josekiNumbers = store.josekiNumbers
    private var josekiFull = store.josekiFullBoard
    private var josekiLines = Joseki.DEFAULT_LINES
    private var josekiError: String? = null
    private var josekiJob: Job? = null
    private val _joseki = MutableStateFlow(
        JosekiUi(source = josekiSource, showNumbers = josekiNumbers, fullBoard = josekiFull)
    )
    val joseki: StateFlow<JosekiUi> = _joseki.asStateFlow()

    init {
        if (store.accessToken != null) bootstrap()
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun say(text: String) {
        _message.value = text
    }

    // ------------------------------------------------------------------ вход

    /**
     * Возвращает адрес для открытия в браузере или null (тогда ошибка уже показана).
     * [customClientId] — свой Client ID из «Дополнительно»; пусто — берётся встроенный.
     */
    fun beginBrowserLogin(customClientId: String): String? {
        store.customClientId = customClientId
        if (store.clientId.isEmpty()) {
            _login.value = LoginUi(error = "В этой сборке нет Client ID: укажите его в «Дополнительно» (см. README)")
            return null
        }
        val verifier = Pkce.randomToken()
        val state = Pkce.randomToken(16)
        store.pkceVerifier = verifier
        store.pkceState = state
        _login.value = LoginUi()
        return Pkce.authorizeUrl(store.clientId, REDIRECT_URI, Pkce.challengeFor(verifier), state)
    }

    /** Вызывается из MainActivity, когда браузер вернул нас по адресу gobo://callback?... */
    fun handleRedirect(uri: Uri) {
        val error = uri.getQueryParameter("error")
        if (error != null) {
            _login.value = LoginUi(error = "Вход отклонён: ${uri.getQueryParameter("error_description") ?: error}")
            return
        }
        val code = uri.getQueryParameter("code")
        val verifier = store.pkceVerifier
        if (code == null || verifier == null || uri.getQueryParameter("state") != store.pkceState) {
            _login.value = LoginUi(error = "Неожиданный ответ при входе, попробуйте ещё раз")
            return
        }
        store.pkceVerifier = null
        store.pkceState = null
        runLogin { authApi.exchangeCode(store.clientId, code, verifier, REDIRECT_URI) }
    }

    /** Запасной вход по паролю; [customClientId] — свой Client ID из «Дополнительно», пусто — встроенный. */
    fun passwordLogin(customClientId: String, username: String, password: String) {
        store.customClientId = customClientId
        if (store.clientId.isEmpty() || username.isBlank() || password.isEmpty()) {
            _login.value = LoginUi(error = "Заполните имя пользователя и пароль")
            return
        }
        runLogin { authApi.passwordLogin(store.clientId, username.trim(), password) }
    }

    private fun runLogin(getTokens: () -> Tokens) {
        _login.value = LoginUi(busy = true)
        viewModelScope.launch {
            try {
                val cfg = withContext(Dispatchers.IO) {
                    val tokens = getTokens()
                    store.saveTokens(tokens, System.currentTimeMillis())
                    api.config(tokens.access)
                }
                store.userId = cfg.userId
                store.username = cfg.username
                store.userRank = cfg.rank
                jwt = cfg.jwt
                _login.value = LoginUi()
                go(Screen.Games)
                socket.connect(cfg.jwt, store.deviceId, VERSION)
                loadGames()
            } catch (e: Exception) {
                store.clearSession()
                _login.value = LoginUi(error = errorText(e))
            }
        }
    }

    /**
     * При запуске заранее продлеваем вход, если до конца срока меньше недели. Не вышло (нет сети и т. п.) — не беда:
     * вход продлится сам при следующем запросе, когда сервер скажет, что токен просрочен.
     */
    private fun renewEarly() {
        if (store.refreshToken == null) return
        if (!Auth.shouldRenewEarly(store.tokenExpiresAtMs, System.currentTimeMillis())) return
        try {
            tokenManager.renew(store.accessToken)
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось продлить вход заранее: ${e.message}")
        }
    }

    /** Токен уже есть (запуск приложения): получаем JWT для сокета и список партий. */
    private fun bootstrap() {
        val token = store.accessToken ?: return
        viewModelScope.launch {
            try {
                val cfg = withContext(Dispatchers.IO) {
                    renewEarly()
                    api.config(store.accessToken ?: token)
                }
                store.userId = cfg.userId
                store.username = cfg.username
                store.userRank = cfg.rank
                jwt = cfg.jwt
                socket.connect(cfg.jwt, store.deviceId, VERSION)
                loadGames()
            } catch (e: ApiException) {
                if (e.code == 401 || e.code == 403) logout("Сессия истекла, войдите снова") else {
                    _games.value = GamesUi(error = errorText(e))
                }
            } catch (e: Exception) {
                _games.value = GamesUi(error = errorText(e))
            }
        }
    }

    fun logout(note: String? = null) {
        socket.close()
        jwt = null
        session = null
        stopAutoplay()
        tickJob?.cancel()
        socketReady = false
        store.clearSession()
        stopKeepalive()
        goneJob?.cancel()
        _waiting.value = null
        _game.value = null
        _games.value = GamesUi()
        go(Screen.Login)
        if (note != null) _login.value = LoginUi(error = note)
    }

    private fun errorText(e: Exception): String = when (e) {
        is ApiException -> if (e.code == 0) e.message.orEmpty() else "${e.message} (HTTP ${e.code})"
        else -> "Нет связи с сервером: ${e.message ?: e.javaClass.simpleName}"
    }

    // ------------------------------------------------------------------ список партий

    fun loadGames() {
        val token = store.accessToken ?: return
        lastGamesLoadMs = System.currentTimeMillis()
        _games.value = _games.value.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { api.overview(token, store.userId) }
                _games.value = GamesUi(games = list)
            } catch (e: ApiException) {
                if (e.code == 401) logout("Сессия истекла, войдите снова")
                else _games.value = _games.value.copy(loading = false, error = errorText(e))
            } catch (e: Exception) {
                _games.value = _games.value.copy(loading = false, error = errorText(e))
            }
        }
    }

    // ------------------------------------------------------------------ партия

    fun openGame(id: Long) {
        session = GameSession(id)
        pending = -1
        awaitingMove = false
        treeOpen = false
        tool = AnalysisTool.ALTERNATE
        stopAutoplay()
        go(Screen.Game(id))
        publish()
        socket.send(Wire.gameConnect(id))
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                publish()
            }
        }
    }

    fun closeGame() {
        val s = session
        if (s != null) socket.send(Wire.gameDisconnect(s.gameId))
        session = null
        treeOpen = false
        stopAutoplay()
        tickJob?.cancel()
        moveTimeoutJob?.cancel()
        _game.value = null
        go(Screen.Games)
        loadGames()
    }

    /** «Назад» на экране партии: сначала возврат из анализа или истории к текущей позиции, и только следующее нажатие закрывает партию. */
    fun backFromGame() {
        val t = session?.tree
        if (t != null && !t.live) viewLive() else closeGame()
    }

    // ------------------------------------------------------------------ листание истории и анализ

    private fun withTree(block: (GameTree) -> Unit) {
        val t = session?.tree ?: return
        block(t)
        publish()
    }

    /** Анализ разрешён: сайт запрещает его участникам идущей партии, если так настроено в её параметрах. */
    private fun analysisAllowed(s: GameSession): Boolean {
        val d = s.data ?: return false
        return s.phase == "finished" || !(d.disableAnalysis && s.myColor(store.userId) != null)
    }

    /** Листание само включает анализ, как на сайте, — кроме подсчёта и партий с запретом анализа: там просто показывается история. */
    private fun autoAnalysis(s: GameSession, t: GameTree) {
        if (!t.analysis && s.phase != "stone removal" && analysisAllowed(s)) t.enterAnalysis()
    }

    private fun navigate(block: (GameTree) -> Unit) {
        stopAutoplay()
        val s = session ?: return
        val t = s.tree ?: return
        autoAnalysis(s, t)
        block(t)
        publish()
    }

    fun viewFirst() = navigate { it.first() }
    fun viewBack10() = navigate { it.stepBy(-10) }
    fun viewPrev() = navigate { it.prev() }
    fun viewNext() = navigate { it.next() }
    fun viewForward10() = navigate { it.stepBy(10) }
    fun viewLast() = navigate { it.last() }
    fun viewSeek(index: Int) = navigate { it.seek(index) }

    /** К текущей позиции партии; режим анализа выключается, построенные варианты остаются. */
    fun viewLive() {
        stopAutoplay()
        tool = AnalysisTool.ALTERNATE
        withTree { it.goLive() }
    }

    /** Вкладка «Анализ»: включить анализ там, где сейчас стоит показ. */
    fun enterAnalysis() {
        stopAutoplay()
        val s = session ?: return
        if (!analysisAllowed(s)) {
            say("В этой партии анализ отключён")
            return
        }
        withTree { it.enterAnalysis() }
    }

    fun chooseTool(next: AnalysisTool) {
        tool = next
        publish()
    }

    fun analysisPass() = withTree { it.pass() }
    fun deleteBranch() = withTree { it.deleteBranch() }

    private fun stopAutoplay() {
        autoplayJob?.cancel()
        autoplayJob = null
        autoplaying = false
    }

    /** Автоход: по ходу в секунду вперёд, пока ходы не кончатся. */
    fun toggleAutoplay() {
        if (autoplaying) {
            stopAutoplay()
            publish()
            return
        }
        val s = session ?: return
        val t = s.tree ?: return
        autoAnalysis(s, t)
        autoplaying = true
        autoplayJob = viewModelScope.launch {
            while (true) {
                val tree = session?.tree ?: break
                if (!tree.next()) break
                publish()
                if (!tree.hasNext) break
                delay(AUTOPLAY_MS)
            }
            autoplaying = false
            publish()
        }
        publish()
    }

    /** Перейти к ходу со схемы или из списка; окно со списком закрывается. */
    fun viewNode(id: Int) {
        treeOpen = false
        navigate { t -> t.find(id)?.let { t.jumpTo(it) } }
    }

    fun openTree() {
        treeOpen = true
        publish()
    }

    fun closeTree() {
        treeOpen = false
        publish()
    }

    private fun handleReady() {
        socketReady = true
        session?.let { socket.send(Wire.gameConnect(it.gameId)) }
        if (seekSubscribed) {
            graph.clear()
            socket.send(ChallengeWire.seekConnect())
        }
        _waiting.value?.let { socket.send(Wire.gameConnect(it.gameId)) }
        publish()
        publishChallenges()
    }

    private fun handleDisconnected(reason: String) {
        Log.d(TAG, "socket down: $reason")
        socketReady = false
        publish()
        publishChallenges()
    }

    private fun handleEvent(name: String, data: JsonElement) {
        when {
            name == "seekgraph/global" -> onSeekGraph(data)
            name == "notification" -> onNotification(data)
            name == "active_game" -> onActiveGame()
            else -> {
                val w = _waiting.value
                if (w != null && name == "game/${w.gameId}/gamedata") onWaitingStarted(w.gameId)
                else handleGameEvent(name, data)
            }
        }
    }

    private fun handleGameEvent(name: String, data: JsonElement) {
        val s = session ?: return
        val prefix = "game/${s.gameId}/"
        if (!name.startsWith(prefix)) return
        when (val kind = name.removePrefix(prefix)) {
            "gamedata" -> {
                val d = Wire.parseGameData(data) ?: return
                s.applyGameData(d)
                pending = -1
                awaitingMove = false
            }
            "move" -> {
                val ev = Wire.parseMoveEvent(data) ?: return
                when (s.applyMove(ev.moveNumber, ev.x, ev.y)) {
                    GameSession.MoveResult.APPLIED -> {
                        pending = -1
                        awaitingMove = false
                    }
                    GameSession.MoveResult.DESYNC -> resync()
                    GameSession.MoveResult.IGNORED -> Unit
                }
            }
            "clock" -> Wire.parseClock(data)?.let { s.applyClock(it, System.currentTimeMillis()) }
            "phase" -> {
                Wire.parsePhase(data)?.let { s.applyPhase(it) }
                pending = -1
                resync() // подтянуть итог партии / список снятых камней
            }
            "removed_stones" -> Wire.parseRemovedEvent(data)?.let { s.applyRemoved(it) }
            "undo_accepted", "reset" -> resync()
            else -> Log.d(TAG, "ignored event: $kind")
        }
        publish()
    }

    /** Запросить у сервера свежее состояние партии (не чаще раза в 1,5 с). */
    private fun resync() {
        val s = session ?: return
        val now = System.currentTimeMillis()
        if (now - lastResyncMs < 1500) return
        lastResyncMs = now
        socket.send(Wire.gameConnect(s.gameId))
    }

    fun onBoardTap(x: Int, y: Int) {
        val s = session ?: return
        if (!s.loaded) return
        val t = s.tree
        if (t != null && t.analysis) {
            // Режим анализа: всё, что делает нажатие, остаётся только у вас, на сервер ничего не уходит
            analysisTap(t, x, y)
            publish()
            return
        }
        if (t != null && !t.live) {
            // Показана история: ходить и отмечать камни можно только в текущей позиции
            if (s.phase == "stone removal" || s.isMyTurn(store.userId)) {
                say("Сейчас показана история партии. Вернитесь к текущей позиции")
            }
            return
        }
        val me = s.myColor(store.userId)
        when {
            s.phase == "play" && s.isMyTurn(store.userId) && !awaitingMove -> {
                when (s.board.check(x, y, s.toPlay)) {
                    PlayCheck.OK -> pending = s.board.index(x, y)
                    PlayCheck.OCCUPIED -> say("Эта точка занята")
                    PlayCheck.KO -> say("Здесь нельзя: ко")
                    PlayCheck.SUICIDE -> say("Здесь нельзя: самоубийство")
                    PlayCheck.OFF_BOARD -> Unit
                }
            }
            s.phase == "stone removal" && me != null -> {
                val group = s.removalGroup(x, y)
                if (group.isNotEmpty()) {
                    val mark = !s.isRemoved(x, y)
                    val stones = group.joinToString("") { Coord.encode(it % s.board.width, it / s.board.width) }
                    s.applyRemoved(RemovedEvent(mark, stones, null))
                    socket.send(Wire.removedSet(s.gameId, mark, stones))
                }
            }
        }
        publish()
    }

    private fun analysisTap(t: GameTree, x: Int, y: Int) {
        when (tool) {
            AnalysisTool.ALTERNATE -> sayIfIllegal(t.play(x, y))
            AnalysisTool.BLACK -> t.editStone(x, y, Stone.BLACK)
            AnalysisTool.WHITE -> t.editStone(x, y, Stone.WHITE)
            AnalysisTool.LETTERS -> t.toggleLabel(x, y, false)
            AnalysisTool.NUMBERS -> t.toggleLabel(x, y, true)
            AnalysisTool.TRIANGLE -> t.toggleShape(x, y, MarkShape.TRIANGLE)
            AnalysisTool.SQUARE -> t.toggleShape(x, y, MarkShape.SQUARE)
            AnalysisTool.CIRCLE -> t.toggleShape(x, y, MarkShape.CIRCLE)
            AnalysisTool.CROSS -> t.toggleShape(x, y, MarkShape.CROSS)
        }
    }

    private fun sayIfIllegal(check: PlayCheck) {
        when (check) {
            PlayCheck.OK, PlayCheck.OFF_BOARD -> Unit
            PlayCheck.OCCUPIED -> say("Эта точка занята")
            PlayCheck.KO -> say("Здесь нельзя: ко")
            PlayCheck.SUICIDE -> say("Здесь нельзя: самоубийство")
        }
    }

    fun confirmMove() {
        val s = session ?: return
        val p = pending
        if (p < 0 || !s.isMyTurn(store.userId) || awaitingMove) return
        val x = p % s.board.width
        val y = p / s.board.width
        sendMove(s, x, y)
    }

    fun pass() {
        val s = session ?: return
        if (!s.isMyTurn(store.userId) || awaitingMove) return
        pending = -1
        sendMove(s, -1, -1)
    }

    private fun sendMove(s: GameSession, x: Int, y: Int) {
        if (!socket.send(Wire.move(s.gameId, x, y))) {
            say("Нет соединения с сервером")
            return
        }
        awaitingMove = true
        publish()
        moveTimeoutJob?.cancel()
        moveTimeoutJob = viewModelScope.launch {
            delay(6000)
            if (awaitingMove) {
                awaitingMove = false
                pending = -1
                say("Сервер не подтвердил ход — обновляю партию")
                lastResyncMs = 0
                resync()
                publish()
            }
        }
    }

    fun resign() {
        val s = session ?: return
        if (s.myColor(store.userId) == null || s.phase != "play") return
        socket.send(Wire.resign(s.gameId))
    }

    fun acceptRemoval() {
        val s = session ?: return
        if (s.phase != "stone removal" || s.myColor(store.userId) == null) return
        socket.send(Wire.removedAccept(s.gameId, s.removedRaw))
        say("Вы приняли результат подсчёта")
    }

    // ------------------------------------------------------------------ джосеки

    fun openJoseki() {
        go(Screen.Joseki)
        ensureJosekiLoaded()
        publishJoseki()
    }

    fun closeJoseki() {
        josekiJob?.cancel()
        go(Screen.Games)
    }

    /** «Назад» на экране джосеки: на ход назад, а из начальной позиции — выход в «Мои партии». */
    fun josekiStepBack() {
        val path = josekiPaths[josekiSource]
        if (path == null || !path.canBack) {
            closeJoseki()
            return
        }
        josekiJob?.cancel()
        josekiError = null
        josekiPaths[josekiSource] = path.back()
        publishJoseki()
    }

    fun josekiReset() {
        val path = josekiPaths[josekiSource] ?: return
        josekiJob?.cancel()
        josekiError = null
        josekiLines = Joseki.DEFAULT_LINES
        josekiPaths[josekiSource] = path.reset()
        publishJoseki()
    }

    fun setJosekiSource(source: JosekiSource) {
        if (source == josekiSource) return
        josekiJob?.cancel()
        josekiSource = source
        store.josekiSource = source.name
        josekiError = null
        josekiLines = Joseki.DEFAULT_LINES
        ensureJosekiLoaded()
        publishJoseki()
    }

    /** Нажатие на доску: если в этой точке есть ход из базы, играем его. */
    fun josekiTap(x: Int, y: Int) {
        val child = josekiPaths[josekiSource]?.childAt(x, y) ?: return
        josekiPlay(child)
    }

    /** Сыграть ход из базы. Камень появляется сразу, подробности позиции догружаются. */
    fun josekiPlay(child: JosekiChild) {
        val source = josekiSource
        val path = josekiPaths[source] ?: return
        // пока текущая позиция не загружена, ходов из неё ещё нет
        if (!path.current.loaded) return
        if (path.current.children.none { it.id == child.id }) return
        josekiJob?.cancel()
        josekiError = null
        josekiPaths[source] = path.push(Joseki.stub(source, child))
        publishJoseki()
        fetchJosekiNode(source, child.id)
    }

    fun josekiRetry() {
        josekiError = null
        ensureJosekiLoaded()
        publishJoseki()
    }

    fun toggleJosekiNumbers() {
        josekiNumbers = !josekiNumbers
        store.josekiNumbers = josekiNumbers
        publishJoseki()
    }

    fun toggleJosekiFullBoard() {
        josekiFull = !josekiFull
        store.josekiFullBoard = josekiFull
        publishJoseki()
    }

    /** Догружает то, чего не хватает: корень базы или позицию, в которую перешли, но ещё не получили. */
    private fun ensureJosekiLoaded() {
        val source = josekiSource
        val path = josekiPaths[source]
        if (path == null) {
            loadJosekiRoot(source)
        } else if (!path.current.loaded) {
            fetchJosekiNode(source, path.current.id)
        }
    }

    private fun loadJosekiRoot(source: JosekiSource) {
        josekiJob?.cancel()
        josekiJob = viewModelScope.launch {
            try {
                val root = withContext(Dispatchers.IO) { josekiApi.load(source, Joseki.rootId(source)) }
                josekiPaths[source] = JosekiPath.start(root)
                josekiError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                josekiError = errorText(e)
            }
            publishJoseki()
        }
    }

    private fun fetchJosekiNode(source: JosekiSource, id: String) {
        josekiJob?.cancel()
        josekiJob = viewModelScope.launch {
            try {
                val node = withContext(Dispatchers.IO) { josekiApi.load(source, id) }
                val path = josekiPaths[source]
                if (path != null && path.current.id == id) josekiPaths[source] = path.replaceCurrent(node)
                josekiError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                josekiError = errorText(e)
            }
            publishJoseki()
        }
    }

    private fun publishJoseki() {
        val path = josekiPaths[josekiSource]
        var position: JosekiPosition? = null
        var lines = Joseki.DEFAULT_LINES
        if (path != null) {
            val pos = path.position()
            position = pos
            // Размер окна не уменьшается, пока идёшь по линии: доска не прыгает. «В начало» возвращает его к обычному.
            lines = JosekiViewport.lines(pos, path.current, josekiFull, josekiLines)
            if (!josekiFull) josekiLines = lines
        }
        _joseki.value = JosekiUi(
            source = josekiSource,
            path = path,
            position = position,
            lines = lines,
            loading = josekiError == null && (path == null || !path.current.loaded),
            error = josekiError,
            showNumbers = josekiNumbers,
            fullBoard = josekiFull,
        )
    }

    // ------------------------------------------------------------------ вызовы

    /** Любое переключение экрана идёт через эту функцию: она заодно подписывает сокет на список вызовов или отписывает. */
    private fun go(next: Screen) {
        _screen.value = next
        updateSeekSubscription()
    }

    private fun updateSeekSubscription() {
        val want = when (_screen.value) {
            is Screen.Challenges, is Screen.CreateChallenge, is Screen.Waiting -> true
            else -> false
        }
        if (want == seekSubscribed) return
        seekSubscribed = want
        graph.clear()
        if (want) {
            if (socketReady) socket.send(ChallengeWire.seekConnect())
        } else {
            socket.send(ChallengeWire.seekDisconnect())
        }
        publishChallenges()
    }

    private fun publishChallenges() {
        val cur = _challenges.value
        val all = graph.rows(store.userId, store.userRank)
        val shown = all.filter { cur.filter.matches(it) }
        _challenges.value = cur.copy(
            connected = socketReady && seekSubscribed,
            live = shown.filter { it.c.live },
            correspondence = shown.filter { !it.c.live },
            hiddenCount = all.size - shown.size,
            rengoHidden = graph.rengoCount(),
            myRank = store.userRank,
        )
    }

    private fun onSeekGraph(data: JsonElement) {
        if (!seekSubscribed) return
        val messages = Seek.parse(data)
        val me = store.userId

        val w = _waiting.value
        if (w != null) {
            val started = messages.firstOrNull { it is SeekMessage.Started && it.challengeId == w.challengeId }
            if (started != null) {
                onWaitingStarted((started as SeekMessage.Started).gameId ?: w.gameId)
                return
            }
            if (messages.any { it is SeekMessage.Remove && it.challengeId == w.challengeId }) scheduleGoneCheck(w)
        } else if (_screen.value is Screen.Challenges) {
            val acceptedMine = messages.any {
                it is SeekMessage.Started && graph[it.challengeId]?.userId == me
            }
            if (acceptedMine) say("Ваш вызов приняли — партия появится в «Мои партии»")
        }
        graph.apply(messages)
        publishChallenges()
    }

    private fun onNotification(data: JsonElement) {
        val rejected = ChallengeWire.parseOfferRejected(data) ?: return
        val w = _waiting.value ?: return
        if (rejected.first != null && rejected.first != w.gameId) return
        stopKeepalive()
        _waiting.value = w.copy(error = "Соперник отклонил вызов" + (rejected.second?.let { ": $it" } ?: ""))
    }

    /** Сервер сообщает о новой партии пользователя: если открыт список партий, обновляем его. */
    private fun onActiveGame() {
        if (_screen.value !is Screen.Games) return
        if (System.currentTimeMillis() - lastGamesLoadMs < 3000) return
        loadGames()
    }

    fun openChallenges() {
        _challenges.value = _challenges.value.copy(error = null, busyId = null)
        go(Screen.Challenges)
    }

    fun closeChallenges() {
        go(Screen.Games)
        loadGames()
    }

    fun setFilter(filter: ChallengeFilter) {
        store.challengeFilterBits = filter.toBits()
        _challenges.value = _challenges.value.copy(filter = filter)
        publishChallenges()
    }

    fun setTab(tab: Int) {
        store.challengeTab = tab
        _challenges.value = _challenges.value.copy(tab = tab)
    }

    fun dismissChallengesError() {
        _challenges.value = _challenges.value.copy(error = null)
    }

    /** Ответ на сбой запроса: при просроченном токене разлогиниваем, иначе возвращаем текст для показа. */
    private fun failText(e: Exception): String {
        if (e is ApiException && e.code == 401) {
            logout("Сессия истекла, войдите снова")
            return ""
        }
        return errorText(e)
    }

    fun acceptChallenge(id: Long) {
        val token = store.accessToken ?: return
        val challenge = graph[id] ?: return
        if (_challenges.value.busyId != null) return
        _challenges.value = _challenges.value.copy(busyId = id, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.acceptChallenge(token, id) }
                _challenges.value = _challenges.value.copy(busyId = null)
                openGame(challenge.gameId)
            } catch (e: Exception) {
                _challenges.value = _challenges.value.copy(busyId = null, error = failText(e))
            }
        }
    }

    /** Снять свой вызов из списка. */
    fun cancelChallenge(id: Long) {
        val token = store.accessToken ?: return
        if (_challenges.value.busyId != null) return
        _challenges.value = _challenges.value.copy(busyId = id, error = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.cancelChallenge(token, id) }
                graph.apply(listOf(SeekMessage.Remove(id)))
                _challenges.value = _challenges.value.copy(busyId = null)
                publishChallenges()
            } catch (e: ApiException) {
                if (e.code == 404) { // вызова уже нет — это и требовалось
                    graph.apply(listOf(SeekMessage.Remove(id)))
                    _challenges.value = _challenges.value.copy(busyId = null)
                    publishChallenges()
                } else {
                    _challenges.value = _challenges.value.copy(busyId = null, error = failText(e))
                }
            } catch (e: Exception) {
                _challenges.value = _challenges.value.copy(busyId = null, error = failText(e))
            }
        }
    }

    // ---- форма создания

    /** Форму можно открыть и со списка партий, и со списка вызовов; «Назад» возвращает туда, откуда пришли. */
    fun openCreate() {
        createFromGames = _screen.value is Screen.Games
        _create.value = _create.value.copy(error = null, busy = false, myRank = store.userRank)
        go(Screen.CreateChallenge)
    }

    fun backFromCreate() {
        if (createFromGames) {
            go(Screen.Games)
            loadGames()
        } else {
            go(Screen.Challenges)
        }
    }

    fun updateForm(change: (NewChallenge) -> NewChallenge) {
        val cur = _create.value
        _create.value = cur.copy(form = change(cur.form).normalized(), error = null)
    }

    /** Включить или выключить ограничение рангов; при включении предлагаем диапазон вокруг своего ранга. */
    fun setRestrictRank(on: Boolean) {
        val my = store.userRank
        updateForm {
            if (on) {
                it.copy(
                    restrictRank = true,
                    minRank = maxOf(Ranks.MIN, my - 3),
                    maxRank = minOf(Ranks.MAX, my + 3),
                )
            } else {
                it.copy(restrictRank = false)
            }
        }
    }

    fun submitChallenge() {
        val token = store.accessToken ?: return
        val cur = _create.value
        if (cur.busy) return
        val form = cur.form.normalized()
        val problem = form.problem()
        if (problem != null) {
            _create.value = cur.copy(form = form, error = problem)
            return
        }
        _create.value = cur.copy(form = form, busy = true, error = null)
        viewModelScope.launch {
            try {
                val opponent = form.opponent.trim()
                val created = withContext(Dispatchers.IO) {
                    val playerId = if (opponent.isEmpty()) {
                        null
                    } else {
                        api.findPlayer(token, opponent)?.id ?: throw ApiException(0, "Игрок «$opponent» не найден")
                    }
                    api.createChallenge(token, form.requestBody(), playerId)
                }
                store.challengeForm = form.encode()
                // Имя соперника не запоминаем: следующий вызов по умолчанию открытый
                _create.value = _create.value.copy(busy = false, form = _create.value.form.copy(opponent = ""))
                when {
                    form.live -> startWaiting(form, created, opponent.ifEmpty { null })
                    opponent.isEmpty() -> {
                        say("Вызов создан и виден в списке, пока его кто-нибудь не примет")
                        go(Screen.Challenges)
                    }
                    else -> {
                        say("Вызов отправлен игроку $opponent")
                        go(Screen.Challenges)
                    }
                }
            } catch (e: Exception) {
                _create.value = _create.value.copy(busy = false, error = failText(e))
            }
        }
    }

    // ---- ожидание соперника

    private fun startWaiting(form: NewChallenge, created: CreatedChallenge, opponent: String?) {
        stopKeepalive()
        goneJob?.cancel()
        waitingStartedMs = System.currentTimeMillis()
        _waiting.value = WaitingUi(created.challengeId, created.gameId, form.summary(), opponent)
        go(Screen.Waiting)
        socket.send(Wire.gameConnect(created.gameId))
        // Пока вызов быстрой партии ждёт соперника, сервер требует раз в секунду подтверждать, что мы здесь.
        keepaliveJob = viewModelScope.launch {
            while (true) {
                val w = _waiting.value ?: break
                if (w.error != null) break
                socket.send(ChallengeWire.keepalive(w.challengeId, w.gameId))
                _waiting.value = w.copy(
                    seconds = ((System.currentTimeMillis() - waitingStartedMs) / 1000).toInt(),
                    connected = socketReady,
                )
                delay(1000)
            }
        }
    }

    private fun stopKeepalive() {
        keepaliveJob?.cancel()
        keepaliveJob = null
    }

    /** Вызов исчез из списка: если партия сразу не началась, значит, сервер его снял. */
    private fun scheduleGoneCheck(w: WaitingUi) {
        goneJob?.cancel()
        goneJob = viewModelScope.launch {
            delay(3000)
            val cur = _waiting.value
            if (cur != null && cur.challengeId == w.challengeId && cur.error == null) {
                stopKeepalive()
                _waiting.value = cur.copy(error = "Сервер снял вызов: его отменили или пропала связь. Создайте вызов заново.")
            }
        }
    }

    private fun onWaitingStarted(gameId: Long) {
        stopKeepalive()
        goneJob?.cancel()
        _waiting.value = null
        openGame(gameId)
    }

    /** Отмена ожидания (кнопка или «Назад»): снимаем вызов и возвращаемся к списку. */
    fun cancelWaiting() {
        val w = _waiting.value ?: return
        stopKeepalive()
        goneJob?.cancel()
        _waiting.value = null
        socket.send(Wire.gameDisconnect(w.gameId))
        go(Screen.Challenges)
        val token = store.accessToken ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.cancelChallenge(token, w.challengeId) }
            } catch (e: ApiException) {
                if (e.code != 404) {
                    _challenges.value = _challenges.value.copy(error = "Не удалось снять вызов: ${failText(e)}")
                }
            } catch (e: Exception) {
                _challenges.value = _challenges.value.copy(error = "Не удалось снять вызов: ${failText(e)}")
            }
        }
    }

    // ------------------------------------------------------------------ снимок для интерфейса

    private fun publish() {
        val s = session ?: return
        val d = s.data
        if (d == null) {
            _game.value = GameUi(
                gameId = s.gameId,
                status = if (socketReady) "Загрузка партии…" else "Подключение к серверу…",
            )
            return
        }
        val me = s.myColor(store.userId)
        val now = System.currentTimeMillis()
        val myTurn = s.isMyTurn(store.userId)
        val winner = when (d.winnerId) {
            null -> null
            d.black?.id -> d.black?.name
            d.white?.id -> d.white?.name
            else -> null
        }
        val status = when {
            !socketReady -> "Нет соединения, переподключаюсь…"
            s.phase == "finished" ->
                "Партия окончена" + (s.outcome?.let { ": $it" } ?: "") + (winner?.let { ". Победил $it" } ?: "")
            s.phase == "stone removal" ->
                if (me != null) "Подсчёт: нажимайте на мёртвые камни, затем «Принять»" else "Идёт подсчёт"
            s.phase != "play" -> "Фаза: ${s.phase}"
            me == null -> "Вы наблюдаете за партией"
            awaitingMove -> "Отправляю ход…"
            myTurn -> "Ваш ход"
            else -> "Ход соперника"
        }
        // Показана не текущая позиция партии, а история или вариант: доска берётся из дерева ходов
        val t = s.tree
        val viewing = t != null && !t.live
        val analysis = t?.analysis ?: false
        val board = if (t != null && viewing) t.boardAt() else s.board
        _game.value = GameUi(
            gameId = s.gameId,
            loaded = true,
            title = d.name,
            width = d.width,
            height = d.height,
            cells = board.snapshot(),
            lastMove = board.lastMove,
            removed = if (viewing) emptySet() else s.removed,
            pending = if (myTurn && !viewing) pending else -1,
            blackName = d.black?.name ?: "?",
            blackRank = Wire.rankLabel(d.black?.rank),
            whiteName = d.white?.name ?: "?",
            whiteRank = Wire.rankLabel(d.white?.rank),
            blackCaptures = board.captures[0],
            whiteCaptures = board.captures[1],
            blackClock = clockText(s, Stone.BLACK, now),
            whiteClock = clockText(s, Stone.WHITE, now),
            toPlay = s.toPlay,
            myColor = me,
            phase = s.phase,
            moveCount = s.moveCount,
            status = status,
            canMove = socketReady && myTurn && !awaitingMove && !viewing,
            yourTurn = socketReady && myTurn,
            canRemove = socketReady && s.phase == "stone removal" && me != null && !viewing,
            viewMove = t?.cursor?.number ?: s.moveCount,
            lineLength = t?.lineLength() ?: s.moveCount,
            trunkLength = t?.trunkLength ?: s.moveCount,
            live = !viewing,
            analysis = analysis,
            canAnalyze = analysisAllowed(s),
            inVariation = t != null && !t.cursor.trunk,
            canPrev = t?.hasPrev ?: false,
            canNext = t?.hasNext ?: false,
            canDelete = t?.canDeleteBranch ?: false,
            hasVariations = t?.hasVariations() ?: false,
            analysisColor = t?.colorToPlay() ?: s.toPlay,
            tool = tool,
            marks = if (t != null && analysis) t.marks().toMap() else emptyMap(),
            layout = if (t != null && analysis) t.layout() else null,
            autoplaying = autoplaying,
            showTree = treeOpen && t != null,
            outline = if (treeOpen && t != null) t.outline() else emptyList(),
        )
    }

    private fun clockText(s: GameSession, color: Stone, now: Long): String? {
        val pc = s.playerClock(color) ?: return null
        val main = s.remainingSeconds(color, now) ?: return null
        val shown = if (main <= 0.0 && pc.periodTime != null) pc.periodTime!! else main
        val total = shown.toLong()
        val text = if (total >= 3600) {
            "%d:%02d:%02d".format(total / 3600, (total / 60) % 60, total % 60)
        } else {
            "%d:%02d".format(total / 60, total % 60)
        }
        val periods = pc.periods
        return if (periods != null && periods > 0) "$text (${periods}п)" else text
    }

    override fun onCleared() {
        socket.release()
        super.onCleared()
    }
}
