package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.model.AlertThresholds
import com.quang.familyhealth.model.Measurement
import com.quang.familyhealth.model.Member
import com.quang.familyhealth.ui.components.UiTheme
import java.util.Locale

/**
 * Màn hình Chi tiết cảnh báo & Lời khuyên xử lý (Nguyễn Cao Quốc Huy).
 * Phân tích cụ thể từng chỉ số vượt ngưỡng (Huyết áp cao/thấp, Nhịp tim nhanh/chậm, BMI)
 * và đưa ra khuyến nghị hành động rõ ràng (giảm muối, nghỉ ngơi, uống nước ấm, đi khám...).
 */
object AlertDetailScreen {

    fun buildAdviceList(r: Measurement, member: Member?, thresholds: AlertThresholds): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        if (r.systolic >= thresholds.maxSystolic || r.diastolic >= thresholds.maxDiastolic) {
            list.add(
                "Huyết áp cao (${r.systolic}/${r.diastolic} mmHg ≥ ${thresholds.maxSystolic}/${thresholds.maxDiastolic})" to
                    "Ngồi nghỉ ngơi yên tĩnh 15 phút rồi đo lại; hạn chế ăn mặn/giảm muối, tránh căng thẳng và chất kích thích. Nếu duy trì ở mức cao nhiều lần, nên đi khám bác sĩ."
            )
        } else if (r.systolic < thresholds.minSystolic || r.diastolic < thresholds.minDiastolic) {
            list.add(
                "Huyết áp thấp (${r.systolic}/${r.diastolic} mmHg < ${thresholds.minSystolic}/${thresholds.minDiastolic})" to
                    "Ngồi hoặc nằm kê cao chân, uống thêm nước ấm hoặc trà gừng nhẹ, tránh đứng dậy đột ngột."
            )
        }
        if (r.pulse > thresholds.maxPulse) {
            list.add(
                "Nhịp tim nhanh (${r.pulse} bpm > ${thresholds.maxPulse})" to
                    "Hít thở sâu chậm, nghỉ ngơi nơi thoáng mát, hạn chế cà phê/trà đặc. Theo dõi lại sau 10-15 phút."
            )
        } else if (r.pulse < thresholds.minPulse) {
            list.add(
                "Nhịp tim chậm (${r.pulse} bpm < ${thresholds.minPulse})" to
                    "Nếu không phải vận động viên và có kèm chóng mặt, mệt mỏi hoặc khó thở, hãy liên hệ cơ sở y tế."
            )
        }
        if (member != null) {
            val bmi = member.calcBmi(r.weight)
            val label = member.bmiLabel(bmi, thresholds.useAsianBmi)
            if (label != "Bình thường") {
                val tip = when (label) {
                    "Thiếu cân" -> "Bổ sung dinh dưỡng đủ nhóm chất, chia nhỏ bữa ăn và tập luyện tăng cơ."
                    "Thừa cân" -> "Kiểm soát tinh bột, tăng rau xanh và duy trì đi bộ/vận động ít nhất 30 phút mỗi ngày."
                    else -> "Xây dựng chế độ ăn giảm calo lành mạnh và tham khảo tư vấn dinh dưỡng/y tế định kỳ."
                }
                list.add("Chỉ số BMI ${String.format(Locale.US, "%.1f", bmi)} ($label)" to tip)
            }
        }
        return list
    }

    fun build(
        ctx: Context,
        measurement: Measurement?,
        member: Member?,
        thresholds: AlertThresholds,
        onOpenGuide: () -> Unit,
        onBack: () -> Unit
    ): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        if (measurement == null) {
            val emptyCard = UiTheme.createCard(ctx)
            emptyCard.addView(TextView(ctx).apply {
                text = "Không tìm thấy thông tin cảnh báo."
                textSize = 14f; setTextColor(UiTheme.TEXT_MUTED)
                setPadding(0, 0, 0, UiTheme.dp(ctx, 10))
            })
            emptyCard.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại Cảnh báo") { onBack() })
            root.addView(emptyCard)
            return root
        }

        val headCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        headCard.addView(
            UiTheme.createSectionHeader(
                ctx,
                "Chi tiết cảnh báo · ${member?.name ?: "Thành viên"}",
                "Đo lúc ${measurement.formattedTime()} ngày ${measurement.formattedDate()} (${measurement.source})"
            )
        )
        headCard.addView(
            UiTheme.createNoticeBox(
                ctx,
                "Huyết áp: ${measurement.systolic}/${measurement.diastolic} mmHg · Nhịp tim: ${measurement.pulse} bpm · Cân nặng: ${measurement.weight} kg",
                UiTheme.ORANGE_LIGHT,
                UiTheme.ORANGE,
                UiTheme.ORANGE_BORDER
            )
        )
        root.addView(headCard)

        val adviceCard = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
        adviceCard.addView(UiTheme.createSectionHeader(ctx, "Phân tích & Lời khuyên sức khỏe"))

        val advices = buildAdviceList(measurement, member, thresholds)
        if (advices.isEmpty()) {
            adviceCard.addView(TextView(ctx).apply {
                text = "Các chỉ số hiện tại đều nằm trong ngưỡng cài đặt an toàn."
                textSize = 13.5f; setTextColor(UiTheme.GREEN)
            })
        } else {
            advices.forEachIndexed { idx, (title, tip) ->
                if (idx > 0) adviceCard.addView(UiTheme.createDivider(ctx))
                adviceCard.addView(TextView(ctx).apply {
                    text = "⚠ $title"
                    textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(UiTheme.RED)
                    setPadding(0, UiTheme.dp(ctx, 4), 0, UiTheme.dp(ctx, 4))
                })
                adviceCard.addView(TextView(ctx).apply {
                    text = tip
                    textSize = 13.5f; setTextColor(UiTheme.TEXT_PRIMARY)
                    setPadding(0, 0, 0, UiTheme.dp(ctx, 6))
                })
            }
        }
        root.addView(adviceCard)

        val actCard = UiTheme.createCard(ctx, paddingDp = 14, bottomMarginDp = 12)
        actCard.addView(UiTheme.createPrimaryButton(ctx, "Xem Cẩm nang & cách đo chuẩn") { onOpenGuide() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, UiTheme.dp(ctx, 8)) }
        })
        actCard.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại danh sách Cảnh báo") { onBack() })
        root.addView(actCard)

        return root
    }
}
