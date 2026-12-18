package com.quang.familyhealth

import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.quang.familyhealth.data.LocalRepository
import com.quang.familyhealth.model.Account
import com.quang.familyhealth.model.AppScreen
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Esp32ConnState
import com.quang.familyhealth.model.Esp32DirectStatus
import com.quang.familyhealth.model.Esp32Connection
import com.quang.familyhealth.model.IotMeasurement
import com.quang.familyhealth.model.IotMetric
import com.quang.familyhealth.model.canConnectEsp32
import com.quang.familyhealth.model.esp32Connection
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.network.Esp32HttpClient
import com.quang.familyhealth.ui.components.UiTheme
import com.quang.familyhealth.ui.screens.AccountDialogs
import com.quang.familyhealth.ui.screens.GmailDialog
import com.quang.familyhealth.ui.screens.AccountsScreen
import com.quang.familyhealth.ui.screens.AdminDashboardScreen
import com.quang.familyhealth.ui.screens.AlertDetailScreen
import com.quang.familyhealth.ui.screens.AlertsScreen
import com.quang.familyhealth.ui.screens.AppDialogs
import com.quang.familyhealth.ui.screens.BmiCalculatorScreen
import com.quang.familyhealth.ui.screens.ChartsScreen
import com.quang.familyhealth.ui.screens.DevicesScreen
import com.quang.familyhealth.ui.screens.HealthGuideScreen
import com.quang.familyhealth.ui.screens.HealthStatsScreen
import com.quang.familyhealth.ui.screens.HistoryScreen
import com.quang.familyhealth.ui.screens.HomeDashboardScreen
import com.quang.familyhealth.ui.screens.LoginScreen
import com.quang.familyhealth.ui.screens.MeasurementDetailScreen
import com.quang.familyhealth.ui.screens.MemberDetailScreen
import com.quang.familyhealth.ui.screens.MemberFormScreen
import com.quang.familyhealth.ui.screens.MembersScreen
import com.quang.familyhealth.ui.screens.RecordMeasurementScreen
import com.quang.familyhealth.ui.screens.SettingsScreen
import com.quang.familyhealth.ui.screens.StorageBackupScreen
import com.quang.familyhealth.ui.screens.ThresholdSettingsScreen
import com.quang.familyhealth.ui.screens.TrendCompareScreen
import java.util.concurrent.Executors

