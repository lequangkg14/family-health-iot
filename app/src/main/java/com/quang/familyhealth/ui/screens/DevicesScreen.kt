package com.quang.familyhealth.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.quang.familyhealth.model.Device
import com.quang.familyhealth.model.Esp32ConnState
import com.quang.familyhealth.model.Esp32Connection
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.network.SetupCode
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Quản lý Thiết bị IoT (dành cho Admin).
 * - Khung Kết nối trực tiếp ESP32 (nhận thông số từ Serial Monitor qua WiFi HTTP).
 * - Danh sách thiết bị ESP32 (Online/Offline, lần đồng bộ, số đo gần nhất).
 * - Cấp quyền thiết bị cho từng thành viên, gửi số đo thử, tạo khóa API & mã cấu hình FH1.
 */
object DevicesScreen {

    /**
     * Khung kết nối trực tiếp ESP32 dùng chung cho cả màn hình Devices và hộp thoại Device Modal.
     */
    class DirectPanel(val view: View, val update: (Esp32Connection) -> Unit)

    fun buildEsp32DirectPanel(
        ctx: Context,
        hostDraft: String,
        measuringTargetLabel: String,
        connection: Esp32Connection,
        onHostDraftChanged: (String) -> Unit,
        onConnect: (String) -> Unit,
        onDisconnect: () -> Unit
    ): DirectPanel {
        val status = connection.direct
        val card = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        card.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Kết nối thiết bị ESP32",
                "Đang đo cho: $measuringTargetLabel.\nNhập IP ESP32 (hoặc 192.168.4.1). Khi dùng chung phần cứng, đo xong bấm Ngắt để người khác kết nối."
            )
        )

        // Cập nhật cả khi hộp thoại đang mở, không thay đổi IP đang gõ.
        val notice = LinearLayout(ctx)
        card.addView(notice)
        fun updateStatus(current: Esp32Connection) {
            val direct = current.direct
            notice.removeAllViews()
            val message = when (direct.state) {
                Esp32ConnState.CONNECTED -> "✓ ESP32 đã kết nối (${direct.host}) · " +
                    "${direct.height ?: "—"} cm · ${direct.pulse ?: "—"} bpm · " +
                    "${direct.systolic ?: "—"}/${direct.diastolic ?: "—"} mmHg"
                Esp32ConnState.ERROR -> "⚠ ${direct.message}"
                Esp32ConnState.CONNECTING -> "Đang kết nối tới ${direct.host}…"
                Esp32ConnState.IDLE -> if (current.sharedOnline) {
                    "${current.name} đang hoạt động trong gia đình. Kết nối trực tiếp trên điện thoại này để đo."
                } else "Chưa kết nối"
            }
            val (bg, fg, border) = when {
                current.online -> Triple(UiTheme.GREEN_LIGHT, UiTheme.GREEN, UiTheme.GREEN_BORDER)
                direct.state == Esp32ConnState.ERROR -> Triple(UiTheme.RED_LIGHT, UiTheme.RED, UiTheme.RED_BORDER)
                else -> Triple(UiTheme.BLUE_LIGHT, UiTheme.BLUE, UiTheme.BLUE_BORDER)
            }
            notice.addView(UiTheme.createNoticeBox(ctx, message, bg, fg, border))
        }
        updateStatus(connection)

        val (inputBox, etHost) = UiTheme.createLabeledInput(
            ctx,
            label = "Địa chỉ IP của ESP32",
            hint = "Ví dụ: 192.168.1.50 hoặc 192.168.4.1",
            initialValue = hostDraft
        )
        etHost.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                onHostDraftChanged(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        card.addView(inputBox)

        // Hàng nút bấm: Kết nối | 192.168.4.1 | Ngắt
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8))

            addView(UiTheme.createPrimaryButton(ctx, "Kết nối") {
                onConnect(etHost.text.toString())
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                }
            })

            addView(UiTheme.createSecondaryButton(ctx, "192.168.4.1") {
                etHost.setText("192.168.4.1")
                onConnect("192.168.4.1")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, if (status.host.isNotEmpty()) UiTheme.dp(ctx, 6) else 0, 0)
                }
            })

            if (status.host.isNotEmpty() || status.state != Esp32ConnState.IDLE) {
                addView(
                    UiTheme.createSecondaryButton(
                        ctx,
                        "Ngắt",
                        textColor = UiTheme.RED,
                        borderColor = UiTheme.RED_BORDER,
                        bgColor = UiTheme.RED_LIGHT
                    ) { onDisconnect() }
                )
            }
        }
        card.addView(btnRow)

        return DirectPanel(card, ::updateStatus)
    }

    fun build(
        ctx: Context,
        devices: List<Device>,
        members: List<Member>,
        measuringTargetName: String,
        highlightedDeviceKey: Device?,
        esp32HostDraft: String,
        connection: Esp32Connection,
        now: Long,
        onHostDraftChanged: (String) -> Unit,
        onConnectEsp32: (String) -> Unit,
        onDisconnectEsp32: () -> Unit,
        onSendTestReading: (String) -> Unit,
        onRotateKey: (String) -> Unit,
        onDeleteDevice: (String) -> Unit,
        onToggleMemberAccess: (deviceId: String, memberId: Long) -> Unit,
        onCreateDevice: (name: String, model: String) -> Unit,
        onDismissKeyPanel: () -> Unit,
        onToast: (String) -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Khung kết nối trực tiếp ESP32
        root.addView(
            buildEsp32DirectPanel(
                ctx,
                esp32HostDraft,
                measuringTargetName,
                connection,
                onHostDraftChanged,
                onConnectEsp32,
                onDisconnectEsp32
            ).view
        )

        // 2. Danh sách các thiết bị IoT đã khai báo
        if (devices.isEmpty()) {
            val emptyCard = UiTheme.createCard(ctx)
            emptyCard.addView(TextView(ctx).apply {
                text = "Chưa có thiết bị nào. Hãy tạo thiết bị mới ở khung bên dưới."
                textSize = 13.5f
                setTextColor(UiTheme.TEXT_MUTED)
            })
            root.addView(emptyCard)
        } else {
            val memberMap = members.associateBy { it.id }
            for (d in devices) {
                val online = d.isOnline(now)
                val card = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)

                val head = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = d.name
                            textSize = 16f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = "${d.model} · ${d.id}"
                            textSize = 12f
                            setTextColor(UiTheme.TEXT_MUTED)
                        })
                    }
                    addView(col)
                    addView(
                        UiTheme.createBadge(
                            ctx,
                            if (online) "Đang kết nối" else "Ngoại tuyến",
                            if (online) UiTheme.GREEN_LIGHT else UiTheme.CHIP_BG,
                            if (online) UiTheme.GREEN else UiTheme.TEXT_SECONDARY
                        )
                    )
                }
                card.addView(head)
                card.addView(UiTheme.createDivider(ctx))

                val owners = d.assignedMemberIds.mapNotNull { memberMap[it]?.name }.joinToString(", ")
                val detailText = buildString {
                    append("Lần đồng bộ: ${UiTheme.formatAgo(d.lastSeen, now)}\n")
                    append("Số đo gần nhất: ")
                    if (d.latest != null) {
                        append("${d.latest.height ?: "—"} cm · ${d.latest.pulse ?: "—"} bpm")
                    } else {
                        append("Chưa có")
                    }
                    append("\nĐược cấp cho: ${owners.ifEmpty { "Chưa cấp quyền" }}")
                }
                card.addView(TextView(ctx).apply {
                    text = detailText
                    textSize = 13f
                    setTextColor(UiTheme.TEXT_SECONDARY)
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
                })

                // Hàng nút tác vụ
                val actRow1 = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 8))
                    addView(UiTheme.createPrimaryButton(ctx, "Gửi số đo thử") {
                        onSendTestReading(d.id)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                        }
                    })
                    addView(UiTheme.createSecondaryButton(ctx, "Tạo lại khóa API") {
                        onRotateKey(d.id)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                }
                card.addView(actRow1)

                card.addView(
                    UiTheme.createSecondaryButton(
                        ctx,
                        "Xóa thiết bị ${d.name}",
                        textColor = UiTheme.RED,
                        borderColor = UiTheme.RED_BORDER,
                        bgColor = UiTheme.RED_LIGHT
                    ) { onDeleteDevice(d.id) }
                )

                // Phần cấp quyền thành viên ngay trong thẻ thiết bị
                card.addView(UiTheme.createDivider(ctx))
                card.addView(TextView(ctx).apply {
                    text = "Cấp quyền xem thiết bị cho thành viên:"
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 6))
                })

                for (m in members) {
                    val assigned = d.assignedMemberIds.contains(m.id)
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 4))
                        addView(TextView(ctx).apply {
                            text = "${m.name} (${m.age()} tuổi)"
                            textSize = 13.5f
                            setTextColor(UiTheme.TEXT_PRIMARY)
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        addView(Switch(ctx).apply {
                            isChecked = assigned
                            setOnCheckedChangeListener { _, _ ->
                                onToggleMemberAccess(d.id, m.id)
                            }
                        })
                    }
                    card.addView(row)
                }

                root.addView(card)
            }
        }

        // 3. Khung hiển thị Khóa API & Mã cấu hình FH1 (nếu vừa tạo mới hoặc tạo lại khóa)
        if (highlightedDeviceKey != null) {
            val setupCode = SetupCode.build(highlightedDeviceKey.id, highlightedDeviceKey.apiKey)
            val keyCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
            keyCard.addView(UiTheme.createSectionHeader(ctx, "Khóa API của ${highlightedDeviceKey.name}", "Device ID: ${highlightedDeviceKey.id}"))
            keyCard.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    "Khóa API:\n${highlightedDeviceKey.apiKey}\n\nMã cấu hình ESP32 (FH1):\n$setupCode",
                    UiTheme.BLUE_LIGHT,
                    UiTheme.TEXT_PRIMARY,
                    UiTheme.BLUE_BORDER
                )
            )
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(UiTheme.createPrimaryButton(ctx, "Sao chép mã FH1") {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("SetupCode", setupCode))
                    onToast("Đã sao chép mã cấu hình FH1.")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(0, 0, UiTheme.dp(ctx, 8), 0)
                    }
                })
                addView(UiTheme.createSecondaryButton(ctx, "Đóng") { onDismissKeyPanel() })
            }
            keyCard.addView(row)
            root.addView(keyCard)
        }

        // 4. Form Thêm thiết bị mới
        val addCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
        addCard.addView(UiTheme.createSectionHeader(ctx, "Thêm thiết bị IoT mới", "Tạo ID thiết bị và khóa API cho trạm đo ESP32"))
        val (nameBox, etName) = UiTheme.createLabeledInput(ctx, "Tên thiết bị", "Ví dụ: ESP32 phòng ngủ")
        val (modelBox, etModel) = UiTheme.createLabeledInput(ctx, "Cảm biến / Mô hình", "ESP32 + Serial Monitor / MAX30102")
        addCard.addView(nameBox)
        addCard.addView(modelBox)
        addCard.addView(UiTheme.createPrimaryButton(ctx, "+ Tạo thiết bị") {
            onCreateDevice(etName.text.toString(), etModel.text.toString())
        })
        root.addView(addCard)

        return root
    }
}
