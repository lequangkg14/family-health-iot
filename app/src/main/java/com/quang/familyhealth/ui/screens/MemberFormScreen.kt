package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.AvatarView
import com.quang.familyhealth.ui.components.UiTheme
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Màn hình Thêm / Chỉnh sửa hồ sơ thành viên (Lê Quang).
 * - Hỗ trợ chọn màu ảnh đại diện (AvatarView) trực quan.
 * - Kiểm tra tính hợp lệ chặt chẽ: tên không trống, ngày sinh hợp lệ không ở tương lai (tuổi > 0),
 *   chiều cao và cân nặng nếu có. User mới có thể bổ sung hai chỉ số này sau.
 */
object MemberFormScreen {

    /** Giữ cả dữ liệu đang nhập dở khi chọn ảnh hoặc khi gia đình được đồng bộ. */
    class Draft(member: Member?, totalMembers: Int, val afterRegistration: Boolean = false) {
        val memberId = member?.id
        var name = member?.name.orEmpty()
        var birth = member?.birth.orEmpty()
        var gender = member?.gender ?: "Nam"
        var height = member?.height?.takeIf { it > 0 }?.toString().orEmpty()
        var weight = member?.weight?.takeIf { it > 0 }?.toString().orEmpty()
        var avatar = member?.avatar ?: (totalMembers % 4)
        var avatarBase64 = member?.avatarBase64