/**
 * Activity chính điều phối toàn bộ ứng dụng Sức khỏe Gia đình (Android Native Kotlin).
 * - Quản lý trạng thái đăng nhập, phân quyền Admin / User, điều hướng giữa 9 màn hình chính.
 * - Lưu trữ dữ liệu bền vững qua [LocalRepository].
 * - Chạy bộ lắng nghe tự động đọc dữ liệu từ mạch ESP32 mỗi 1.5 giây qua HTTP.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var repo: LocalRepository
    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()
    private val serverSyncExecutor = Executors.newSingleThreadExecutor()

    // Trạng thái ứng dụng
    private var currentAccount: Account? = null
    private var currentScreen: AppScreen = AppScreen.HOME
    private var isRegisterMode: Boolean = false
    private var selectedRegisterRole: Role = Role.USER
    private var loginError: String? = null
    private var loginEmail: String? = null
    private var loginNotice: String? = null
    private var authenticating = false
    private var serverStatusBanner: String? = null
    private var isServerPullInFlight: Boolean = false

    private var selectedMemberId: Long = 1L
    private var selectedMeasurementId: Long? = null
    private var memberFormDraft: MemberFormScreen.Draft? = null
    private var previousScreen: AppScreen = AppScreen.HOME
    private var searchQuery: String = ""
    private var historyMemberFilter: Long? = null
    private var chartMetric: String = "BMI"
    private var chartDays: Int = 7
    private var alertsRead: Boolean = false
    private var highlightedDeviceKey: Device? = null

    // Trạng thái kết nối trực tiếp & phiên đo từng chỉ số ESP32
    private var esp32Host: String = ""
    private var esp32HostDraft: String = ""
    private var esp32FamilyCode: String? = null
    private var lastSyncedDeviceId: String? = null
    private val expireDeviceStatus = Runnable { renderIfSafe() }
    private var esp32Status: Esp32DirectStatus = Esp32DirectStatus()
    private var lastEsp32SyncAt: Long = 0L
    private var isPollingRequestInFlight: Boolean = false

    private var recordUseIotTab: Boolean = false
    private val iot = IotMeasurement()
    private var measuringMemberId: Long? = null
    private var recordContent: RecordMeasurementScreen.Content? = null
    private var deviceDialog: AppDialogs.DeviceDialog? = null

    // Container gốc để dựng giao diện động
    private lateinit var rootFrame: FrameLayout
    private var pendingCsvContent: String? = null

    // Trình chọn nơi lưu file CSV trên điện thoại
    private val createCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            val csv = pendingCsvContent ?: return@registerForActivityResult
            if (uri != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    }
                    showToast("Đã lưu file CSV thành công.")
                } catch (e: Exception) {
                    showToast("Không lưu được file: ${e.message}")
                }
            }
            pendingCsvContent = null
        }

    // Trình chọn ảnh đại diện hồ sơ từ thư viện ảnh điện thoại
    private val pickAvatarLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val draft = memberFormDraft ?: return@registerForActivityResult
            if (uri != null) {
                serverSyncExecutor.execute {
                    val encoded = repo.encodeAvatarFromUri(uri)
                    mainHandler.post {
                        if (isDestroyed || currentScreen != AppScreen.MEMBER_FORM || memberFormDraft !== draft) return@post
                        if (encoded != null) {
                            draft.avatarBase64 = encoded
                            showToast("Đã chọn ảnh đại diện mới. Hãy bấm Lưu thay đổi.")
                            renderRoot()
                        } else {
                            showToast("Không thể đọc ảnh đã chọn, vui lòng thử ảnh khác.")
                        }
                    }
                }
            }
        }

    // Vòng lặp đọc ESP32 mỗi 1.5 giây
    private val esp32PollRunnable = object : Runnable {
        override fun run() {
            pollEsp32Once()
            mainHandler.postDelayed(this, 1500L)
        }
    }

    // Vòng lặp đồng bộ Server Python + SQLite mỗi 2.5 giây
    private val serverSyncRunnable = object : Runnable {
        override fun run() {
            pullServerOnce()
            mainHandler.postDelayed(this, 2500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = LocalRepository(this)
        UiTheme.isDarkMode = repo.isDarkMode()

        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(UiTheme.BG_PAGE)
        }
        setContentView(rootFrame)

        // Tránh nội dung bị thanh trạng thái (Status Bar), tai thỏ hoặc bàn phím che đè trên Android 15/16+ (edge-to-edge)
        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { view, windowInsets ->
            val sysBars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(sysBars.left, sysBars.top, sysBars.right, maxOf(sysBars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(rootFrame)

        currentAccount = repo.getCurrentAccount()
        currentAccount?.let { acc ->
            selectedMemberId = acc.memberId
            currentScreen = if (acc.role == Role.ADMIN) AppScreen.ADMIN else AppScreen.HOME
        }

        applyThemeChrome()
        renderRoot()
        mainHandler.postDelayed(esp32PollRunnable, 1000L)
        mainHandler.postDelayed(serverSyncRunnable, 600L)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val acc = currentAccount
                if (acc != null) {
                    val home = if (acc.role == Role.ADMIN) AppScreen.ADMIN else AppScreen.HOME
                    if (currentScreen == AppScreen.HISTORY && previousScreen == AppScreen.SETTINGS) {
                        navigate(AppScreen.SETTINGS)
                        return
                    }
                    if (currentScreen != home) {
                        navigate(home)
                        return
                    }
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })
    }

    override fun onDestroy() {
        deviceDialog?.dialog?.dismiss()
        super.onDestroy()
        mainHandler.removeCallbacks(expireDeviceStatus)
        mainHandler.removeCallbacks(esp32PollRunnable)
        mainHandler.removeCallbacks(serverSyncRunnable)
        networkExecutor.shutdownNow()
        serverSyncExecutor.shutdownNow()
        repo.shutdown()
    }

    // ==================== ĐỒNG BỘ SERVER PYTHON + SQLITE ====================

    private fun buildServerStatusText(): String? {
        val host = repo.getServerHost().trim()
        if (host.isEmpty()) return null
        val isCloud = com.quang.familyhealth.network.ServerSyncClient.isCloudHost(host)
        val err = repo.getLastServerError()
        return if (err != null) {
            "⚠ Chưa đồng bộ được $host ($err)"
        } else if (repo.getLastServerSyncAt() > 0L) {
            if (isCloud) {
                "✓ Đồng bộ Cloud Internet ($host · v${repo.getLocalServerVersion()}) · Tự xóa > 30 ngày"
            } else {
                "✓ Đang đồng bộ Server ($host · v${repo.getLocalServerVersion()}) · Tự xóa > 30 ngày"
            }
        } else {
            if (isCloud) "Đang kết nối Cloud Internet $host..." else "Đang kết nối tới Server $host..."
        }
    }

    private fun pullServerOnce(showFeedbackToast: Boolean = false) {
        val host = repo.getServerHost().trim()
        if (host.isEmpty() || isServerPullInFlight || authenticating) return
        isServerPullInFlight = true
        serverSyncExecutor.execute {
            val res = repo.pullFromServerBlocking(seedIfEmpty = true)
            mainHandler.post {
                if (isDestroyed) return@post
                isServerPullInFlight = false
                res.onSuccess { changed ->
                    serverStatusBanner = buildServerStatusText()
                    if (changed && currentAccount != null) {
                        val latest = repo.getCurrentAccount()
                        if (latest == null) {
                            signOut()
                            return@post
                        }
                        val accessChanged = latest.familyCode != currentAccount?.familyCode || latest.role != currentAccount?.role
                        currentAccount = latest
                        if (accessChanged) {
                            selectedMemberId = latest.memberId
                            renderRoot()
                            return@post
                        }
                    }
                    if (showFeedbackToast) {
                        showToast(if (changed) "Đã đồng bộ dữ liệu mới từ Server!" else "Dữ liệu đã ở bản mới nhất.")
                    }
                    if (!authenticating && !isRegisterMode && (showFeedbackToast || (changed && currentAccount != null))) renderIfSafe()
                }.onFailure { err ->
                    serverStatusBanner = buildServerStatusText()
                    if (showFeedbackToast) showToast("Không kết nối được Server: ${err.message}")
                }
            }
        }
    }

    // ==================== VÒNG LẶP ĐỌC ESP32 ====================

    private fun syncEsp32Family(account: Account?) {
        val family = account?.takeIf { it.canConnectEsp32 }?.familyCode
        if (esp32FamilyCode == family) return
        deviceDialog?.dialog?.dismiss()
        esp32FamilyCode = family
        esp32Host = family?.let(repo::getEsp32Host).orEmpty()
        esp32HostDraft = esp32Host
        esp32Status = if (esp32Host.isBlank()) Esp32DirectStatus()
            else Esp32DirectStatus(state = Esp32ConnState.CONNECTING, host = esp32Host)
        lastEsp32SyncAt = 0L
        lastSyncedDeviceId = null
        iot.reset()
    }

    private fun pollEsp32Once() {
        if (isDestroyed) return
        val acc = currentAccount ?: return
        if (!acc.canConnectEsp32) return
        val host = esp32Host.trim()
        if (host.isEmpty() || isPollingRequestInFlight) return

        isPollingRequestInFlight = true
        networkExecutor.execute {
            val result = Esp32HttpClient.fetchLatest(host)
            mainHandler.post {
                isPollingRequestInFlight = false
                // Nếu người dùng đã đăng xuất hoặc ngắt kết nối trong khi đang chờ mạng
                if (isDestroyed || currentAccount?.id != acc.id || esp32FamilyCode != acc.familyCode ||
                    esp32Host.trim() != host) return@post

                result.onSuccess { status ->
                    val previous = esp32Status
                    esp32Status = status
                    val now = System.currentTimeMillis()
                    val changed = previous.state != status.state || previous.deviceId != status.deviceId
                    if (changed || now - lastEsp32SyncAt >= 10_000L) {
                        lastSyncedDeviceId = repo.receiveEsp32Reading(acc, status, now)?.id
                        lastEsp32SyncAt = now
                    }

                    val received = iot.receive(status)
                    if (received.isNotEmpty()) {
                        showToast("✓ Đã nhận: ${received.joinToString(" · ") { it.label }}")
                    }
                    val flagsChanged = IotMetric.entries.any { it.isActive(previous) != it.isActive(status) }
                    if (changed || received.isNotEmpty() || (flagsChanged && currentScreen == AppScreen.RECORD)) {
                        renderIfSafe(received)
                    } else if (deviceDialog != null && previous.seq != status.seq) {
                        deviceDialog?.panel?.update?.invoke(currentConnection(acc))
                    }
                }.onFailure {
                    val prevState = esp32Status.state
                    esp32Status = Esp32DirectStatus(
                        state = Esp32ConnState.ERROR,
                        host = host,
                        message = "Không gọi được ${Esp32HttpClient.normalizeEndpoint(host)}. Kiểm tra điện thoại và ESP32 cùng WiFi (hoặc dùng 192.168.4.1)."
                    )
                    if (prevState != Esp32ConnState.ERROR) {
                        renderIfSafe()
                    }
                }
            }
        }
    }

    private fun currentConnection(acc: Account): Esp32Connection =
        acc.esp32Connection(repo.getVisibleDevices(acc), selectedMemberId, esp32Status, System.currentTimeMillis())

    /** Cập nhật riêng phần IoT khi đang nhập số đo, giữ nguyên nội dung và vị trí con trỏ. */
    private fun renderIfSafe(received: List<IotMetric> = emptyList()) {
        val acc = currentAccount
        val record = recordContent
        if (record != null && acc != null) {
            val connection = currentConnection(acc)
            updateDeviceStatus(connection)
            record.updateIot(connection, received)
            return
        }
        if (currentFocus is EditText) return
        renderRoot()
    }

    private fun updateDeviceStatus(connection: Esp32Connection) {
        deviceDialog?.panel?.update?.invoke(connection)
        mainHandler.removeCallbacks(expireDeviceStatus)
        if (connection.sharedOnline) {
            val seen = connection.device?.lastSeen ?: return
            mainHandler.postDelayed(expireDeviceStatus, (seen + Device.ONLINE_MS + 1 - System.currentTimeMillis()).coerceAtLeast(1))
        }
    }

    private fun startIotMeasurement() {
        val acc = currentAccount
        if (acc == null || !acc.canConnectEsp32) {
            showToast("Bạn cần tham gia gia đình (FAM-XXXX) để điều khiển ESP32.")
            return
        }
        val host = esp32Host.trim()
        if (host.isEmpty() || esp32Status.state != Esp32ConnState.CONNECTED) {
            showToast("Hãy kết nối tới ESP32 trước khi bấm Bắt đầu đo.")
            return
        }
        if (iot.selected.isEmpty()) {
            showToast("Vui lòng chọn ít nhất 1 chỉ số cần đo.")
            return
        }

        val requested = iot.selected.toSet()
        iot.start(esp32Status)
        renderIfSafe()

        networkExecutor.execute {
            val res = Esp32HttpClient.startMeasurement(host, requested)
            mainHandler.post {
                if (currentAccount?.id != acc.id || esp32Host != host || isDestroyed) return@post
                res.onSuccess {
                    pollEsp32Once()
                }.onFailure { err ->
                    iot.measuring.removeAll(requested)
                    showToast("Không gửi được lệnh bắt đầu đo: ${err.message}")
                    renderIfSafe()
                }
            }
        }
    }

    private fun stopIotMeasurement() {
        val host = esp32Host.trim()
        iot.measuring.clear()
        showToast("Đã hủy đo.")
        renderIfSafe()

        if (host.isNotEmpty()) {
            networkExecutor.execute {
                Esp32HttpClient.stopMeasurement(host)
                mainHandler.post { pollEsp32Once() }
            }
        }
    }

    private fun connectEsp32(rawHost: String) {
        val acc = currentAccount
        if (acc == null || !acc.canConnectEsp32) {
            showToast("Bạn cần tham gia gia đình (FAM-XXXX) để kết nối ESP32.")
            return
        }
        val clean = rawHost.trim()
        if (clean.isEmpty()) {
            showToast("Vui lòng nhập địa chỉ IP của ESP32.")
            return
        }
        esp32Host = clean
        esp32HostDraft = clean
        repo.setEsp32Host(acc.familyCode, clean)
        lastEsp32SyncAt = 0L
        lastSyncedDeviceId = null
        iot.reset()
        esp32Status = Esp32DirectStatus(state = Esp32ConnState.CONNECTING, host = clean)
        if (recordContent != null) renderIfSafe() else renderRoot()
        pollEsp32Once()
    }

    private fun disconnectEsp32() {
        val oldHost = esp32Host.trim()
        if (oldHost.isNotEmpty()) {
            networkExecutor.execute { Esp32HttpClient.stopMeasurement(oldHost) }
        }
        lastSyncedDeviceId?.let { repo.disconnectEsp32(it, lastEsp32SyncAt) }
        esp32Host = ""
        esp32FamilyCode?.let { repo.setEsp32Host(it, "") }
        lastEsp32SyncAt = 0L
        lastSyncedDeviceId = null
        iot.reset()
        esp32Status = Esp32DirectStatus()
        showToast("Đã ngắt kết nối ESP32.")
        if (recordContent != null) renderIfSafe() else renderRoot()
    }

    // ==================== ĐIỀU PHỐI GIAO DIỆN ====================

    private fun openMemberForm(memberId: Long?, currentMembers: List<Member>, afterRegistration: Boolean = false) {
        val member = currentMembers.find { it.id == memberId }
        memberFormDraft = MemberFormScreen.Draft(member, currentMembers.size, afterRegistration)
        navigate(AppScreen.MEMBER_FORM)
    }

    @Suppress("DEPRECATION")
    private fun applyThemeChrome() {
        val barBg = if (currentAccount == null) UiTheme.BG_PAGE else UiTheme.CARD_BG
        rootFrame.setBackgroundColor(barBg)
        window.statusBarColor = barBg
        window.navigationBarColor = barBg
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = !UiTheme.isDarkMode
            isAppearanceLightNavigationBars = !UiTheme.isDarkMode
        }
    }

    private fun renderRoot() {
        applyThemeChrome()
        mainHandler.removeCallbacks(expireDeviceStatus)
        recordContent = null
        rootFrame.removeAllViews()
        val acc = currentAccount

        if (acc == null) {
            syncEsp32Family(null)
            rootFrame.addView(
                LoginScreen.build(
                    ctx = this,
                    isRegisterMode = isRegisterMode,
                    selectedRegisterRole = selectedRegisterRole,
                    rememberCredentials = repo.isRememberCredentialsEnabled(),
                    savedCredentials = repo.getSavedCredentials(),
                    loginEmail = loginEmail,
                    serverHost = repo.getServerHost(),
                    serverStatusText = serverStatusBanner ?: buildServerStatusText(),
                    errorMessage = loginError,
                    noticeMessage = loginNotice,
                    onToggleMode = {
                        isRegisterMode = !isRegisterMode
                        loginEmail = null
                        loginError = null
                        loginNotice = null
                        renderRoot()
                    },
                    onChangeRegisterRole = { selectedRegisterRole = it },
                    onToggleRememberCredentials = { enabled ->
                        repo.setRememberCredentialsEnabled(enabled)
                    },
                    onRemoveSavedCredential = { mail ->
                        repo.removeSavedCredential(mail)
                        renderRoot()
                    },
                    onSaveServerHost = { host ->
                        repo.setServerHost(host)
                        if (host.isEmpty()) {
                            serverStatusBanner = null
                            loginNotice = "Đã chuyển về chế độ Offline 1 máy."
                            loginError = null
                            renderRoot()
                        } else {
                            serverStatusBanner = "Đang kết nối tới Server $host..."
                            renderRoot()
                            pullServerOnce(showFeedbackToast = true)
                        }
                    },
                    onForgotPassword = { openAccountSettings(it, fromLogin = true) },
                    onSignIn = { email, pw, remember ->
                        authenticate(remember, pw, onError = { message ->
                            loginEmail = email.trim()
                            loginError = message
                            loginNotice = null
                            renderRoot()
                        }) { repo.signIn(email, pw) }
                    },
                    onRegister = { name, email, pw, role, familyCode, remember, onError ->
                        authenticate(remember, pw, justRegistered = true, onError = onError) {
                            repo.register(name, email, pw, role, familyCode)
                        }
                    },
                    onResetDemo = {
                        repo.resetToSeedData()
                        loginError = null
                        loginNotice = "Đã khôi phục dữ liệu mẫu và tài khoản demo."
                        renderRoot()
                    }
                )
            )
            return
        }

        // Kiểm tra phân quyền (RBAC) ở tầng điều hướng
        val freshAcc = repo.getCurrentAccount() ?: acc
        currentAccount = freshAcc
        val isAdmin = freshAcc.role == Role.ADMIN
        val effectiveScreen = if (!isAdmin && currentScreen.adminOnly) AppScreen.FORBIDDEN else currentScreen

        val members = repo.getVisibleMembers(freshAcc)
        val measurements = repo.getVisibleMeasurements(freshAcc)
        val accounts = repo.getVisibleAccounts(freshAcc)
        val devices = repo.getVisibleDevices(freshAcc)
        val thresholds = repo.getAlertThresholds()
        val now = System.currentTimeMillis()

        val selectedMember = members.find { it.id == selectedMemberId } ?: members.first()
        selectedMemberId = selectedMember.id
        syncEsp32Family(freshAcc)
        val connection = freshAcc.esp32Connection(devices, selectedMemberId, esp32Status, now)
        if (effectiveScreen in listOf(AppScreen.ADMIN, AppScreen.HOME, AppScreen.SETTINGS, AppScreen.RECORD, AppScreen.DEVICES)) {
            updateDeviceStatus(connection)
        }
        val pendingRequests = repo.getPendingRequestsFor(freshAcc)
        val measuringTargetLabel = if (isAdmin) "${selectedMember.name} (đổi người ở Trang chủ)" else freshAcc.name
        val alertCount = measurements.count { it.isAlert(thresholds) }

        // Khung tổng: Topbar cố định + ScrollView nội dung + Bottom Navigation
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiTheme.BG_PAGE)
        }

        // 1. TOPBAR (Hiển thị rõ vai trò ADMIN / THÀNH VIÊN + nút Cảnh báo)
        val topbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiTheme.CARD_BG)
            val pH = UiTheme.dp(this@MainActivity, 14)
            val pV = UiTheme.dp(this@MainActivity, 10)
            setPadding(pH, pV, pH, pV)

            val titleCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(this@MainActivity).apply {
                    text = when {
                        effectiveScreen == AppScreen.MEMBERS && !isAdmin && members.size <= 1 -> "Hồ sơ cá nhân"
                        effectiveScreen == AppScreen.MEMBERS && !isAdmin && members.size > 1 -> "Gia đình"
                        else -> effectiveScreen.title
                    }
                    textSize = 17.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                })
                val badgeRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, UiTheme.dp(this@MainActivity, 3), 0, 0)
                    addView(
                        UiTheme.createBadge(
                            this@MainActivity,
                            if (isAdmin) "ADMIN" else "THÀNH VIÊN",
                            if (isAdmin) UiTheme.PURPLE_LIGHT else UiTheme.BLUE_LIGHT,
                            if (isAdmin) UiTheme.PURPLE else UiTheme.BLUE
                        ).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { setMargins(0, 0, UiTheme.dp(this@MainActivity, 6), 0) }
                        }
                    )
                    addView(TextView(this@MainActivity).apply {
                        val famLabel = if (freshAcc.familyCode.startsWith("FAM-", true)) " · ${freshAcc.familyCode}" else ""
                        text = "${freshAcc.name}$famLabel"
                        textSize = 12f
                        setTextColor(UiTheme.TEXT_SECONDARY)
                    })
                }
                addView(badgeRow)
            }
            addView(titleCol)

            if (effectiveScreen != AppScreen.ALERTS) {
                val hasUnread = !alertsRead && alertCount > 0
                addView(
                    UiTheme.createSecondaryButton(
                        this@MainActivity,
                        if (alertCount > 0) "⚠ $alertCount" else "Cảnh báo",
                        textColor = if (hasUnread) UiTheme.RED else UiTheme.TEXT_SECONDARY,
                        borderColor = if (hasUnread) UiTheme.RED_BORDER else UiTheme.BORDER,
                        bgColor = if (hasUnread) UiTheme.RED_LIGHT else UiTheme.SURFACE_SUBTLE
                    ) {
                        navigate(AppScreen.ALERTS)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, 0, UiTheme.dp(this@MainActivity, 6), 0) }
                    }
                )
            }

            if ((effectiveScreen == AppScreen.MEMBERS && isAdmin) || (effectiveScreen == AppScreen.HISTORY && !isAdmin)) {
                val showAddMember = effectiveScreen == AppScreen.MEMBERS && isAdmin
                val actionLabel = if (showAddMember) "+ Thành viên" else "+ Ghi chỉ số"
                addView(UiTheme.createPrimaryButton(this@MainActivity, actionLabel) {
                    if (showAddMember) openMemberForm(null, members) else navigate(AppScreen.RECORD)
                })
            }
        }
        shell.addView(topbar)
        shell.addView(View(this).apply {
            setBackgroundColor(UiTheme.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this@MainActivity, 1))
        })

        // 2. NỘI DUNG CUỘN (SCROLLVIEW)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val contentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = UiTheme.dp(this@MainActivity, 14)
            setPadding(pad, pad, pad, pad)
        }

        val screenView: View = when (effectiveScreen) {
            AppScreen.FORBIDDEN -> buildForbiddenView(isAdmin)
            AppScreen.ADMIN -> AdminDashboardScreen.build(
                ctx = this,
                ownMemberId = freshAcc.memberId,
                members = members,
                measurements = measurements,
                accounts = accounts,
                devices = devices,
                now = now,
                onOpenDeviceModal = { openDeviceDialog(freshAcc, measuringTargetLabel) },
                onSelectMemberCharts = { mId ->
                    selectedMemberId = mId
                    navigate(AppScreen.CHARTS)
                },
                onNavigate = ::navigate
            )
            AppScreen.HOME -> HomeDashboardScreen.build(
                ctx = this,
                accountName = freshAcc.name,
                isAdmin = isAdmin,
                ownMemberId = freshAcc.memberId,
                visibleMembers = members,
                selectedMember = selectedMember,
                visibleMeasurements = measurements,
                connection = connection,
                pendingInvites = pendingRequests,
                now = now,
                onSelectMember = { mId ->
                    selectedMemberId = mId
                    renderRoot()
                },
                onOpenRecord = { navigate(AppScreen.RECORD) },
                onOpenDeviceModal = { openDeviceDialog(freshAcc, measuringTargetLabel) },
                onRespondInvite = { reqId, accept ->
                    guarded {
                        repo.respondToFamilyRequest(freshAcc, reqId, accept)
                        showToast(if (accept) "Đã gia nhập gia đình!" else "Đã từ chối lời mời.")
                        renderRoot()
                    }
                },
                onNavigate = ::navigate
            )
            AppScreen.MEMBERS -> MembersScreen.build(
                ctx = this,
                isAdmin = isAdmin,
                ownMemberId = freshAcc.memberId,
                familyCode = freshAcc.familyCode,
                members = members,
                measurements = measurements,
                thresholds = thresholds,
                pendingRequests = pendingRequests,
                searchQuery = searchQuery,
                onSearchChanged = { searchQuery = it },
                onEditProfile = { m -> openMemberForm(m?.id, members) },
                onViewDetail = { mId ->
                    selectedMemberId = mId
                    navigate(AppScreen.MEMBER_DETAIL)
                },
                onViewCharts = { mId ->
                    selectedMemberId = mId
                    navigate(AppScreen.CHARTS)
                },
                onJoinByCode = { code ->
                    guarded {
                        val req = repo.sendJoinRequestByCode(freshAcc, code)
                        showToast("Đã gửi yêu cầu vào gia đình ${req.familyCode}. Đang chờ Admin duyệt.")
                        renderRoot()
                    }
                },
                onRespondRequest = { reqId, accept ->
                    guarded {
                        repo.respondToFamilyRequest(freshAcc, reqId, accept)
                        showToast(if (accept) "Đã gia nhập gia đình!" else "Đã từ chối lời mời.")
                        renderRoot()
                    }
                }
            )
            AppScreen.MEMBER_DETAIL -> MemberDetailScreen.build(
                ctx = this,
                member = selectedMember,
                measurements = measurements,
                thresholds = thresholds,
                canEdit = isAdmin || selectedMember.id == freshAcc.memberId,
                onEditProfile = { openMemberForm(selectedMember.id, members) },
                onViewCharts = { navigate(AppScreen.CHARTS) },
                onSelectMeasurement = { recId ->
                    selectedMeasurementId = recId
                    navigate(AppScreen.MEASUREMENT_DETAIL)
                },
                onViewAllHistory = {
                    historyMemberFilter = selectedMember.id
                    navigate(AppScreen.HISTORY)
                },
                onBack = { navigate(AppScreen.MEMBERS) }
            )
            AppScreen.MEMBER_FORM -> {
                val draft = checkNotNull(memberFormDraft)
                val editingTarget = members.find { it.id == draft.memberId }
                MemberFormScreen.build(
                    ctx = this,
                    isAdmin = isAdmin,
                    editing = editingTarget,
                    totalMembers = members.size,
                    draft = draft,
                    onPickAvatarPhoto = { pickAvatarLauncher.launch("image/*") },
                    onClearAvatarPhoto = {
                        draft.avatarBase64 = null
                        renderRoot()
                    },
                    onSave = { member ->
                        guarded {
                            repo.saveMember(freshAcc, member)
                            showToast(if (editingTarget == null) "Đã thêm thành viên mới." else "Đã cập nhật hồ sơ.")
                            navigate(if (draft.afterRegistration) AppScreen.HOME else AppScreen.MEMBERS)
                        }
                    },
                    onDelete = { target ->
                        UiTheme.createAlertDialogBuilder(this)
                            .setTitle("Xóa hồ sơ ${target.name}?")
                            .setMessage("Toàn bộ lịch sử đo của thành viên này cũng sẽ bị xóa.")
                            .setPositiveButton("Xóa") { _, _ ->
                                guarded {
                                    repo.deleteMember(freshAcc, target.id)
                                    showToast("Đã xóa hồ sơ ${target.name}.")
                                    navigate(AppScreen.MEMBERS)
                                }
                            }
                            .setNegativeButton("Hủy", null)
                            .show()
                    },
                    onCancel = { navigate(if (draft.afterRegistration) AppScreen.HOME else previousScreen) },
                    onError = ::showToast
                )
            }
            AppScreen.RECORD -> {
                val editableMembers = if (isAdmin) members else members.filter { it.id == freshAcc.memberId }
                val targetMember = if (isAdmin) selectedMember else editableMembers.first()
                if (measuringMemberId != targetMember.id) {
                    iot.reset()
                    measuringMemberId = targetMember.id
                }
                RecordMeasurementScreen.build(
                    ctx = this,
                    ownMemberId = freshAcc.memberId,
                    editableMembers = editableMembers,
                    initialMember = targetMember,
                    measurements = measurements,
                    thresholds = thresholds,
                    initialUseIot = recordUseIotTab,
                    initialConnection = connection,
                    iot = iot,
                    onTabChanged = { useIot -> recordUseIotTab = useIot },
                    onSelectedMemberChanged = { mId ->
                        selectedMemberId = mId
                        renderRoot()
                    },
                    onStartIotMeasure = ::startIotMeasurement,
                    onStopIotMeasure = ::stopIotMeasurement,
                    onOpenDeviceModal = { openDeviceDialog(freshAcc, measuringTargetLabel) },
                    onSaveMeasurement = { rec, measuredHeight ->
                        guarded {
                            if (measuredHeight != null && measuredHeight in 50.0..250.0) {
                                val target = members.find { it.id == rec.memberId }
                                if (target != null && kotlin.math.abs(target.height - measuredHeight) >= 0.05) {
                                    repo.saveMember(freshAcc, target.copy(height = measuredHeight))
                                }
                            }
                            repo.addMeasurement(freshAcc, rec)
                            iot.reset()
                            selectedMemberId = rec.memberId
                            historyMemberFilter = if (isAdmin) rec.memberId else null
                            alertsRead = false
                            showToast("Đã lưu chỉ số sức khỏe vào bộ nhớ máy.")
                            navigate(AppScreen.HISTORY)
                        }
                    },
                    onOpenBmiCalculator = { navigate(AppScreen.BMI_CALCULATOR) },
                    onBack = { navigate(previousScreen) },
                    onError = ::showToast
                ).also { recordContent = it }.view
            }
            AppScreen.HISTORY -> {
                val histMembers = if (isAdmin) members else members.filter { it.id == freshAcc.memberId }
                val histMeasurements = if (isAdmin) measurements else measurements.filter { it.memberId == freshAcc.memberId }
                val histFilter = if (isAdmin) historyMemberFilter else null
                HistoryScreen.build(
                    ctx = this,
                    ownMemberId = freshAcc.memberId,
                    members = histMembers,
                    measurements = histMeasurements,
                    selectedMemberFilter = histFilter,
                    onChangeFilter = { f ->
                        historyMemberFilter = f
                        renderRoot()
                    },
                    onSelectMeasurement = { recId ->
                        selectedMeasurementId = recId
                        navigate(AppScreen.MEASUREMENT_DETAIL)
                    },
                    onExportCsv = { startCsvExport(freshAcc) }
                )
            }
            AppScreen.MEASUREMENT_DETAIL -> {
                val rec = measurements.find { it.id == selectedMeasurementId }
                val recMember = rec?.let { r -> members.find { it.id == r.memberId } }
                val canDel = rec != null && (isAdmin || rec.memberId == freshAcc.memberId)
                MeasurementDetailScreen.build(
                    ctx = this,
                    measurement = rec,
                    member = recMember,
                    thresholds = thresholds,
                    canDelete = canDel,
                    onDelete = { recId ->
                        UiTheme.createAlertDialogBuilder(this)
                            .setTitle("Xóa lượt đo?")
                            .setMessage("Lượt đo này sẽ bị xóa khỏi lịch sử.")
                            .setPositiveButton("Xóa") { _, _ ->
                                guarded {
                                    repo.deleteMeasurement(freshAcc, recId)
                                    showToast("Đã xóa lượt đo.")
                                    navigate(AppScreen.HISTORY)
                                }
                            }
                            .setNegativeButton("Hủy", null)
                            .show()
                    },
                    onMeasureAgain = { navigate(AppScreen.RECORD) },
                    onBack = { navigate(AppScreen.HISTORY) }
                )
            }
            AppScreen.BMI_CALCULATOR -> BmiCalculatorScreen.build(
                ctx = this,
                selectedMember = selectedMember,
                useAsianBmiDefault = thresholds.useAsianBmi,
                onBack = { navigate(previousScreen) }
            )
            AppScreen.CHARTS -> ChartsScreen.build(
                ctx = this,
                ownMemberId = freshAcc.memberId,
                visibleMembers = members,
                selectedMember = selectedMember,
                measurements = measurements,
                currentMetric = chartMetric,
                currentDays = chartDays,
                now = now,
                onSelectMember = { mId ->
                    selectedMemberId = mId
                    renderRoot()
                },
                onChangeMetric = { metric ->
                    chartMetric = metric
                    renderRoot()
                },
                onChangeDays = { days ->
                    chartDays = days
                    renderRoot()
                },
                onOpenCompare = { navigate(AppScreen.TREND_COMPARE) },
                onOpenStats = { navigate(AppScreen.HEALTH_STATS) }
            )
            AppScreen.TREND_COMPARE -> TrendCompareScreen.build(
                ctx = this,
                visibleMembers = members,
                selectedMember = selectedMember,
                measurements = measurements,
                onSelectMember = { mId ->
                    selectedMemberId = mId
                    renderRoot()
                },
                onBack = { navigate(AppScreen.CHARTS) }
            )
            AppScreen.HEALTH_STATS -> HealthStatsScreen.build(
                ctx = this,
                selectedMember = selectedMember,
                measurements = measurements,
                currentDays = chartDays,
                now = now,
                onChangeDays = { days ->
                    chartDays = days
                    renderRoot()
                },
                onBack = { navigate(AppScreen.CHARTS) }
            )
            AppScreen.ALERTS -> AlertsScreen.build(
                ctx = this,
                members = members,
                selectedMember = selectedMember,
                measurements = measurements,
                thresholds = thresholds,
                alertsRead = alertsRead,
                onMarkAllRead = {
                    alertsRead = true
                    showToast("Đã đánh dấu tất cả thông báo là đã đọc.")
                    renderRoot()
                },
                onSelectAlert = { recId ->
                    selectedMeasurementId = recId
                    navigate(AppScreen.ALERT_DETAIL)
                },
                onOpenThresholds = { navigate(AppScreen.THRESHOLD_SETTINGS) },
                onOpenGuide = { navigate(AppScreen.HEALTH_GUIDE) }
            )
            AppScreen.ALERT_DETAIL -> {
                val rec = measurements.find { it.id == selectedMeasurementId }
                val recMember = rec?.let { r -> members.find { it.id == r.memberId } }
                AlertDetailScreen.build(
                    ctx = this,
                    measurement = rec,
                    member = recMember,
                    thresholds = thresholds,
                    onOpenGuide = { navigate(AppScreen.HEALTH_GUIDE) },
                    onBack = { navigate(AppScreen.ALERTS) }
                )
            }
            AppScreen.THRESHOLD_SETTINGS -> ThresholdSettingsScreen.build(
                ctx = this,
                current = thresholds,
                onSave = { next ->
                    repo.setAlertThresholds(next)
                    showToast("Đã lưu cài đặt ngưỡng an toàn.")
                    renderRoot()
                },
                onBack = { navigate(previousScreen) },
                onError = ::showToast
            )
            AppScreen.HEALTH_GUIDE -> HealthGuideScreen.build(
                ctx = this,
                onBack = { navigate(previousScreen) }
            )
            AppScreen.ACCOUNTS -> AccountsScreen.build(
                ctx = this,
                currentAccount = freshAcc,
                accounts = accounts,
                members = members,
                pendingRequests = pendingRequests,
                onInviteByEmail = { email ->
                    guarded {
                        val req = repo.sendInviteByEmail(freshAcc, email)
                        showToast("Đã gửi lời mời tới ${req.userEmail}. Đang chờ User xác nhận.")
                        renderRoot()
                    }
                },
                onRespondRequest = { reqId, accept ->
                    guarded {
                        repo.respondToFamilyRequest(freshAcc, reqId, accept)
                        showToast(if (accept) "Đã duyệt thành viên vào gia đình!" else "Đã từ chối yêu cầu.")
                        renderRoot()
                    }
                },
                onCreateUserAccount = { name, email, password, role ->
                    guarded {
                        val created = repo.createUserAccountByAdmin(freshAcc, name, email, password, role)
                        showToast("Đã tạo tài khoản ${created.name} (${created.email}).")
                        renderRoot()
                    }
                },
                onEditUserAccount = { accId, newName, newEmail, newPassword ->
                    guarded {
                        repo.adminEditUserAccount(freshAcc, accId, newName, newEmail, newPassword)
                        showToast("Đã cập nhật tài khoản $newName.")
                        renderRoot()
                    }
                },
                onSendResetOtpForUser = { email ->
                    repo.requestPasswordResetOtp(email) { result ->
                        mainHandler.post {
                            if (isDestroyed || isFinishing) return@post
                            result.onSuccess {
                                showToast("Đã gửi mã đặt lại mật khẩu 6 số về $it.")
                            }.onFailure {
                                showToast(it.message ?: "Không gửi được mã về Gmail.")
                            }
                        }
                    }
                },
                onChangeRole = { id, newRole ->
                    guarded {
                        repo.updateAccount(freshAcc, id, newRole = newRole)
                        showToast("Đã đổi vai trò thành ${newRole.displayName}.")
                        renderRoot()
                    }
                },
                onToggleActive = { id, newActive ->
                    guarded {
                        repo.updateAccount(freshAcc, id, active = newActive)
                        showToast(if (newActive) "Đã kích hoạt tài khoản." else "Đã khóa tài khoản.")
                        renderRoot()
                    }
                },
                onRemoveFromFamily = { accId ->
                    val target = accounts.find { it.id == accId }
                    UiTheme.createAlertDialogBuilder(this)
                        .setTitle("Cho ${target?.name ?: "thành viên"} rời gia đình?")
                        .setMessage("Người này sẽ tách khỏi gia đình ${freshAcc.familyCode}. Hồ sơ và lịch sử đo cá nhân của họ vẫn được giữ nguyên.")
                        .setPositiveButton("Cho rời") { _, _ ->
                            guarded {
                                repo.removeMemberFromFamily(freshAcc, accId)
                                showToast("Đã cho thành viên rời khỏi gia đình.")
                                renderRoot()
                            }
                        }
                        .setNegativeButton("Hủy", null)
                        .show()
                },
                onDeleteUserAccount = { accId ->
                    val target = accounts.find { it.id == accId }
                    UiTheme.createAlertDialogBuilder(this)
                        .setTitle("Xóa vĩnh viễn tài khoản ${target?.name ?: ""}?")
                        .setMessage("Tài khoản ${target?.email ?: ""}, hồ sơ sức khỏe và toàn bộ lịch sử đo của người này sẽ bị xóa vĩnh viễn.")
                        .setPositiveButton("Xóa vĩnh viễn") { _, _ ->
                            guarded {
                                repo.deleteUserAccountByAdmin(freshAcc, accId)
                                if (selectedMemberId == target?.memberId) {
                                    selectedMemberId = freshAcc.memberId
                                }
                                showToast("Đã xóa tài khoản ${target?.name ?: ""}.")
                                renderRoot()
                            }
                        }
                        .setNegativeButton("Hủy", null)
                        .show()
                },
                onToast = ::showToast
            )
            AppScreen.DEVICES -> DevicesScreen.build(
                ctx = this,
                devices = devices,
                members = members,
                measuringTargetName = measuringTargetLabel,
                highlightedDeviceKey = highlightedDeviceKey,
                esp32HostDraft = esp32HostDraft,
                connection = connection,
                now = now,
                onHostDraftChanged = { esp32HostDraft = it },
                onConnectEsp32 = ::connectEsp32,
                onDisconnectEsp32 = ::disconnectEsp32,
                onSendTestReading = { devId ->
                    guarded {
                        repo.sendTestReading(freshAcc, devId)
                        showToast("Đã gửi số đo thử cho thiết bị.")
                        renderRoot()
                    }
                },
                onRotateKey = { devId ->
                    UiTheme.createAlertDialogBuilder(this)
                        .setTitle("Tạo lại khóa API?")
                        .setMessage("Khóa cũ sẽ ngừng hoạt động.")
                        .setPositiveButton("Tạo mới") { _, _ ->
                            guarded {
                                highlightedDeviceKey = repo.rotateDeviceKey(freshAcc, devId)
                                showToast("Đã tạo khóa API mới.")
                                renderRoot()
                            }
                        }
                        .setNegativeButton("Hủy", null)
                        .show()
                },
                onDeleteDevice = { devId ->
                    UiTheme.createAlertDialogBuilder(this)
                        .setTitle("Xóa thiết bị?")
                        .setMessage("Bạn chắc chắn muốn xóa thiết bị này?")
                        .setPositiveButton("Xóa") { _, _ ->
                            guarded {
                                repo.deleteDevice(freshAcc, devId)
                                if (highlightedDeviceKey?.id == devId) highlightedDeviceKey = null
                                showToast("Đã xóa thiết bị.")
                                renderRoot()
                            }
                        }
                        .setNegativeButton("Hủy", null)
                        .show()
                },
                onToggleMemberAccess = { devId, memberId ->
                    guarded {
                        val granted = repo.toggleDeviceMemberAssignment(freshAcc, devId, memberId)
                        showToast(if (granted) "Đã cấp quyền thiết bị." else "Đã thu hồi quyền thiết bị.")
                        renderRoot()
                    }
                },
                onCreateDevice = { name, model ->
                    guarded {
                        val dev = repo.createDevice(freshAcc, name, model)
                        highlightedDeviceKey = dev
                        showToast("Đã tạo thiết bị ${dev.name}.")
                        renderRoot()
                    }
                },
                onDismissKeyPanel = {
                    highlightedDeviceKey = null
                    renderRoot()
                },
                onToast = ::showToast
            )
            AppScreen.SETTINGS -> {
                val ownMember = members.find { it.id == freshAcc.memberId } ?: selectedMember
                SettingsScreen.build(
                    ctx = this,
                    account = freshAcc,
                    member = ownMember,
                    connection = connection,
                    notificationsEnabled = repo.isNotificationsEnabled(),
                    gmailStatus = repo.gmail.status(freshAcc),
                    onGmail = { openGmailSettings(freshAcc) },
                    darkModeEnabled = repo.isDarkMode(),
                    onEditProfile = { openMemberForm(ownMember.id, members) },
                    onManageAccount = { openAccountSettings(freshAcc.email, fromLogin = false) },
                    onLeaveFamily = {
                        UiTheme.createAlertDialogBuilder(this)
                            .setTitle("Rời khỏi gia đình ${freshAcc.familyCode}?")
                            .setMessage("Bạn sẽ không còn xem hồ sơ của các thành viên khác, nhưng toàn bộ dữ liệu đo và biểu đồ cá nhân của bạn vẫn được giữ nguyên.")
                            .setPositiveButton("Rời gia đình") { _, _ ->
                                guarded {
                                    repo.leaveFamily(freshAcc)
                                    selectedMemberId = freshAcc.memberId
                                    showToast("Bạn đã rời khỏi gia đình. Dữ liệu cá nhân vẫn được giữ lại.")
                                    renderRoot()
                                }
                            }
                            .setNegativeButton("Ở lại", null)
                            .show()
                    },
                    onToggleNotifications = { enabled ->
                        repo.setNotificationsEnabled(enabled)
                        showToast(if (enabled) "Đã bật thông báo cảnh báo." else "Đã tắt thông báo cảnh báo.")
                        renderRoot()
                    },
                    onToggleDarkMode = { enabled ->
                        repo.setDarkMode(enabled)
                        UiTheme.isDarkMode = enabled
                        renderRoot()
                    },
                    onOpenDeviceModal = { openDeviceDialog(freshAcc, measuringTargetLabel) },
                    onOpenHistory = {
                        historyMemberFilter = null
                        navigate(AppScreen.HISTORY)
                    },
                    onOpenBmiCalculator = { navigate(AppScreen.BMI_CALCULATOR) },
                    onOpenAccounts = { navigate(AppScreen.ACCOUNTS) },
                    onOpenThresholdSettings = { navigate(AppScreen.THRESHOLD_SETTINGS) },
                    onOpenHealthGuide = { navigate(AppScreen.HEALTH_GUIDE) },
                    onOpenStorageBackup = { navigate(AppScreen.STORAGE_BACKUP) },
                    onExportCsv = { startCsvExport(freshAcc) },
                    onOpenHelp = { AppDialogs.showHelpDialog(this) },
                    onResetDemoData = {
                        UiTheme.createAlertDialogBuilder(this)
                            .setTitle("Khôi phục dữ liệu mẫu?")
                            .setMessage("Toàn bộ dữ liệu mới tạo sẽ được đặt lại về ban đầu.")
                            .setPositiveButton("Khôi phục") { _, _ ->
                                repo.resetToSeedData()
                                currentAccount = repo.getCurrentAccount()
                                showToast("Đã khôi phục dữ liệu mẫu.")
                                renderRoot()
                            }
                            .setNegativeButton("Hủy", null)
                            .show()
                    },
                    onSignOut = ::signOut
                )
            }
            AppScreen.STORAGE_BACKUP -> StorageBackupScreen.build(
                ctx = this,
                stats = repo.getStorageStats(),
                jsonPreview = repo.getRawJsonPreview(),
                serverHost = repo.getServerHost(),
                serverStatusText = serverStatusBanner ?: buildServerStatusText(),
                onSaveServerHost = { host ->
                    repo.setServerHost(host)
                    if (host.isEmpty()) {
                        serverStatusBanner = null
                        showToast("Đã tắt đồng bộ Server, chuyển sang Offline.")
                        renderRoot()
                    } else {
                        serverStatusBanner = "Đang đồng bộ với Server $host..."
                        renderRoot()
                        pullServerOnce(showFeedbackToast = true)
                    }
                },
                onManualSync = { pullServerOnce(showFeedbackToast = true) },
                onExportCsv = { startCsvExport(freshAcc) },
                onResetDemoData = {
                    UiTheme.createAlertDialogBuilder(this)
                        .setTitle("Khôi phục dữ liệu ban đầu?")
                        .setMessage("Toàn bộ dữ liệu mới tạo sẽ được đặt lại về ban đầu.")
                        .setPositiveButton("Khôi phục") { _, _ ->
                            repo.resetToSeedData()
                            currentAccount = repo.getCurrentAccount()
                            showToast("Đã khôi phục dữ liệu ban đầu.")
                            renderRoot()
                        }
                        .setNegativeButton("Hủy", null)
                        .show()
                },
                onBack = { navigate(AppScreen.SETTINGS) }
            )
        }

        contentBox.addView(screenView)
        scroll.addView(contentBox)
        shell.addView(scroll)

        // 3. BOTTOM NAVIGATION BAR (5 mục gọn gàng, phân biệt rõ Admin và Thành viên)
        val hasFamilyAccess = freshAcc.familyCode.startsWith("FAM-", ignoreCase = true)
        shell.addView(buildBottomNav(isAdmin, hasFamilyAccess, effectiveScreen))

        rootFrame.addView(shell)
    }

    private fun buildBottomNav(isAdmin: Boolean, hasFamilyAccess: Boolean, current: AppScreen): LinearLayout {
        val navItems = listOf(
            if (isAdmin) AppScreen.ADMIN to "Quản trị" else AppScreen.HOME to "Trang chủ",
            AppScreen.MEMBERS to (if (isAdmin || hasFamilyAccess) "Gia đình" else "Hồ sơ"),
            AppScreen.RECORD to "Đo",
            AppScreen.CHARTS to "Biểu đồ",
            AppScreen.SETTINGS to "Cá nhân"
        )

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiTheme.CARD_BG)
        }
        wrapper.addView(View(this).apply {
            setBackgroundColor(UiTheme.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiTheme.dp(this@MainActivity, 1))
        })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(this@MainActivity, 6), 0, UiTheme.dp(this@MainActivity, 8))
        }

        for ((screen, label) in navItems) {
            val active = screen == current || (screen == AppScreen.SETTINGS &&
                (current == AppScreen.HISTORY || current == AppScreen.MEASUREMENT_DETAIL))
            row.addView(TextView(this).apply {
                text = label
                val measure = screen == AppScreen.RECORD
                textSize = if (measure) 14f else 12f
                gravity = Gravity.CENTER
                isSelected = active
                setTypeface(null, if (active || measure) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active || measure) UiTheme.BLUE else UiTheme.TEXT_SECONDARY)
                background = when {
                    active -> UiTheme.roundedBg(UiTheme.BLUE_LIGHT, 8, null, 0, this@MainActivity)
                    measure -> UiTheme.roundedBg(UiTheme.CARD_BG, 8, UiTheme.BLUE_BORDER, 1, this@MainActivity)
                    else -> null
                }
                setPadding(UiTheme.dp(this@MainActivity, 2), UiTheme.dp(this@MainActivity, 8), UiTheme.dp(this@MainActivity, 2), UiTheme.dp(this@MainActivity, 8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(UiTheme.dp(this@MainActivity, 2), 0, UiTheme.dp(this@MainActivity, 2), 0)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { navigate(screen) }
            })
        }
        wrapper.addView(row)
        return wrapper
    }

    private fun buildForbiddenView(isAdmin: Boolean): View {
        val card = UiTheme.createCard(this, paddingDp = 18)
        card.addView(UiTheme.createSectionHeader(this, "Chức năng dành riêng cho Admin", "Tài khoản User không thể truy cập màn hình này."))
        card.addView(UiTheme.createPrimaryButton(this, "Về trang cá nhân") {
            navigate(if (isAdmin) AppScreen.ADMIN else AppScreen.HOME)
        })
        return card
    }

    // ==================== DIALOGS & HÀNH ĐỘNG ====================

    private fun openRecordDialog(
        acc: Account,
        isAdmin: Boolean,
        members: List<Member>,
        selectedMember: Member,
        measurements: List<com.quang.familyhealth.model.Measurement>,
        devices: List<Device>
    ) {
        AppDialogs.showRecordDialog(
            ctx = this,
            isAdmin = isAdmin,
            visibleMembers = members,
            initialMember = selectedMember,
            measurements = measurements,
            devices = devices,
            now = System.currentTimeMillis(),
            onSendTestReading = { devId ->
                guarded {
                    repo.sendTestReading(acc, devId)
                    showToast("Đã gửi số đo thử.")
                    renderRoot()
                }
            },
            onSaveMeasurement = { rec ->
                guarded {
                    repo.addMeasurement(acc, rec)
                    selectedMemberId = rec.memberId
                    alertsRead = false
                    showToast("Đã lưu chỉ số sức khỏe vào bộ nhớ máy.")
                    renderRoot()
                }
            },
            onError = ::showToast
        )
    }

    private fun openProfileDialog(editing: Member?, acc: Account, members: List<Member>) {
        AppDialogs.showProfileDialog(
            ctx = this,
            isAdmin = acc.role == Role.ADMIN,
            editing = editing,
            totalMembers = members.size,
            onSave = { member ->
                guarded {
                    repo.saveMember(acc, member)
                    showToast(if (editing == null) "Đã thêm thành viên mới." else "Đã cập nhật hồ sơ.")
                    renderRoot()
                }
            },
            onDelete = { target ->
                UiTheme.createAlertDialogBuilder(this)
                    .setTitle("Xóa hồ sơ ${target.name}?")
                    .setMessage("Toàn bộ lịch sử đo của thành viên này cũng sẽ bị xóa.")
                    .setPositiveButton("Xóa") { _, _ ->
                        guarded {
                            repo.deleteMember(acc, target.id)
                            showToast("Đã xóa hồ sơ ${target.name}.")
                            renderRoot()
                        }
                    }
                    .setNegativeButton("Hủy", null)
                    .show()
            },
            onError = ::showToast
        )
    }

    private fun openDeviceDialog(acc: Account, measuringTargetLabel: String) {
        val opened = AppDialogs.showDeviceDialog(
            ctx = this,
            connection = currentConnection(acc),
            measuringTargetLabel = measuringTargetLabel,
            esp32HostDraft = esp32HostDraft,
            onHostDraftChanged = { esp32HostDraft = it },
            onConnectEsp32 = ::connectEsp32,
            onDisconnectEsp32 = ::disconnectEsp32
        )
        deviceDialog = opened
        opened.dialog.setOnDismissListener {
            if (deviceDialog === opened) deviceDialog = null
        }
    }

    private fun startCsvExport(acc: Account) {
        pendingCsvContent = repo.exportCsv(acc)
        createCsvLauncher.launch("lich-su-suc-khoe.csv")
    }

    private fun navigate(next: AppScreen) {
        if (next != currentScreen) {
            previousScreen = currentScreen
        }
        currentScreen = next
        searchQuery = ""
        renderRoot()
    }

    private fun openGmailSettings(account: Account) {
        GmailDialog.open(
            ctx = this,
            email = account.email,
            hasRelay = repo.gmail.hasRelay(),
            enabled = repo.gmail.enabled(account),
            isAdmin = account.role == Role.ADMIN,
            status = repo.gmail.status(account),
            notifications = repo.isNotificationsEnabled(),
            disconnectAccount = {
                repo.gmail.disconnect(account.id)
                renderRoot()
                showToast("Đã tắt cảnh báo Gmail cho tài khoản này.")
            },
            disconnectRelay = {
                repo.gmail.disconnectRelay()
                renderRoot()
                showToast("Đã xóa mã trạm Gmail chung trên máy này.")
            }
        ) { code, finish ->
            serverSyncExecutor.execute {
                val result = runCatching {
                    val current = repo.getCurrentAccount()
                    check(current?.id == account.id && current.email == account.email) { "Hãy mở lại cài đặt Gmail." }
                    repo.gmail.verify(account, code)
                }
                mainHandler.post {
                    if (isDestroyed || isFinishing) return@post
                    result.onFailure { finish(it.message ?: "Chưa kết nối được Gmail.") }
                        .onSuccess {
                            finish(null)
                            renderRoot()
                            showToast("Đã bật cảnh báo. Hãy kiểm tra thư thử trong Gmail.")
                        }
                }
            }
        }
    }

    private fun openAccountSettings(email: String, fromLogin: Boolean) {
        AccountDialogs.open(
            ctx = this,
            email = email,
            fromLogin = fromLogin,
            sendResetOtp = { targetEmail, done ->
                repo.requestPasswordResetOtp(targetEmail) { result ->
                    mainHandler.post {
                        if (isDestroyed || isFinishing) return@post
                        result.onFailure { done(it.message ?: "Không gửi được mã về Gmail.") }
                            .onSuccess { done(null) }
                    }
                }
            }
        ) { edit, finish ->
            repo.editAccount(edit) { result ->
                mainHandler.post {
                    if (isDestroyed || isFinishing) return@post
                    result.onFailure {
                        finish(it.message ?: "Không thể cập nhật tài khoản.")
                    }.onSuccess { saved ->
                        finish(null)
                        val message = when (edit) {
                            is LocalRepository.AccountEdit.Email -> "Đã cập nhật email đăng nhập."
                            is LocalRepository.AccountEdit.Password -> "Đã đổi mật khẩu thành công."
                            is LocalRepository.AccountEdit.Reset -> "Đã đặt lại mật khẩu thành công."
                        }
                        if (edit is LocalRepository.AccountEdit.Reset) {
                            signOut(saved.email, "Đã đặt lại mật khẩu. Hãy đăng nhập bằng mật khẩu mới.")
                        } else {
                            currentAccount = repo.getCurrentAccount()
                            renderRoot()
                        }
                        showToast(message)
                    }
                }
            }
        }
    }

    private fun authenticate(
        remember: Boolean,
        password: String,
        justRegistered: Boolean = false,
        onError: (String) -> Unit,
        action: () -> Account
    ) {
        if (authenticating) return
        authenticating = true
        val overlay = FrameLayout(this).apply {
            isClickable = true
            setBackgroundColor(0x30000000)
            addView(android.widget.ProgressBar(this@MainActivity), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            ))
        }
        rootFrame.addView(overlay)
        serverSyncExecutor.execute {
            val result = runCatching {
                if (repo.getServerHost().isNotBlank()) repo.pullFromServerBlocking(seedIfEmpty = true)
                val acc = action()
                repo.setRememberCredentialsEnabled(remember)
                if (remember) repo.saveCredential(acc, password) else repo.removeSavedCredential(acc.email)
                acc
            }
            mainHandler.post {
                authenticating = false
                if (isDestroyed || isFinishing) return@post
                rootFrame.removeView(overlay)
                result.onFailure { onError(it.message ?: "Không thể đăng nhập.") }
                    .onSuccess { acc ->
                        isRegisterMode = false
                        onLoginSuccess(acc, justRegistered = justRegistered)
                    }
            }
        }
    }

    private fun onLoginSuccess(acc: Account, justRegistered: Boolean = false) {
        currentAccount = acc
        loginEmail = null
        selectedMemberId = acc.memberId
        loginError = null
        loginNotice = null
        currentScreen = if (acc.role == Role.ADMIN) AppScreen.ADMIN else AppScreen.HOME
        if (justRegistered && acc.role == Role.USER) {
            openMemberForm(acc.memberId, repo.getVisibleMembers(acc), afterRegistration = true)
            return
        }
        showToast("Xin chào ${acc.name}!")
        renderRoot()
    }

    private fun signOut(email: String? = null, notice: String? = null) {
        repo.signOut()
        currentAccount = null
        memberFormDraft = null
        highlightedDeviceKey = null
        iot.reset()
        historyMemberFilter = null
        loginError = null
        loginEmail = email
        loginNotice = notice
        renderRoot()
    }

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            showToast(e.message ?: "Có lỗi xảy ra.")
        }
    }

    private fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
