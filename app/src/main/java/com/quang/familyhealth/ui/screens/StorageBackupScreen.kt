package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.data.LocalRepository
import com.quang.familyhealth.network.ServerSyncClient
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Quản lý Dữ liệu, Lưu trữ cục bộ & Đồng bộ Server Python + SQLite (Lê Quang).
 */
object StorageBackupScreen {

    fun build(
        ctx: Context,
        stats: LocalRepository.StorageStats,
        jsonPreview: String,
        serverHost: String,
        serverStatusText: String?,
        onSaveServerHost: (String) -> Unit,
        onManualSync: () -> Unit,
        onExportCsv: () -> Unit,
        onResetDemoData: () -> Unit,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        // 1. Khung đồng bộ Cloud Internet (Không cần Laptop) & Tự xóa sau 14 ngày
        val serverCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        serverCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Đồng bộ Đa điện thoại qua Internet (Cloud 24/7 — Không cần Laptop)",
                "Lưu trên điện thoại trước, tự đồng bộ khi có Wi-Fi/4G. Lịch sử đo sau 30 ngày tự động xóa."
            )
        )
        if (!serverStatusText.isNullOrEmpty()) {
            val isOk = serverStatusText.startsWith("✓")
            serverCard.addView(
                UiTheme.createNoticeBox(
                    ctx,
                    serverStatusText,
                    if (isOk) UiTheme.GREEN_LIGHT else UiTheme.ORANGE_LIGHT,
                    if (isOk) UiTheme.GREEN else UiTheme.ORANGE,
                    if (isOk) UiTheme.GREEN_BORDER else UiTheme.ORANGE_BORDER
                )
            )
        }
        val (srvBox, etServer) = UiTheme.createLabeledInput(
            ctx,
            label = "Địa chỉ Cloud / Server đồng bộ",
            hint = "VD: cloud://fh-nhom32-2026 hoặc link Firebase / IP LAN",
            initialValue = serverHost
        )
        serverCard.addView(srvBox)
        val srvRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        srvRow.addView(UiTheme.createPrimaryButton(ctx, "Kết nối & Lưu") {
            onSaveServerHost(ServerSyncClient.normalizeBaseUrl(etServer.text.toString()))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, UiTheme.dp(ctx, 5), 0)
            }
        })
        srvRow.addView(UiTheme.createSecondaryButton(ctx, "Cloud Mặc định") {
            etServer.setText(ServerSyncClient.DEFAULT_CLOUD_HOST)
            onSaveServerHost(ServerSyncClient.DEFAULT_CLOUD_HOST)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f).apply {
                setMargins(0, 0, UiTheme.dp(ctx, 5), 0)
            }
        })
        srvRow.addView(UiTheme.createSecondaryButton(ctx, "Kéo mới") { onManualSync() })
        serverCard.addView(srvRow)
        serverCard.addView(
            UiTheme.createSecondaryButton(ctx, "Chuyển sang chế độ Offline (Chỉ lưu máy này)") {
                etServer.setText("")
                onSaveServerHost("")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, UiTheme.dp(ctx, 8), 0, 0) }
            }
        )
        root.addView(serverCard)

        val infoCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        infoCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Kho lưu trữ dữ liệu cục bộ",
                "Toàn bộ dữ liệu được cô lập trong vùng nhớ riêng của ứng dụng (Internal Storage)."
            )
        )

        val sizeText = if (stats.fileSizeBytes < 1024) "${stats.fileSizeBytes} bytes"
        else String.format("%.2f KB (%d bytes)", stats.fileSizeBytes / 1024.0, stats.fileSizeBytes)

        infoCard.addView(
            UiTheme.createNoticeBox(
                ctx,
                "Tệp CSDL: ${stats.filePath}\nDung lượng hiện tại: $sizeText",
                UiTheme.BLUE_LIGHT,
                UiTheme.TEXT_PRIMARY,
                UiTheme.BLUE_BORDER
            )
        )

        fun countRow(label: String, count: Int) {
            val r = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiTheme.dp(ctx, 6), 0, UiTheme.dp(ctx, 6))
                addView(TextView(ctx).apply {
                    text = label; textSize = 13.5f; setTextColor(UiTheme.TEXT_SECONDARY)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(ctx).apply {
                    text = "$count bản ghi"; textSize = 13.5f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.TEXT_PRIMARY)
                })
            }
            infoCard.addView(r)
            infoCard.addView(UiTheme.createDivider(ctx))
        }

        countRow("Bảng Hồ sơ thành viên (members)", stats.memberCount)
        countRow("Bảng Tài khoản & phân quyền (accounts)", stats.accountCount)
        countRow("Bảng Lượt đo sức khỏe (measurements)", stats.measurementCount)
        countRow("Bảng Thiết bị IoT (devices)", stats.deviceCount)

        infoCard.addView(UiTheme.createPrimaryButton(ctx, "Xuất dữ liệu lịch sử ra CSV") { onExportCsv() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, UiTheme.dp(ctx, 10), 0, UiTheme.dp(ctx, 8)) }
        })
        infoCard.addView(
            UiTheme.createSecondaryButton(
                ctx,
                "Khôi phục dữ liệu ban đầu",
                textColor = UiTheme.RED,
                borderColor = UiTheme.RED_BORDER,
                bgColor = UiTheme.RED_LIGHT
            ) { onResetDemoData() }
        )
        root.addView(infoCard)

        val previewCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        previewCard.addView(UiTheme.createSectionHeader(ctx, "Xem trước cấu trúc tệp JSON"))
        previewCard.addView(TextView(ctx).apply {
            text = jsonPreview
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.TEXT_PRIMARY)
            background = UiTheme.roundedBg(UiTheme.SURFACE_SUBTLE, 8, UiTheme.BORDER, 1, ctx)
            setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 10))
        })
        root.addView(previewCard)

        root.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại Cài đặt") { onBack() })
        return root
    }
}
