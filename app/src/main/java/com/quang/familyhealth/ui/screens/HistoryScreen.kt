package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Lịch sử đo (Nhật ký sức khỏe).
 * Hiển thị toàn bộ các lượt đo theo thời gian thực, hỗ trợ lọc theo thành viên
 * và xuất toàn bộ dữ liệu ra file CSV.
 */
object HistoryScreen {

    fun build(
        ctx: Context,
        ownMemberId: Long = -1L,
        members: List<Member>,
        measurements: List<Measurement>,
        selectedMemberFilter: Long?,
        onChangeFilter: (Long?) -> Unit,
        onSelectMeasurement: (Long) -> Unit,
        onExportCsv: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Thanh đầu: số lượng + nút xuất CSV
        val headerCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(UiTheme.createSectionHeader(ctx, "Nhật ký sức khỏe", "${measurements.size} lượt đo đã lưu").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(UiTheme.createPrimaryButton(ctx, "Xuất CSV") { onExportCsv() })
        }
        headerCard.addView(topRow)

        // Dải chip lọc theo từng thành viên
        if (members.size > 1) {
            val hScroll = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(0, UiTheme.dp(ctx, 8), 0, 0)
            }
            val chipsRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }

            fun chip(label: String, active: Boolean, onClick: () -> Unit): TextView {
                return TextView(ctx).apply {
                    text = label
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                    background = UiTheme.roundedBg(
                        if (active) UiTheme.BLUE else UiTheme.CHIP_BG,
                        50,
                        if (active) null else UiTheme.BORDER,
                        1,
                        ctx
                    )
                    setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 7), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 7))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, UiTheme.dp(ctx, 8), 0) }
                    isClickable = true
                    setOnClickListener { onClick() }
                }
            }

            chipsRow.addView(chip("Tất cả", selectedMemberFilter == null) { onChangeFilter(null) })
            for (m in members) {
                chipsRow.addView(chip(if (m.id == ownMemberId) "Tôi" else m.name, selectedMemberFilter == m.id) { onChangeFilter(m.id) })
            }
            hScroll.addView(chipsRow)
            headerCard.addView(hScroll)
        }
        root.addView(headerCard)

        val filtered = if (selectedMemberFilter == null) measurements
        else measurements.filter { it.memberId == selectedMemberFilter }

        if (filtered.isEmpty()) {
            val emptyCard = UiTheme.createCard(ctx)
            emptyCard.addView(TextView(ctx).apply {
                text = "Chưa có dữ liệu đo cho bộ lọc hiện tại."
                textSize = 13.5f
                setTextColor(UiTheme.TEXT_MUTED)
                gravity = Gravity.CENTER
            })
            root.addView(emptyCard)
            return root
        }

        val memberMap = members.associateBy { it.id }
        for (r in filtered) {
            val m = memberMap[r.memberId]
            val isIot = r.source.contains("IoT", true)
            val card = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 10).apply {
                isClickable = true
                isFocusable = true
                setOnClickListener { onSelectMeasurement(r.id) }
            }

            val rowTop = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(AvatarView.create(ctx, m?.name ?: "?", m?.avatar ?: 0, 34, m?.avatarBase64).apply {
                    (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 10), 0)
                })
                val titleCol = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(ctx).apply {
                        text = if (m != null) (if (m.id == ownMemberId) "Tôi" else m.name) else "Thành viên #${r.memberId}"
                        textSize = 14.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(UiTheme.TEXT_PRIMARY)
                    })
                    addView(TextView(ctx).apply {
                        text = "${r.formattedDate()} · ${r.formattedTime()}"
                        textSize = 12f
                        setTextColor(UiTheme.TEXT_MUTED)
                    })
                }
                addView(titleCol)
                addView(
                    UiTheme.createBadge(
                        ctx,
                        r.source,
                        if (isIot) UiTheme.GREEN_LIGHT else UiTheme.BLUE_LIGHT,
                        if (isIot) UiTheme.GREEN else UiTheme.BLUE
                    )
                )
            }
            card.addView(rowTop)
            card.addView(UiTheme.createDivider(ctx))

            val metricsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                fun stat(label: String, value: String, warn: Boolean = false): LinearLayout {
                    return LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = label
                            textSize = 11f
                            setTextColor(UiTheme.TEXT_MUTED)
                        })
                        addView(TextView(ctx).apply {
                            text = value
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(if (warn) UiTheme.RED else UiTheme.TEXT_PRIMARY)
                        })
                    }
                }
                addView(stat("Cân nặng", "${r.weight} kg"))
                addView(stat("Huyết áp", "${r.systolic}/${r.diastolic}", r.systolic >= 140 || r.diastolic >= 90))
                addView(stat("Nhịp tim", "${r.pulse} bpm", r.pulse > 100 || r.pulse < 60))
            }
            card.addView(metricsRow)
            root.addView(card)
        }

        return root
    }
}
