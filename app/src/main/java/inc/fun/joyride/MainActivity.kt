package inc.`fun`.joyride

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.app.StatusBarManager
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.animation.DecelerateInterpolator
import android.widget.*
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsClient
import inc.`fun`.joyride.art.*
import inc.`fun`.joyride.skydive.SkydiveForeground
import inc.`fun`.joyride.skydive.SkydiveWindows
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.net.UnknownHostException

class MainActivity : HouseHost() {
    private enum class Page { WELCOME, SIGN_IN, ACCESS, HOME }
    private val login by lazy { ChatLogin(applicationContext) }
    private val setup by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    private val live get() = SkydiveForeground.active != null
    private val connected get() = SkydiveWindows.instance != null
    private val controls by lazy { ComponentName(this, SkydiveWindows::class.java) }
    private val accessGuide = AccessGuide.current()
    // A service can still be enabled while Android is rebinding it after an update.
    private val controlsEnabled get() = connected || isServiceEnabled(contentResolver, controls) ||
        getSystemService(AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { ComponentName.unflattenFromString(it.id) == controls } == true
    private val controlsWait = ControlsWait()
    private val main = Handler(Looper.getMainLooper())
    private val reconnectTimeout = Runnable { refresh() }
    private val back = OnBackInvokedCallback { goBack() }
    private lateinit var container: ScrollView
    private lateinit var pages: FrameLayout
    private val current get() = pages.getChildAt(pages.childCount - 1)
    private lateinit var page: Page
    private var unwrapped = false
    private var awaitingLogin = false
    private enum class AccessStep { INTRO, GUIDE, RETRY }
    private var accessStep = AccessStep.INTRO
    private var accessDenied = false
    private var widgetStart = false
    private var offerWidget = false
    private var pendingStart = false
    private var house: LinearLayout? = null
    private var dialog: AlertDialog? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        container = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            setOnApplyWindowInsetsListener { v, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                val pad = ((windowManager.currentWindowMetrics.bounds.width() - safe.left - safe.right - dp(520)) / 2).coerceAtLeast(0)
                v.setPadding(safe.left + pad, safe.top, safe.right + pad, safe.bottom)
                insets
            }
        }
        pages = FrameLayout(this)
        container.addView(pages, MATCH_PARENT, MATCH_PARENT)
        setContentView(container)
        unwrapped = state?.getBoolean("unwrapped") == true
        awaitingLogin = state?.getBoolean("awaitingLogin") ?: signing
        accessStep = state?.getString("accessStep")?.let(AccessStep::valueOf) ?: AccessStep.INTRO
        pendingStart = state?.getBoolean("pendingStart") == true
        controlsWait.deadline = state?.getLong("controlsDeadline") ?: 0L
        accessDenied = state?.getBoolean("accessDenied") == true
        widgetStart = state?.getBoolean("widgetStart") ?: isWidgetStart(intent)
        if(state==null) reminderSection(intent)
        val saved = state?.getString("page")?.let(Page::valueOf)
        show(when {
            live -> Page.HOME
            saved != null -> saved
            !setup.getBoolean("welcomed", false) -> Page.WELCOME
            !login.signedIn && (signing || login.hasPendingDevice) -> Page.SIGN_IN
            else -> Page.HOME
        })
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("page", page.name)
        out.putBoolean("unwrapped", (current as? WelcomeView)?.unwrapped ?: unwrapped)
        out.putBoolean("awaitingLogin", awaitingLogin)
        out.putString("accessStep", accessStep.name)
        out.putBoolean("accessDenied", accessDenied)
        out.putBoolean("widgetStart", widgetStart)
        out.putBoolean("pendingStart", pendingStart)
        out.putLong("controlsDeadline", controlsWait.deadline)
    }

    private fun show(next: Page, rebuild: Boolean = false) {
        if (::page.isInitialized && page == next && !rebuild) return
        offerWidget = false
        page = next
        val intro = (current as? WelcomeView)?.takeIf {
            next == Page.SIGN_IN && it.width > 0 && ValueAnimator.areAnimatorsEnabled()
        }
        if (intro == null) pages.removeAllViews()
        val screen = when (next) {
            Page.WELCOME -> WelcomeView(this, unwrapped) {
                unwrapped = true
                setup.edit().putBoolean("welcomed", true).apply()
                show(Page.HOME)
            }
            Page.SIGN_IN -> SetupView(this, false, ::goBack, ::loginAction) {}
            Page.ACCESS -> SetupView(this, true, ::goBack, ::enableAccess, ::skip)
            Page.HOME -> HomeView(this, {
                if (live) SkydiveForeground.active?.end() else startVoice()
            }, ::options)
        }
        house = if (next == Page.HOME) createHouse(container, ::startVoice, ::options).also {
            it.visibility = View.GONE
            pages.addView(it, MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        } else null
        pages.addView(screen, MATCH_PARENT, MATCH_PARENT)
        if (intro != null) {
            // Cover the greeting in place. Joy stays at his final pose until the new page passes.
            intro.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            screen.setBackgroundColor(getColor(R.color.canvas))
            screen.translationX = intro.width.toFloat()
            screen.animate().translationX(0f).setDuration(300).setInterpolator(DecelerateInterpolator())
                .withEndAction { pages.removeView(intro) }.start()
        }
        container.scrollTo(0, 0)
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
        if (next == Page.SIGN_IN || next == Page.ACCESS)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back)
        refresh()
    }

    private fun goBack() {
        if (deviceJob != null) {
            if (!finishingLogin && deviceCode != null) deviceJob?.cancel()
            return
        }
        when (page) {
            Page.SIGN_IN -> { if (!signing) { awaitingLogin=false; show(Page.HOME) } else cancelCallback?.invoke() }
            Page.ACCESS -> {
                if (accessStep != AccessStep.INTRO && controlsEnabled) return finishSetup()
                when (accessStep) {
                    AccessStep.RETRY -> showAccessGuide()
                    AccessStep.GUIDE -> {
                        accessStep = AccessStep.INTRO
                        show(Page.ACCESS, rebuild = true)
                    }
                    AccessStep.INTRO -> if (pendingStart) skip() else show(Page.SIGN_IN)
                }
            }
            else -> Unit
        }
    }

    private fun refresh() {
        if (connected && (message == getString(R.string.controls_disconnected) ||
                message == getString(R.string.controls_timeout))) message = ""
        if (page == Page.HOME && denialPending && !live) {
            denialPending = false
            accessDenied = true
            widgetStart = false
            pendingStart = false
            controlsWait.deadline = 0L
            awaitingLogin = false
            signInError = null
            offerWidget = false
        }
        if (page == Page.SIGN_IN && awaitingLogin && login.signedIn) {
            awaitingLogin = false
            return show(if (controlsEnabled) Page.HOME else Page.ACCESS)
        }
        if (page == Page.ACCESS && !login.signedIn && !live) {
            pendingStart = false
            controlsWait.deadline = 0L
            return show(Page.SIGN_IN)
        }
        if (page == Page.ACCESS && (accessStep != AccessStep.INTRO || pendingStart) && controlsEnabled) return finishSetup()
        if (page == Page.HOME || (page == Page.SIGN_IN && deviceCode != null))
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        when (val view = current) {
            is SetupView -> if (page == Page.SIGN_IN) {
                val title = "我由 ChatGPT 提供支持"
                if (deviceJob != null) {
                    val code = deviceCode
                    if (finishingLogin) view.show(title, "正在保存登录状态", "正在完成授权…", busy = true)
                    else if (code == null) view.show(title, "正在联系 OpenAI", "正在获取设备码…", busy = true)
                    else view.show("设备码  $code",
                        "仅在 auth.openai.com/codex/device 输入此码。授权后切回 Penny Ride，应用会自动检查结果。请勿分享设备码。",
                        "打开 OpenAI 授权页")
                    view.secondary(if (finishingLogin || code == null) null else "取消设备授权") { deviceJob?.cancel() }
                    return
                }
                if (finishingLogin) view.show(title, getString(R.string.sharing_notice), "正在完成登录…", busy = true)
                else if (signing) view.show(title, "完成浏览器授权后请返回。若网页提示会话失效，请改用设备码。",
                    if (!canRestart) "正在打开登录页…" else "在浏览器中重试", busy = !canRestart)
                else view.show(title,
                    signInError ?: getString(R.string.sharing_notice),
                    if (login.signedIn) "继续" else "使用 ChatGPT 登录")
                if (!login.signedIn && (!signing || canRestart))
                    view.secondary("使用设备码登录") { explainDevice() }
            } else {
                val title = "我可以帮你操作应用"
                val controls = getString(R.string.controls_name)
                if (controlsEnabled) view.show(title, "你可以随时在「无障碍」中关闭「$controls」。", "继续")
                else if (accessStep != AccessStep.INTRO)
                    view.showAccessHelp(accessStep == AccessStep.RETRY, ::openAppInfo, ::showAccessGuide, accessGuide)
                else if (pendingStart && setup.getBoolean("controls_connected", false))
                    view.show("无障碍服务未连接", getString(R.string.controls_restore),
                        getString(R.string.open_accessibility), canSkip = true)
                else view.show(title, getString(R.string.enable_controls, controls),
                    "开启无障碍控制", canSkip = true)
            }
            is HomeView -> {
                if ((accessDenied || awaitingLogin) && !live) {
                    if (signing || (accessDenied && (!awaitingLogin || signInError != null))) {
                        house?.visibility = View.GONE
                        view.visibility = View.VISIBLE
                        container.scrollTo(0,0)
                        return view.showAccount(signing, finishingLogin, canRestart, signInError, ::signIn)
                    }
                    message = signInError.orEmpty()
                    awaitingLogin = false
                    accessDenied = false
                }
                if (controlsWait.deadline != 0L && visible.value === this) {
                    main.removeCallbacks(reconnectTimeout)
                    val now = SystemClock.uptimeMillis()
                    when (controlsWait.advance(now, connected, controlsEnabled)) {
                        ControlsWait.Result.ENABLE -> return show(Page.ACCESS)
                        ControlsWait.Result.WAIT -> main.postAtTime(reconnectTimeout,
                            if (now < controlsWait.nextCheck) controlsWait.nextCheck else controlsWait.deadline)
                        ControlsWait.Result.READY -> requestVoicePermissions()
                        ControlsWait.Result.TIMEOUT -> {
                            pendingStart = false
                            message = getString(R.string.controls_timeout)
                        }
                        ControlsWait.Result.IDLE -> Unit
                    }
                }
                if (!widgetStart && !live && !pendingStart && message.isEmpty() && visible.value === this) {
                    offerWidget = offerWidget || StartWidget.takeOffer(this, setup)
                }
                val status = when {
                    controlsWait.deadline != 0L -> getString(R.string.controls_wait)
                    !live && !pendingStart && !offerWidget && message.isEmpty() && connected ->
                        getString(R.string.controls_ready)
                    else -> message
                }
                if (live || pendingStart) {
                    closeSheets()
                    house?.visibility = View.GONE
                    view.visibility = View.VISIBLE
                    container.scrollTo(0,0)
                    view.show(live, pendingStart, status)
                } else {
                    view.visibility = View.GONE
                    house?.visibility = View.VISIBLE
                    updateHouse(status, if (offerWidget) ::addWidget else null)
                }
            }
        }
    }

    private fun openSignIn(uri: Uri, external: Boolean): Boolean {
        val browser = CustomTabsClient.getPackageName(this, listOf("com.android.chrome"))
        if (!external && browser != null) {
            val tab = CustomTabsIntent.Builder()
                .setEphemeralBrowsingEnabled(true)
                .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                .setSendToExternalDefaultHandlerEnabled(false)
                .build()
            tab.intent.setPackage(browser)
            try {
                tab.launchUrl(this, uri)
                android.util.Log.i("PennyAuth", "browser_tab")
                return false
            } catch (_: ActivityNotFoundException) {
                // Browser capabilities may have changed.
            }
        }
        // Resolve a general web browser rather than handing authorization to a deep-link handler.
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        val candidates = packageManager.queryIntentActivities(Intent(intent).setData(Uri.parse("https://example.invalid/")), PackageManager.ResolveInfoFlags.of(0L))
            .filter { it.activityInfo.exported }
            .map { it.activityInfo.packageName }.distinct()
        val preferred = listOfNotNull("com.android.chrome", browser).firstOrNull { it in candidates }
        val target = preferred ?: candidates.singleOrNull()
        if (target != null) startActivity(intent.setPackage(target))
        else if (candidates.isNotEmpty()) {
            val options = candidates.map { Intent(intent).setPackage(it) }
            startActivity(Intent.createChooser(options.first(), null)
                .putExtra(Intent.EXTRA_INITIAL_INTENTS, options.drop(1).toTypedArray()))
        } else throw ActivityNotFoundException()
        android.util.Log.i("PennyAuth", "external_browser")
        return false
    }

    private fun loginAction() {
        if (deviceJob == null) return signIn()
        if (deviceCode == null || finishingLogin) return
        try {
            openSignIn(Uri.parse(DeviceFlow.VERIFY), true)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "请在其他浏览器访问 auth.openai.com/codex/device", Toast.LENGTH_LONG).show()
        }
    }

    private fun explainDevice() {
        if (deviceJob != null || finishingLogin || dialog?.isShowing == true) return
        dialog = AlertDialog.Builder(this)
            .setTitle("用设备码连接 ChatGPT")
            .setMessage("Penny Ride 是第三方应用，使用 Codex 的登录客户端。授权页可能显示 Codex。仅在你主动发起且信任此应用时继续。\n\n账号需支持设备码登录。可以使用手机或电脑打开官方页面，无需把设备码发送给任何人。")
            .setNegativeButton("取消", null)
            .setPositiveButton("获取设备码") { _, _ ->
                if (signing && canRestart) {
                    switchToDevice = true
                    restartRequested = true
                    cancelCallback?.invoke()
                    refresh()
                } else if (!signing && !login.signedIn) startDevice(false)
            }.show()
    }

    private fun startDevice(resume: Boolean) {
        if (signing || page != Page.SIGN_IN || login.signedIn) return
        val auth = login
        signing = true
        awaitingLogin = true
        signInError = null
        deviceJob = loginScope.launch(Dispatchers.Main, start = CoroutineStart.LAZY) {
            val failure = runCatching {
                withContext(Dispatchers.IO) { auth.deviceLogin(resume, present = { code ->
                    withContext(Dispatchers.Main) {
                        android.util.Log.i("PennyAuth", "device_pending")
                        deviceCode = code
                        visible.value?.refresh()
                    }
                }, foreground = {
                    visible.filterNotNull().first()
                }, finishing = {
                    withContext(Dispatchers.Main) {
                        android.util.Log.i("PennyAuth", "device_approved")
                        finishingLogin = true
                        deviceCode = null
                        visible.value?.refresh()
                    }
                }) }
            }.exceptionOrNull()
            withContext(NonCancellable + Dispatchers.Main) {
                deviceCode = null
                deviceJob = null
                signing = false
                finishingLogin = false
                android.util.Log.i("PennyAuth", when (failure) {
                    null -> "session_saved"
                    is CancellationException -> "device_cancelled"
                    is DeviceFlow.Expired -> "device_expired"
                    is DeviceFlow.InvalidProof -> "device_invalid_proof"
                    is ChatLogin.ExchangeFailed -> "exchange_failed"
                    else -> "device_failed"
                })
                signInError = when (failure) {
                    null, is CancellationException -> null
                    is DeviceFlow.Expired -> "设备码已过期，未建立登录会话。"
                    is DeviceFlow.InvalidProof -> "授权响应验证失败，已停止登录。"
                    is DeviceFlow.Failed -> "设备授权不可用（错误码 ${failure.status}）。请确认账号或工作区允许设备码登录。"
                    is ChatLogin.ExchangeFailed -> "设备已授权，但未能获取登录凭证（错误码 ${failure.status}）。"
                    else -> "设备授权未完成，请检查网络或使用浏览器登录。"
                }
                visible.value?.refresh()
            }
        }
        deviceJob?.start()
        refresh()
    }

    private fun signIn() {
        val switching = page == Page.HOME
        if (!switching && login.signedIn) return show(if (controlsEnabled) Page.HOME else Page.ACCESS)
        awaitingLogin = true
        if (signing) {
            val close = cancelCallback ?: return
            if (restartRequested) return
            restartRequested = true
            close()
            refresh()
            return
        }
        val external = useBrowser || signInError != null
        useBrowser = false
        signing = true
        signInError = null
        refresh()
        val auth = login
        // ColorOS can defer both socket timeouts and Handler callbacks until after
        // Android's shortService deadline. Keep this one-shot listener process-local.
        loginScope.launch {
            val failure = runCatching {
                auth.login(switching = switching, openBrowser = { uri, cancel ->
                    withContext(Dispatchers.Main) {
                        val activity = awaitActivity()
                        cancelCallback = cancel
                        activity.openSignIn(uri, external)
                    }
                }, awaitReturn = {
                    withContext(Dispatchers.Main) {
                        cancelCallback = null
                        finishingLogin = true
                        visible.value?.refresh()
                        awaitActivity()
                        Unit
                    }
                })
            }.exceptionOrNull()
            withContext(Dispatchers.Main) {
                cancelCallback = null
                signing = false
                finishingLogin = false
                // The previous socket is now closed. A valid racing callback wins over retry.
                if (restartRequested) {
                    restartRequested = false
                    val device = switchToDevice
                    switchToDevice = false
                    if (device && failure != null && visible.value?.page == Page.SIGN_IN) {
                        visible.value?.startDevice(false)
                        return@withContext
                    }
                    if (failure != null) {
                        useBrowser = true
                        val active = visible.value
                        if (active != null && active.page in listOf(Page.SIGN_IN, Page.HOME)) {
                            active.signIn()
                            return@withContext
                        }
                    }
                }
                signInError = when (failure) {
                    null -> null
                    is ActivityNotFoundException -> "请先安装可用的浏览器。"
                    is ChatLogin.Denied -> "登录未完成，请重试。"
                    is UnknownHostException -> "无法连接 OpenAI，请检查网络后重试。"
                    is TimeoutCancellationException, is java.net.SocketTimeoutException -> "登录超时，请重试。"
                    is ChatLogin.ExchangeFailed -> "OpenAI 未能完成登录（错误码 ${failure.status}），请重试。"
                    else -> "登录未完成，请检查浏览器或改用设备码登录。"
                }
                android.util.Log.i("PennyAuth", when (failure) {
                    null -> "session_saved"
                    is ChatLogin.Denied -> "denied_or_restarted"
                    is ChatLogin.ExchangeFailed -> "exchange_failed"
                    is java.net.SocketTimeoutException, is TimeoutCancellationException -> "timeout"
                    else -> "other_failure"
                })
                visible.value?.refresh()
            }
        }
    }

    private fun showAccessGuide() {
        accessStep = AccessStep.GUIDE
        refresh()
    }

    private fun openAppInfo() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            accessStep = AccessStep.RETRY
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "长按 Penny Ride 图标，再点「应用信息」。", Toast.LENGTH_LONG).show()
        }
    }

    private fun enableAccess() {
        if (controlsEnabled) return finishSetup()
        try {
            // Stock Settings scrolls to and highlights this preference. Other Settings apps can ignore it.
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", controls.flattenToString()))
            accessStep = AccessStep.GUIDE
            val hint = if (accessGuide == AccessGuide.ANDROID) R.string.controls_hint else R.string.galaxy_hint
            Toast.makeText(this, getString(hint, getString(R.string.controls_name)),
                Toast.LENGTH_LONG).show()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "请在系统设置中打开「无障碍」。", Toast.LENGTH_LONG).show()
        }
    }

    private fun skip() {
        pendingStart = false
        finishSetup()
    }

    private fun finishSetup() {
        accessStep = AccessStep.INTRO
        setup.edit().putBoolean("finished", true).apply()
        val resumeStart = pendingStart
        pendingStart = false
        show(Page.HOME)
        if (resumeStart) startVoice()
    }

    private fun addWidget() {
        offerWidget = false
        refresh()
        if (!StartWidget.requestPin(this, setup)) {
            dialog = AlertDialog.Builder(this).setTitle(R.string.add_widget).setMessage(R.string.manual_widget)
                .setPositiveButton("确定", null).show()
        }
    }

    private fun addTile() {
        val manager = getSystemService(StatusBarManager::class.java)
        if (manager == null) {
            Toast.makeText(this, R.string.manual_tile, Toast.LENGTH_LONG).show()
            return
        }
        manager.requestAddTileService(
            ComponentName(this, StartTile::class.java),
            getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.notification_cursor),
            mainExecutor
        ) { result ->
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> Unit
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                    Toast.makeText(this, R.string.tile_already_added, Toast.LENGTH_SHORT).show()
                else -> Toast.makeText(this, R.string.manual_tile, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun chooseSessionLimit() {
        val limit = SessionLimit(this)
        val labels = limit.choices.map {
            resources.getQuantityString(R.plurals.session_minutes, it, it)
        }.toTypedArray()
        pick(getString(R.string.session_limit),labels.toList(),limit.choices.indexOf(limit.minutes)){
            limit.minutes=limit.choices[it]
        }
    }

    private fun options(@Suppress("UNUSED_PARAMETER") anchor: View) {
        if (pendingStart || signing) return
        val session=SkydiveForeground.active
        if(session!=null) {
            val muted=session.muted ?: return
            pick("语音会话",listOf(getString(if(muted) R.string.unmute_microphone else R.string.mute_microphone))){
                if(SkydiveForeground.active===session) session.setMicrophoneMuted(!muted)
            }
            return
        }
        val menu=linkedMapOf<String,()->Unit>()
        menu["AI 模式 · "+ai.mode.label]={selectAI{show(Page.HOME,rebuild=true)}}
        menu[getString(R.string.session_limit)]=::chooseSessionLimit
        menu[getString(R.string.add_widget)]=::addWidget
        menu[getString(R.string.add_tile)]=::addTile
        if(applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
            menu[getString(R.string.replay_setup)]={unwrapped=false;show(Page.WELCOME)}
        if(!login.signedIn) menu["使用 ChatGPT 登录"]={show(Page.SIGN_IN)}
        else {
            if(!accessDenied) menu[getString(R.string.switch_account)]={signIn()}
            else menu["返回小屋"]={accessDenied=false;refresh()}
            menu[getString(R.string.sign_out)]={
                confirm("退出登录？","本机的小屋记录和提醒会保留。","退出登录"){
                    accessDenied=false
                    awaitingLogin=false
                    login.signOut()
                    setup.edit().remove("finished").apply()
                    message=""
                    show(Page.HOME,rebuild=true)
                }
            }
        }
        pick("Penny Ride",menu.keys.toList()){menu.values.elementAt(it).invoke()}
    }

    private fun startVoice() {
        if (page != Page.HOME || accessDenied || signing || live || pendingStart) return
        offerWidget = false
        message = ""
        if(ai.mode!=AiMode.CHAT)return customTask{show(Page.HOME,rebuild=true)}
        if (!login.signedIn) return show(Page.SIGN_IN)
        pendingStart = true
        controlsWait.begin(SystemClock.uptimeMillis())
        refresh()
    }

    private fun requestVoicePermissions() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MICROPHONE)
        else share()
    }

    private fun share() {
        val manager = getSystemService(MediaProjectionManager::class.java)!!
        val prompt = if (Build.VERSION.SDK_INT >= 34) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        startActivityForResult(prompt, SCREEN)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, names, grants)
        if (code != MICROPHONE || !pendingStart) return
        if (grants.firstOrNull() == PackageManager.PERMISSION_GRANTED) share()
        else {
            pendingStart = false
            message = "请允许使用麦克风，以便开始语音会话。"
            refresh()
        }
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code, result, data)
        if (code != SCREEN || !pendingStart) return
        pendingStart = false
        if (result == RESULT_OK && data != null && login.signedIn && !live) {
            if (!connected) message = getString(R.string.controls_disconnected)
            else startForegroundService(Intent(this, SkydiveForeground::class.java)
                .putExtra("projection", data).putExtra("task", ""))
        }
        refresh()
    }

    // Only the private widget alias may request Start. Recents and ordinary launches just open the UI.
    private fun isWidgetStart(source: Intent) = source.component?.className == "$packageName.WidgetStart" &&
        source.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    private fun reminderSection(source:Intent) {
        if (source.action == "app.pennyride.android.HOUSE_REMINDER" && !live && !pendingStart)
            section = source.getIntExtra("section",0).coerceIn(0,2)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        widgetStart = isWidgetStart(intent)
        reminderSection(intent)
    }

    override fun onResume() {
        super.onResume()
        visible.value = this
        if (page == Page.SIGN_IN && !signing && login.hasPendingDevice) startDevice(true)
        refresh()
        if (widgetStart) {
            widgetStart = false
            if (page == Page.HOME && !live && !pendingStart) {
                dialog?.dismiss()
                startVoice()
            }
        }
    }

    override fun onPause() {
        main.removeCallbacks(reconnectTimeout)
        dismissChoices()
        offerWidget = false
        visible.compareAndSet(this, null)
        super.onPause()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    companion object {
        internal fun isServiceEnabled(resolver: ContentResolver, service: ComponentName): Boolean {
            val enabled = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return enabled?.split(':')?.any { ComponentName.unflattenFromString(it) == service } == true
        }

        private const val MICROPHONE = 1
        private const val SCREEN = 2
        private val visible = MutableStateFlow<MainActivity?>(null)
        private val loginScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("ChatGPT sign-in"))
        private const val RETURN_TIMEOUT_MS = 180_000L
        private suspend fun awaitActivity() = withTimeout(RETURN_TIMEOUT_MS) { visible.filterNotNull().first() }

        private var finishingLogin = false
        private var deviceJob: Job? = null
        private var deviceCode: String? = null
        private var switchToDevice = false
        private var signing = false
        private var restartRequested = false
        private var useBrowser = false
        private val canRestart get() = cancelCallback != null && !restartRequested
        private var cancelCallback: (() -> Unit)? = null
        private var signInError: String? = null
        private var message = ""
        private var denialPending = false

        internal fun skydiveDenied() {
            denialPending = true
            update("")
        }

        fun update(text: String? = null) {
            if (text != null) message = text
            visible.value?.refresh()
        }
    }
}
