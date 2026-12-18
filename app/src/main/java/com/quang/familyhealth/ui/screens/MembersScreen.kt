package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.model.FamilyRequest
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Hồ sơ gia đình (Nguyễn Đình Vũ).
 * - Tìm kiếm theo tên/tuổi, lọc Giới tính & Nhóm tuổi, ưu tiên cảnh báo lên đầu.
 * - Phía User: nhận lời mời vào gia đình từ Admin (Chấp nhận / Từ chối) hoặc nhập mã FAM-XXXX xin gia nhập.
 */
object MembersScreen {

    fun build(
        ctx: Context,
        isAdmin: Boolean,
        ownMemberId: Long,
        familyCode: String,
        members: List<Member>,
        measurements: List<Measurement>,
        thresholds: AlertThresholds,
        pendingRequests: List<FamilyRequest>,
        searchQuery: String,
        onSearchChanged: (String) -> Unit,
        onEditProfile: (Member?) -> Unit,
        onViewDetail: (Long) -> Unit,
        onViewCharts: (Long) -> Unit,
        onJoinByCode: (String) -> Unit,
        onRespondRequest: (requestId: Long, accept: Boolean) -> Unit
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Thẻ Lời mời / Xin vào gia đình 2 chiều cho User (tự ẩn hoàn toàn khi đã vào gia đình FAM-XXXX)
        val inFamily = familyCode.startsWith("FAM-", ignoreCase = true)
        if (!isAdmin && !inFamily) {
            for (req in pendingRequests) {
                if (req.direction == "ADMIN_INVITE") {
                    val invCard = UiTheme.createCard(ctx, paddingDp = 15, bottomMarginDp = 12)
                    invCard.addView(
                        UiTheme.createSectionHeader(
                            ctx,
                            "Lời mời gia nhập gia đình (${req.familyCode})",
                            "${req.adminName} mời bạn tham gia gia đình. Bấm Chấp nhận để liên kết."
                        )
                    )
                    val btnRow = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(UiTheme.createPrimaryButton(ctx, "Chấp nhận") {
                            onRespondRequest(req.id, true)
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                            }
                        })
                        addView(
                            UiTheme.createSecondaryButton(
                                ctx, "Từ chối",
                                textColor = UiTheme.RED, borderColor = UiTheme.RED_BORDER, bgColor = UiTheme.RED_LIGHT
                            ) { onRespondRequest(req.id, false) }
                        )
                    }
                    invCard.addView(btnRow)
                    root.addView(invCard)
                }
            }