        fun parseMeasurement(raw: String, range: ClosedFloatingPointRange<Double>, previous: Double?): Double? {
            if (afterRegistration && raw.isBlank()) return previous ?: 0.0
            return raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in range }
        }
    }

    fun build(
        ctx: Context,
        isAdmin: Boolean,
        editing: Member?,
        totalMembers: Int,
        draft: Draft,
        onPickAvatarPhoto: () -> Unit,
        onClearAvatarPhoto: () -> Unit,
        onSave: (Member) -> Unit,
        onDelete: ((Member) -> Unit)?,
        onCancel: () -> Unit,
        onError: (String) -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)

        card.addView(
            UiTheme.createSectionHeader(
                ctx,
                when {
                    draft.afterRegistration -> "Chỉnh sửa hồ sơ cá nhân & ảnh đại diện"
                    editing == null -> "Thêm thành viên mới"
                    else -> "Chỉnh sửa hồ sơ (${editing.name})"
                },
                if (draft.afterRegistration) "Tài khoản đã được tạo. Hãy bổ sung thông tin cơ bản của bạn."
                else "Thông tin hồ sơ được lưu cục bộ trong bộ nhớ điện thoại."
            )
        )

        val draftAvatarBase64 = draft.avatarBase64
        val avatarPreviewRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 12))
        }
        fun renderAvatarPreview(nameForAvatar: String) {
            avatarPreviewRow.removeAllViews()
            avatarPreviewRow.addView(AvatarView.create(ctx, nameForAvatar, draft.avatar, 58, draftAvatarBase64).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, UiTheme.dp(ctx, 12), 0)
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(ctx).apply {
                    text = if (!draftAvatarBase64.isNullOrBlank()) {
                        "Đang dùng ảnh đại diện từ thư viện điện thoại"
                    } else {
                        "Ảnh đại diện chữ cái · Hoặc chọn ảnh từ điện thoại"
                    }
                    textSize = 12f
                    setTextColor(UiTheme.TEXT_SECONDARY)
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 6))
                })
                val btnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                btnRow.addView(UiTheme.createSecondaryButton(
                    ctx,
                    if (!draftAvatarBase64.isNullOrBlank()) "Đổi ảnh" else "Chọn ảnh đại diện",
                    textColor = UiTheme.BLUE,
                    borderColor = UiTheme.BLUE_BORDER,
                    bgColor = UiTheme.BLUE_LIGHT
                ) { onPickAvatarPhoto() }.apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, 0, UiTheme.dp(ctx, 6), 0)
                    }
                })
                if (!draftAvatarBase64.isNullOrBlank()) {
                    btnRow.addView(UiTheme.createSecondaryButton(
                        ctx,
                        "Xóa ảnh",
                        textColor = UiTheme.RED,
                        borderColor = UiTheme.RED_BORDER,
                        bgColor = UiTheme.RED_LIGHT
                    ) { onClearAvatarPhoto() })
                }
                addView(btnRow)
            }
            avatarPreviewRow.addView(col)
        }
        renderAvatarPreview(draft.name.ifBlank { "A" })
        card.addView(avatarPreviewRow)

        val (nameBox, etName) = UiTheme.createLabeledInput(
            ctx,
            "Họ và tên",
            "Nhập tên thành viên",
            draft.name
        )
        val (birthBox, etBirth) = UiTheme.createLabeledInput(
            ctx,
            "Ngày sinh (YYYY-MM-DD)",
            "VD: 1998-05-12",
            draft.birth
        )
        val optional = if (draft.afterRegistration) " · Không bắt buộc" else ""
        val (heightBox, etHeight) = UiTheme.createLabeledInput(
            ctx,
            "Chiều cao (cm)$optional",
            "VD: 165",
            draft.height,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val (weightBox, etWeight) = UiTheme.createLabeledInput(
            ctx,
            "Cân nặng (kg)$optional",
            "VD: 60",
            draft.weight,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        etName.doAfterTextChanged { draft.name = it.toString() }
        etBirth.doAfterTextChanged { draft.birth = it.toString() }
        etHeight.doAfterTextChanged { draft.height = it.toString() }
        etWeight.doAfterTextChanged { draft.weight = it.toString() }

        val genders = listOf("Nam", "Nữ", "Khác", "Chưa cập nhật")
        val genderSpinner = Spinner(ctx).apply {
            adapter = UiTheme.createSpinnerAdapter(ctx, genders)
            setSelection(genders.indexOf(draft.gender).coerceAtLeast(0), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    draft.gender = genders[pos]
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }

        val avatarLabels = listOf("Màu xanh dương", "Màu xanh ngọc", "Màu cam", "Màu tím")
        val avatarSpinner = Spinner(ctx).apply {
            adapter = UiTheme.createSpinnerAdapter(ctx, avatarLabels)
            setSelection(draft.avatar.coerceIn(0, 3), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    draft.avatar = pos
                    renderAvatarPreview(etName.text.toString().ifBlank { editing?.name ?: "A" })
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }

        card.addView(nameBox)
        card.addView(birthBox)
        card.addView(TextView(ctx).apply {
            text = "Giới tính"; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.TEXT_SECONDARY)
        })
        card.addView(genderSpinner)
        card.addView(TextView(ctx).apply {
            text = "Màu ảnh đại diện"; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.TEXT_SECONDARY)
            setPadding(0, UiTheme.dp(ctx, 8), 0, 0)
        })
        card.addView(avatarSpinner)
        card.addView(heightBox)
        card.addView(weightBox)

        card.addView(UiTheme.createPrimaryButton(ctx, if (editing == null) "Thêm thành viên" else "Lưu thay đổi") {
            val name = etName.text.toString().trim()
            val birth = etBirth.text.toString().trim()

            if (name.isEmpty()) {
                onError("Vui lòng nhập họ tên.")
                return@createPrimaryButton
            }
            if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(birth)) {
                onError("Ngày sinh phải theo định dạng YYYY-MM-DD (ví dụ 1998-05-12).")
                return@createPrimaryButton
            }
            val dob = try {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(birth)
            } catch (_: Exception) {
                null
            }
            if (dob == null || dob.time >= System.currentTimeMillis()) {
                onError("Ngày sinh không hợp lệ hoặc lớn hơn ngày hiện tại (tuổi phải > 0).")
                return@createPrimaryButton
            }
            val h = draft.parseMeasurement(draft.height, 50.0..250.0, editing?.height)
            if (h == null) {
                onError("Chiều cao phải nằm trong khoảng 50–250 cm.")
                return@createPrimaryButton
            }
            val w = draft.parseMeasurement(draft.weight, 10.0..300.0, editing?.weight)
            if (w == null) {
                onError("Cân nặng phải nằm trong khoảng 10–300 kg.")
                return@createPrimaryButton
            }

            onSave(
                Member(
                    id = editing?.id ?: System.currentTimeMillis(),
                    name = name,
                    birth = birth,
                    gender = draft.gender,
                    height = h,
                    weight = w,
                    avatar = draft.avatar,
                    familyCode = editing?.familyCode ?: "FAM-2026",
                    avatarBase64 = draftAvatarBase64
                )
            )
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, UiTheme.dp(ctx, 8), 0, UiTheme.dp(ctx, 8)) }
        })

        if (isAdmin && editing != null && totalMembers > 1 && onDelete != null) {
            card.addView(
                UiTheme.createSecondaryButton(
                    ctx,
                    "Xóa hồ sơ ${editing.name}",
                    textColor = UiTheme.RED,
                    borderColor = UiTheme.RED_BORDER,
                    bgColor = UiTheme.RED_LIGHT
                ) { onDelete(editing) }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
                }
            )
        }

        val cancelLabel = if (draft.afterRegistration) "Để sau" else "← Hủy & quay lại"
        card.addView(UiTheme.createSecondaryButton(ctx, cancelLabel) { onCancel() })
        root.addView(card)
        return root
    }
}
