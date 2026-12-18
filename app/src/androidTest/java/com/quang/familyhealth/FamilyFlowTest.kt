package com.quang.familyhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.quang.familyhealth.data.LocalRepository
import com.quang.familyhealth.data.LocalRepository.AccountEdit
import com.quang.familyhealth.data.SeedData
import com.quang.familyhealth.model.Esp32ConnState
import com.quang.familyhealth.model.Esp32DirectStatus
import com.quang.familyhealth.model.Role
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.network.GmailClient
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** ./gradlew -PisolatedUiTest connectedDebugAndroidTest */
class FamilyFlowTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs by lazy { context.getSharedPreferences("family_health_prefs", Context.MODE_PRIVATE) }
    private val admin = SeedData.createAccounts().first { it.role == Role.ADMIN }

    @Before fun offlineTestInstallOnly() {
        assumeTrue(context.packageName.endsWith(".uitest"))
        prefs.edit().clear().putBoolean("cloud_default_v2", true).putString("server_host", "").commit()
        val repo = LocalRepository(context)
        repo.resetToSeedData(pushToServer = false)
        repo.shutdown()
    }

    @Test fun optionalCodeAndFamilyDeviceSharing() {
        val repo = LocalRepository(context)
        try {
            val personal = repo.register("An", "an@example.org", "sample123", familyCode = "  ")
            assertTrue(personal.familyCode.startsWith("IND-"))
            assertTrue(repo.getPendingRequestsFor(personal).isEmpty())
            val owner = repo.register("Vy", "vy@example.org", "sample123", Role.ADMIN)
            assertTrue(repo.getVisibleDevices(owner).isEmpty())
            val device = repo.receiveEsp32Reading(owner, Esp32DirectStatus(
                state = Esp32ConnState.CONNECTED, deviceId = "esp32-demo-01"
            ), 1000)!!
            assertEquals(owner.familyCode, device.familyCode)
            assertTrue(repo.getVisibleDevices(admin).none { it.id == device.id })
            val req = repo.sendJoinRequestByCode(personal, owner.familyCode)
            repo.respondToFamilyRequest(owner, req.id, true)
            assertTrue(repo.getVisibleDevices(personal).single().isOnline(1001))
            repo.disconnectEsp32(device.id, 1000)
            assertFalse(repo.getVisibleDevices(personal).single().isOnline(1002))
        } finally {
            repo.shutdown()
        }
    }

    @Test fun newUserCanSkipProfileAndAdminStillOpensDashboard() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                with(activity) {
                    click("Tạo tài khoản mới")
                    input("Nhập họ và tên của bạn").setText("An")
                    input("ban@example.com").setText("an@example.org")
                    input("Ít nhất 6 ký tự").setText("sample123")
                    click("Đăng ký tài khoản User")
                }
            }
            scenario.await { has("Chỉnh sửa hồ sơ cá nhân & ảnh đại diện") }
            scenario.onActivity { activity ->
                with(activity) {
                    assertTrue(has("Chỉnh sửa hồ sơ cá nhân & ảnh đại diện"))
                    assertTrue(has("Chọn ảnh đại diện"))
                    click("Để sau")
                    assertTrue(has("Xin chào, An"))
                    signOut()
                    click("Tạo tài khoản mới")
                    click("Admin (Chủ gia đình)")
                    input("Nhập họ và tên của bạn").setText("Vy")
                    input("ban@example.com").setText("vy@example.org")
                    input("Ít nhất 6 ký tự").setText("sample123")
                    click("Đăng ký Admin & Tạo gia đình")
                }
            }
            scenario.await { has("Tổng quan quản trị") }
            scenario.onActivity { activity ->
                with(activity) {
                    assertTrue(has("Tổng quan quản trị"))
                    assertFalse(has("Để sau"))
                }
            }
        }
    }

    @Test fun newUserCanSaveWithEitherOrBothMeasurementsBlank() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val cases = listOf("" to "", "165.5" to "", "" to "65.2")
            cases.forEachIndexed { index, (height, weight) ->
                scenario.onActivity { activity ->
                    with(activity) {
                        click("Tạo tài khoản mới")
                        input("Nhập họ và tên của bạn").setText("An")
                        input("ban@example.com").setText("an$index@example.org")
                        input("Ít nhất 6 ký tự").setText("sample123")
                        click("Đăng ký tài khoản User")
                    }
                }
                scenario.await { has("Chiều cao (cm) · Không bắt buộc") }
                if (index == 0 && Build.VERSION.SDK_INT >= 29) {
                    scenario.onActivity {
                        assertFalse(it.has("Xem và lưu mã khôi phục mật khẩu"))
                    }
                }
                scenario.onActivity { activity ->
                    with(activity) {
                        assertTrue(has("Chiều cao (cm) · Không bắt buộc"))
                        assertTrue(has("Cân nặng (kg) · Không bắt buộc"))
                        input("VD: 1998-05-12").setText("2002-04-15")
                        if (index == 0) {
                            input("VD: 165").setText("0")
                            click("Lưu thay đổi")
                            assertTrue(has("Để sau"))
                            input("VD: 165").setText("")
                            input("VD: 60").setText("0")
                            click("Lưu thay đổi")
                            assertTrue(has("Để sau"))
                        }
                        input("VD: 165").setText(height)
                        input("VD: 60").setText(weight)
                        click("Lưu thay đổi")
                        assertTrue(has("Xin chào, An"))
                        val sections = listOf("Cảnh báo gần đây", "Xu hướng BMI (7 ngày)", "IoT", "Lịch sử đo gần đây")
                        val titles = views().filterIsInstance<TextView>().map { it.text.toString() }
                        assertEquals(sections, titles.filter { it in sections }.toList())

                        click("Cá nhân")
                        click("Chỉnh sửa hồ sơ cá nhân & ảnh đại diện")
                        assertEquals("2002-04-15", input("VD: 1998-05-12").text.toString())
                        assertEquals(height, input("VD: 165").text.toString())
                        assertEquals(weight, input("VD: 60").text.toString())
                        signOut()
                    }
                }
            }
        }
    }

    @Test fun registerApproveConnectMeasureAndOpenHistory() {
        FakeEsp32().use { esp ->
            prefs.edit().putString("esp32_host_${admin.familyCode}", esp.host).commit()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    with(activity) {
                        click("Tạo tài khoản mới")
                        input("Nhập họ và tên của bạn").setText("An")
                        click("Admin (Chủ gia đình)")
                        assertFalse(has("Mã gia đình (nếu có)"))
                        click("User (Thành viên)")
                        assertEquals("An", input("Nhập họ và tên của bạn").text.toString())
                        input("ban@example.com").setText("an@example.org")
                        input("Ít nhất 6 ký tự").setText("sample123")
                        input("VD: FAM-2026").setText("FAM-XXXX")
                        click("Đăng ký tài khoản User")
                    }
                }
                scenario.await { has("Không tìm thấy gia đình") }
                scenario.onActivity { activity ->
                    with(activity) {
                        assertTrue(has("Không tìm thấy gia đình"))
                        input("VD: FAM-2026").setText(" fam-2026 ")
                        click("Đăng ký tài khoản User")
                    }
                }
                scenario.await { has("Chỉnh sửa hồ sơ cá nhân & ảnh đại diện") }
                scenario.onActivity { activity ->
                    with(activity) {
                        assertTrue(has("Chỉnh sửa hồ sơ cá nhân & ảnh đại diện"))
                        assertEquals("An", input("Nhập tên thành viên").text.toString())
                        input("VD: 1998-05-12").setText("2002-04-15")
                        input("VD: 165").setText("165.5")
                        input("VD: 60").setText("65.2")
                    }
                }
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                val filter = IntentFilter(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("image/*")
                }
                val photo = Uri.parse("android.resource://${context.packageName}/${R.drawable.splash}")
                val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(photo))
                val monitor = instrumentation.addMonitor(filter, result, true)
                try {
                    scenario.onActivity { it.click("Chọn ảnh đại diện") }
                    scenario.await { has("Đổi ảnh") }
                } finally {
                    instrumentation.removeMonitor(monitor)
                }
                scenario.onActivity { activity ->
                    with(activity) {
                        assertEquals("2002-04-15", input("VD: 1998-05-12").text.toString())
                        assertEquals("165.5", input("VD: 165").text.toString())
                        assertEquals("65.2", input("VD: 60").text.toString())
                        click("Lưu thay đổi")
                        assertTrue(has("Đã gửi yêu cầu tham gia FAM-2026"))
                        signOut()
                        signIn(admin.email, admin.password)
                    }
                }
                scenario.await { has("Tổng quan quản trị") }
                scenario.onActivity { activity ->
                    with(activity) {
                        click("Tài khoản & phân quyền")
                        click("Duyệt vào gia đình")
                        signOut()
                        signIn("an@example.org", "sample123")
                    }
                }
                scenario.await { has("Xin chào, An") }
                scenario.onActivity { activity ->
                    with(activity) {
                        assertTrue(has("Xin chào, An"))
                        assertFalse(has("Để sau"))
                    }
                }
                scenario.await { has("Đã kết nối") }
                scenario.onActivity { it.click("Cá nhân") }
                scenario.await { has("Đã kết nối") }
                if (Build.VERSION.SDK_INT >= 29) {
                    scenario.onActivity { it.click("Đã kết nối") }
                    scenario.await { has("✓ ESP32 đã kết nối") }
                }
                esp.online = false
                scenario.await { has("Mất kết nối với ESP32") }
                if (Build.VERSION.SDK_INT >= 29) scenario.await { has("⚠ Không gọi được") }
                esp.online = true
                scenario.await { has("Đã kết nối") }
                if (Build.VERSION.SDK_INT >= 29) {
                    scenario.await { has("✓ ESP32 đã kết nối") }
                    scenario.onActivity { it.click("Ngắt") }
                    scenario.await { has("Chưa kết nối") }
                    scenario.onActivity { it.click("Chưa kết nối") }
                    scenario.await { has("Địa chỉ IP của ESP32") }
                    scenario.onActivity { it.click("Kết nối") }
                    scenario.await { has("Đã kết nối") }
                }
                scenario.onActivity { activity ->
                    with(activity) {
                        click("Lịch sử đo")
                        assertTrue(has("Nhật ký sức khỏe"))
                        click("Đo")
                        click("Tự động (IoT)")
                        assertTrue(has("Chờ đo"))
                        assertNoLedLabels()
                        val options = views().filterIsInstance<CheckBox>().map { it.text.toString() }.toList()
                        assertEquals(listOf("Chiều cao (cm)", "Nhịp tim (bpm)", "Huyết áp (mmHg)"), options)
                        val weight = input("VD: 65.5")
                        assertTrue(weight.text.isEmpty())
                        weight.requestFocus()
                        weight.setText("64.7")
                        input("120").setText("119")
                        input("80").setText("79")
                        click("▶ Bắt đầu đo các chỉ số đã chọn")
                        assertTrue(has("Đang đo"))
                        assertTrue(has("Hủy đo"))
                        assertNoLedLabels()
                    }
                }
                scenario.await { input("VD: 76").text.toString() == "81" }
                assertEquals("/start?metrics=pulse", esp.startPath)
                scenario.onActivity { activity ->
                    with(activity) {
                        assertTrue(has("Đã nhận"))
                        assertNoLedLabels()
                        assertEquals("64.7", input("VD: 65.5").text.toString())
                        click("Lưu chỉ số vào lịch sử")
                        assertTrue(has("64.7 kg"))
                        assertTrue(has("81 bpm"))
                        assertTrue(has("119/79"))
                    }
                }
            }
        }
    }

    @Test fun gmailDialogAndInvalidPairing() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.signIn(admin.email, admin.password) }
            scenario.await { has("Tổng quan quản trị") }
            scenario.onActivity { it.click("Cá nhân"); it.click("Cảnh báo qua Gmail") }
            scenario.await { has("Gửi thử và bật") }
            scenario.onActivity {
                it.click("Hướng dẫn kết nối Gmail")
                assertTrue(it.has("Sao chép mã nguồn Apps Script"))
                it.input("Dán mã kết nối").setText("invalid")
                it.click("Gửi thử và bật")
            }
            scenario.await { has("Hãy dán toàn bộ mã kết nối") }
            scenario.onActivity { it.click("Đóng") }
        }
    }

    @Test fun gmailOnlyQueuesNewAlertsAndRetriesWithoutLeakingMeasurements() {
        val repo = LocalRepository(context)
        try {
            repo.signIn(admin.email, admin.password)
            val mail = repo.gmail
            mail.disconnectRelay()
            val jobs = mutableListOf<androidx.work.Data>()
            val t = repo.getAlertThresholds()
            val membersById = repo.getVisibleMembers(admin).associateBy { it.id }
            fun record(id: Long) = Measurement(id, admin.memberId, 61.5, t.maxSystolic, 76, 80, "IoT", System.currentTimeMillis())
            fun checkRecords(vararg values: Measurement) {
                mail.queue(admin, values.asSequence(), t, membersById) { jobs.add(it) }
            }
            checkRecords(record(1))
            assertTrue(jobs.isEmpty())
            val code = "https://script.google.com/macros/s/example/exec#" + "a".repeat(64)
            assertFalse(GmailClient.valid(code.replace("google.com", "example.org")))
            assertTrue(runCatching { mail.verify(admin, code) { _, _, _ -> "invalid" } }.isFailure)
            assertFalse(mail.enabled(admin))
            mail.verify(admin, code) { _, to, event ->
                assertEquals(admin.email.lowercase(), to)
                assertEquals("test", event)
                "sent"
            }
            assertTrue(mail.enabled(admin))
            val newUser = admin.copy(id = "99", email = "NewMember@gmail.com")
            assertTrue(mail.enabled(newUser))
            assertFalse(mail.enabled(admin.copy(email = "invalid-email")))
            assertFalse(prefs.all.values.any { it.toString().contains(code) })
            checkRecords(record(2).copy(timestamp = 1), record(3).copy(systolic = 120))
            assertTrue(jobs.isEmpty())
            checkRecords(record(4), record(5).copy(systolic = 120, source = "Nhập tay", pulse = t.maxPulse + 1))
            assertEquals(2, jobs.size)
            assertEquals(setOf("owner", "event", "queued", "start"), jobs.first().keyValueMap.keys)
            assertTrue(mail.deliver(jobs.first(), 0) { _, _, _, _ -> "retry" })
            assertFalse(mail.deliver(jobs.first(), 1) { saved, to, event, payload ->
                assertEquals(code, saved)
                assertEquals(admin.email.lowercase(), to)
                assertEquals(64, event.length)
                assertTrue(payload?.cases?.contains("bp_high") == true)
                assertEquals("${t.maxSystolic}/76", payload?.bp)
                "sent"
            })
            assertEquals("Đã gửi cảnh báo", mail.status(admin))

            val memberJobs = mutableListOf<androidx.work.Data>()
            mail.queue(newUser, sequenceOf(record(10).copy(memberId = newUser.memberId, systolic = 120, pulse = t.maxPulse + 2)), t, membersById) {
                memberJobs.add(it)
            }
            assertEquals(1, memberJobs.size)
            assertFalse(mail.deliver(memberJobs.first(), 0) { saved, to, _, payload ->
                assertEquals(code, saved)
                assertEquals("newmember@gmail.com", to)
                assertTrue(payload?.cases?.contains("pulse_high") == true)
                "sent"
            })
            assertEquals("Đã gửi cảnh báo", mail.status(newUser))

            repo.setNotificationsEnabled(false)
            checkRecords(record(6))
            assertEquals(2, jobs.size)
            assertFalse(mail.deliver(jobs.last(), 0) { _, _, _, _ -> error("Thông báo đang tắt") })
            repo.setNotificationsEnabled(true)
            mail.disconnect(admin.id)
            assertFalse(mail.enabled(admin))
            assertTrue(mail.enabled(newUser))
            assertFalse(mail.deliver(jobs.last(), 0) { _, _, _, _ -> error("Tài khoản đã tắt") })
            mail.disconnectRelay()
            assertFalse(mail.enabled(newUser))
        } finally {
            repo.shutdown()
        }
    }

    @Test fun emailChangeAndSingleUseRecoveryForMember() {
        val repo = LocalRepository(context)
        fun edit(change: AccountEdit): Result<LocalRepository.AccountResult> {
            val response = ArrayBlockingQueue<Result<LocalRepository.AccountResult>>(1)
            repo.editAccount(change) { response.add(it) }
            return checkNotNull(response.poll(15, TimeUnit.SECONDS))
        }
        try {
            val user = repo.register("An", "an@example.org", "sample123", familyCode = admin.familyCode)
            repo.saveCredential(user, "sample123")
            assertFalse(prefs.contains("remembered_credentials_json"))
            assertTrue(edit(AccountEdit.Email(admin.email, "sample123")).isFailure)
            assertTrue(edit(AccountEdit.Email("invalid", "sample123")).isFailure)
            assertEquals(user.email, repo.getCurrentAccount()?.email)
            val mail = edit(AccountEdit.Email("  AN2@example.org ", "sample123")).getOrThrow().email
            assertEquals("an2@example.org", mail)
            assertEquals(mail, repo.getPendingRequestsFor(admin).single { it.userId == user.id }.userEmail)
            assertEquals(mail, repo.getSavedCredentials().single().email)

            // Kiểm tra luồng Quên mật khẩu bằng mã OTP 6 số gửi qua Gmail (và từ chối mã sai / hết lượt dùng lại)
            repo.signOut()
            lateinit var sentOtp: String
            val otpReq = ArrayBlockingQueue<Result<String>>(1)
            repo.requestPasswordResetOtp(
                mail,
                send = { _, otp -> sentOtp = otp }
            ) { otpReq.add(it) }
            assertEquals(mail, checkNotNull(otpReq.poll(15, TimeUnit.SECONDS)).getOrThrow())
            assertTrue(Regex("^\\d{6}$").matches(sentOtp))
            assertTrue(edit(AccountEdit.Reset(mail, "000000", "otpPass123")).isFailure)
            val otpResetRes = edit(AccountEdit.Reset(mail, sentOtp, "otpPass123")).getOrThrow()
            assertNull(otpResetRes.newCode)
            assertTrue(repo.getSavedCredentials().isEmpty())
            assertTrue(runCatching { repo.signIn(mail, "sample123") }.isFailure)
            assertTrue(edit(AccountEdit.Reset(mail, sentOtp, "otpPass456")).isFailure)
            assertEquals(user.id, repo.signIn(mail, "otpPass123").id)

            // Kiểm tra Admin tạo, sửa, khóa và xóa tài khoản User
            val freshAdmin = repo.signIn(admin.email, admin.password)
            val createdUser = repo.createUserAccountByAdmin(freshAdmin, "Con Trai", "contrai@gmail.com", "Pass1234", Role.USER)
            assertEquals(admin.familyCode, createdUser.familyCode)
            assertEquals(createdUser.id, repo.signIn("contrai@gmail.com", "Pass1234").id)
            repo.signIn(admin.email, admin.password)
            repo.adminEditUserAccount(freshAdmin, createdUser.id, "Con Cả", "conca@gmail.com", "NewPass99")
            assertEquals(createdUser.id, repo.signIn("conca@gmail.com", "NewPass99").id)
            repo.signIn(admin.email, admin.password)
            repo.deleteUserAccountByAdmin(freshAdmin, createdUser.id)
            assertTrue(runCatching { repo.signIn("conca@gmail.com", "NewPass99") }.isFailure)
        } finally {
            repo.shutdown()
        }
    }

    @Test fun manageAccountAndRecoverFromLogin() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val mail = "new@example.org"
            scenario.onActivity { activity ->
                with(activity) {
                    val pass = input("Ít nhất 6 ký tự")
                    pass.setText("typed123")
                    pass.setSelection(3)
                    assertTrue(pass.transformationMethod is PasswordTransformationMethod)
                    click("Hiện")
                    assertFalse(pass.transformationMethod is PasswordTransformationMethod)
                    assertEquals(3, pass.selectionStart)
                    click("Ẩn")
                    assertTrue(pass.transformationMethod is PasswordTransformationMethod)
                    signIn(admin.email, admin.password)
                }
            }
            scenario.await { has("Tổng quan quản trị") }
            scenario.onActivity { it.click("Cá nhân"); it.click("Quản lý tài khoản") }
            scenario.await { has("Chỉnh sửa email") }
            scenario.onActivity { it.click("Chỉnh sửa email") }
            scenario.await { has("Email mới") }
            scenario.onActivity { activity ->
                with(activity) {
                    input("ban@example.com").setText(mail)
                    input("Nhập mật khẩu hiện tại").setText("incorrect")
                    click("Lưu email")
                }
            }
            scenario.await { has("Mật khẩu hiện tại không đúng.") }
            scenario.onActivity { it.input("Nhập mật khẩu hiện tại").setText(admin.password); it.click("Lưu email") }
            scenario.await { has(mail) }
            scenario.onActivity { it.click("Quản lý tài khoản") }
            scenario.await { has("Đổi mật khẩu") }
            scenario.onActivity { it.click("Đổi mật khẩu") }
            scenario.await { has("Xác nhận mật khẩu mới") }
            scenario.onActivity { activity ->
                with(activity) {
                    input("Nhập mật khẩu hiện tại").setText(admin.password)
                    input("Ít nhất 6 ký tự").setText("changed123")
                    input("Nhập lại mật khẩu mới").setText("different")
                    views().filterIsInstance<android.widget.Button>().first { it.text == "Đổi mật khẩu" }.performClick()
                    assertTrue(has("Mật khẩu xác nhận không khớp."))
                    input("Nhập lại mật khẩu mới").setText("changed123")
                    views().filterIsInstance<android.widget.Button>().first { it.text == "Đổi mật khẩu" }.performClick()
                }
            }
            scenario.await { has("Cá nhân & cài đặt") }
            scenario.onActivity { activity ->
                with(activity) {
                    signOut()
                    signIn(mail, "changed123")
                }
            }
            scenario.await { has("Tổng quan quản trị") }
            scenario.onActivity {
                it.signOut()
                it.click("Hiện")
                assertTrue(it.input("Đã lưu trên máy").text.isEmpty())
                it.click("Quên mật khẩu?")
            }
            scenario.await { has("Gửi mã xác nhận về Gmail") }
            val resetRepo = LocalRepository(context)
            resetRepo.saveResetOtp(mail, "654321")
            resetRepo.shutdown()
            scenario.onActivity { activity ->
                with(activity) {
                    input("Nhập mã 6 số từ Gmail").setText("654321")
                    input("Ít nhất 6 ký tự").setText("recovered123")
                    input("Nhập lại mật khẩu mới").setText("recovered123")
                    click("Đặt lại mật khẩu")
                }
            }
            scenario.await { has("Quên mật khẩu?") }
            scenario.onActivity {
                assertEquals(mail, it.input("ban@example.com").text.toString())
                it.signIn(mail, "recovered123")
            }
            scenario.await { has("Tổng quan quản trị") }
        }
    }

    private fun MainActivity.views(): Sequence<View> {
        val windows = if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews()
            else listOf(window.decorView)
        return windows.asSequence().filterIsInstance<ViewGroup>().flatMap { it.descendants }.filter { it.isShown }
    }
    private fun MainActivity.has(value: String) =
        views().filterIsInstance<TextView>().any { it.text.startsWith(value) }
    private fun MainActivity.assertNoLedLabels() {
        assertFalse(views().filterIsInstance<TextView>().any {
            it.text.contains("LED", ignoreCase = true) || it.text.contains("🔴") || it.text.contains("🟢")
        })
    }
    private fun MainActivity.input(hint: String) =
        views().filterIsInstance<EditText>().first { it.hint.toString() == hint }
    private fun MainActivity.click(label: String) {
        val text = views().filterIsInstance<TextView>().firstOrNull { it.text.toString() == label }
            ?: error("Không tìm thấy $label")
        val action = generateSequence<View>(text) { it.parent as? View }.first { it.isClickable }
        assertTrue(label, action.performClick())
    }

    private fun MainActivity.signOut() {
        click("Cá nhân")
        click("Đăng xuất / Chuyển tài khoản khác")
    }

    private fun MainActivity.signIn(email: String, password: String) {
        input("ban@example.com").setText(email)
        input("Ít nhất 6 ký tự").setText(password)
        click("Đăng nhập")
    }

    private fun ActivityScenario<MainActivity>.await(predicate: MainActivity.() -> Boolean) {
        repeat(80) {
            var ready = false
            onActivity { ready = it.predicate() }
            if (ready) return
            Thread.sleep(100)
        }
        fail("Hết thời gian chờ giao diện cập nhật")
    }

    private class FakeEsp32 : AutoCloseable {
        private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val host = "127.0.0.1:${server.localPort}"
        @Volatile var online = true
        @Volatile var startPath = ""
        private val worker = thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: SocketException) { break }
                socket.use {
                    val reader = it.getInputStream().bufferedReader()
                    val path = reader.readLine()?.split(" ")?.get(1) ?: return@use
                    while (!reader.readLine().isNullOrEmpty()) { }
                    if (path.startsWith("/start")) startPath = path
                    val seq = if (startPath.isEmpty()) 0 else 1
                    val json = """{"ok":$online,"id":"esp32-demo-01","weight":99,"pulse":81,"pulseSeq":$seq}"""
                    it.getOutputStream().writer().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: ${json.length}\r\nConnection: close\r\n\r\n$json")
                        flush()
                    }
                }
            }
        }
        override fun close() {
            server.close()
            worker.join(2000)
        }
    }
}