            val joinCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
            val waitingJoin = pendingRequests.firstOrNull { it.direction == "USER_JOIN" }
            if (waitingJoin != null) {
                joinCard.addView(
                    UiTheme.createNoticeBox(
                        ctx,
                        "⏳ Đã gửi yêu cầu gia nhập gia đình ${waitingJoin.familyCode}. Đang chờ Admin duyệt.",
                        UiTheme.ORANGE_LIGHT,
                        UiTheme.ORANGE,
                        UiTheme.ORANGE_BORDER
                    )
                )
            } else {
                joinCard.addView(
                    UiTheme.createSectionHeader(
                        ctx,
                        "Gia nhập gia đình",
                        "Nhập mã gia đình (VD: FAM-2026) từ Admin để xin tham gia. Sau khi vào sẽ tự ẩn khung này."
                    )
                )
                val (codeBox, etCode) = UiTheme.createLabeledInput(ctx, "Mã gia đình", "VD: FAM-2026")
                joinCard.addView(codeBox)
                joinCard.addView(UiTheme.createPrimaryButton(ctx, "Gửi yêu cầu tham gia") {
                    onJoinByCode(etCode.text.toString())
                })
            }
            root.addView(joinCard)
        }

        var genderFilter = "Tất cả"
        var ageFilter = "Mọi tuổi"

        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val filterContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun hasAlert(memberId: Long): Boolean {
            val latest = measurements.firstOrNull { it.memberId == memberId }
            return latest?.isAlert(thresholds) == true
        }

        fun renderList(query: String) {
            listContainer.removeAllViews()
            val q = query.trim().lowercase(Locale.getDefault())
            val filtered = members
                .filter { m ->
                    val matchText = q.isEmpty() || "${m.name} ${m.age()}".lowercase(Locale.getDefault()).contains(q)
                    val matchGender = genderFilter == "Tất cả" || m.gender == genderFilter
                    val age = m.age()
                    val matchAge = when (ageFilter) {
                        "< 18" -> age < 18
                        "18 - 50" -> age in 18..50
                        "> 50" -> age > 50
                        else -> true
                    }
                    matchText && matchGender && matchAge
                }
                .sortedByDescending { hasAlert(it.id) }

            if (filtered.isEmpty()) {
                val emptyCard = UiTheme.createCard(ctx)
                emptyCard.addView(TextView(ctx).apply {
                    text = "Không tìm thấy thành viên phù hợp."
                    textSize = 13.5f
                    setTextColor(UiTheme.TEXT_MUTED)
                    gravity = Gravity.CENTER
                })
                listContainer.addView(emptyCard)
                return
            }

            for (m in filtered) {
                val alert = hasAlert(m.id)
                val canEdit = isAdmin || m.id == ownMemberId
                val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12).apply {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onViewDetail(m.id) }
                }

                val topRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(AvatarView.create(ctx, m.name, m.avatar, 44, m.avatarBase64).apply {
                        (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 12), 0)
                    })
                    val info = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        addView(TextView(ctx).apply {
                            text = if (m.id == ownMemberId) "Tôi" else m.name
                            textSize = 16f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(UiTheme.TEXT_PRIMARY)
                        })
                        addView(TextView(ctx).apply {
                            text = if (m.birth.isBlank()) {
                                "Chưa cập nhật ngày sinh · ${m.gender}"
                            } else {
                                "${m.age()} tuổi · ${m.gender} · Sinh ${m.birth}"
                            }
                            textSize = 12f
                            setTextColor(UiTheme.TEXT_SECONDARY)
                        })
                    }
                    addView(info)
                    if (alert) {
                        addView(UiTheme.createBadge(ctx, "⚠ Cảnh báo", UiTheme.RED_LIGHT, UiTheme.RED).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { setMargins(0, 0, if (canEdit) UiTheme.dp(ctx, 6) else 0, 0) }
                        })
                    }
                    if (canEdit) {
                        addView(UiTheme.createSecondaryButton(ctx, "Sửa") {
                            onEditProfile(m)
                        })
                    } else {
                        addView(UiTheme.createBadge(ctx, "Chỉ xem", UiTheme.BLUE_LIGHT, UiTheme.BLUE))
                    }
                }
                card.addView(topRow)
                card.addView(UiTheme.createDivider(ctx))

                val latestRec = measurements.firstOrNull { it.memberId == m.id }
                val latestWeight = latestRec?.weight ?: m.weight
                val statsRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 10))
                    fun col(label: String, valText: String): LinearLayout {
                        return LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            addView(TextView(ctx).apply {
                                text = label
                                textSize = 11.5f
                                setTextColor(UiTheme.TEXT_MUTED)
                            })
                            addView(TextView(ctx).apply {
                                text = valText
                                textSize = 15f
                                setTypeface(null, Typeface.BOLD)
                                setTextColor(UiTheme.TEXT_PRIMARY)
                            })
                        }
                    }
                    val bmi = m.calcBmi(latestWeight)
                    addView(col("Chiều cao", if (m.height > 0.0) "${m.height.toInt()} cm" else "--"))
                    addView(col("Cân nặng", if (latestWeight > 0.0) "$latestWeight kg" else "--"))
                    addView(col("BMI", if (bmi > 0.0) String.format(Locale.US, "%.1f", bmi) else "--"))
                }
                card.addView(statsRow)

                val btnRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(
                        UiTheme.createSecondaryButton(
                            ctx,
                            "Chi tiết & Lịch sử",
                            textColor = UiTheme.BLUE,
                            borderColor = UiTheme.BLUE_BORDER,
                            bgColor = UiTheme.BLUE_LIGHT
                        ) { onViewDetail(m.id) }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                            }
                        }
                    )
                    addView(
                        UiTheme.createSecondaryButton(ctx, "Biểu đồ →") { onViewCharts(m.id) }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        }
                    )
                }
                card.addView(btnRow)
                listContainer.addView(card)
            }
        }

        val searchCard = UiTheme.createCard(ctx, paddingDp = 12, bottomMarginDp = 12)
        val searchInput = EditText(ctx).apply {
            hint = "Tìm kiếm theo tên hoặc tuổi..."
            setText(searchQuery)
            setSelection(searchQuery.length)
            textSize = 13.5f
            setTextColor(UiTheme.TEXT_PRIMARY)
            setHintTextColor(UiTheme.TEXT_MUTED)
            background = UiTheme.roundedBg(UiTheme.SURFACE_SUBTLE, 9, UiTheme.BORDER, 1, ctx)
            setPadding(UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 12), UiTheme.dp(ctx, 9))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s?.toString() ?: ""
                    onSearchChanged(q)
                    renderList(q)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchCard.addView(searchInput)

        fun renderFilterChips() {
            filterContainer.removeAllViews()
            if (members.size <= 1) return

            fun buildRow(options: List<String>, current: String, onSelect: (String) -> Unit): LinearLayout {
                return LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, UiTheme.dp(ctx, 8), 0, 0)
                    for (opt in options) {
                        val active = opt == current
                        addView(TextView(ctx).apply {
                            text = opt
                            textSize = 11.5f
                            gravity = Gravity.CENTER
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(if (active) Color.WHITE else UiTheme.TEXT_SECONDARY)
                            background = UiTheme.roundedBg(
                                if (active) UiTheme.BLUE else UiTheme.CHIP_BG,
                                50,
                                if (active) null else UiTheme.BORDER,
                                1,
                                ctx
                            )
                            setPadding(UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 5), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 5))
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(UiTheme.dp(ctx, 2), 0, UiTheme.dp(ctx, 2), 0)
                            }
                            isClickable = true
                            setOnClickListener {
                                onSelect(opt)
                                renderFilterChips()
                                renderList(searchInput.text.toString())
                            }
                        })
                    }
                }
            }
            filterContainer.addView(buildRow(listOf("Tất cả", "Nam", "Nữ"), genderFilter) { genderFilter = it })
            filterContainer.addView(buildRow(listOf("Mọi tuổi", "< 18", "18 - 50", "> 50"), ageFilter) { ageFilter = it })
        }

        renderFilterChips()
        searchCard.addView(filterContainer)

        if (isAdmin) {
            searchCard.addView(UiTheme.createPrimaryButton(ctx, "+ Thêm thành viên mới") {
                onEditProfile(null)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, UiTheme.dp(ctx, 10), 0, 0) }
            })
        }
        root.addView(searchCard)

        renderList(searchQuery)
        root.addView(listContainer)
        return root
    }
}
