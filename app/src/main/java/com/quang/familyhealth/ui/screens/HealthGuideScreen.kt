package com.quang.familyhealth.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.quang.familyhealth.ui.components.UiTheme

/**
 * Màn hình Cẩm nang & Lời khuyên sức khỏe (Nguyễn Cao Quốc Huy).
 * Cung cấp bảng chỉ số tham khảo theo chuẩn y tế và hướng dẫn đo đúng cách.
 */
object HealthGuideScreen {

    fun build(ctx: Context, onBack: () -> Unit): View {
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun sectionCard(title: String, subtitle: String, body: String): LinearLayout {
            val card = UiTheme.createCard(ctx, paddingDp = 16, bottomMarginDp = 12)
            card.addView(UiTheme.createSectionHeader(ctx, title, subtitle))
            card.addView(TextView(ctx).apply {
                text = body
                textSize = 13.5f
                setTextColor(UiTheme.TEXT_PRIMARY)
                setLineSpacing(0f, 1.25f)
            })
            return card
        }

        root.addView(
            sectionCard(
                "1. Chỉ số BMI (Body Mass Index)",
                "Công thức: Cân nặng (kg) / [Chiều cao (m)]²",
                "• < 18.5: Thiếu cân — cần tăng cường dinh dưỡng cân đối.\n" +
                    "• 18.5 – 24.9 (hoặc 22.9 chuẩn Châu Á): Bình thường.\n" +
                    "• 25.0 – 29.9 (hoặc 23.0 – 24.9 Châu Á): Thừa cân.\n" +
                    "• ≥ 30.0 (hoặc ≥ 25.0 Châu Á): Béo phì — nên kiểm soát chế độ ăn và tập luyện."
            )
        )

        root.addView(
            sectionCard(
                "2. Huyết áp (mmHg)",
                "Ngưỡng tham khảo người trưởng thành lúc nghỉ ngơi",
                "• Bình thường: Tâm thu 90 – 129 mmHg và Tâm trương 60 – 84 mmHg.\n" +
                    "• Cần chú ý / Tăng huyết áp: Tâm thu ≥ 140 mmHg hoặc Tâm trương ≥ 90 mmHg.\n" +
                    "• Huyết áp thấp: < 90/60 mmHg.\n" +
                    "• Lưu ý: Không uống cà phê, hút thuốc hoặc vận động mạnh trong 30 phút trước khi đo."
            )
        )

        root.addView(
            sectionCard(
                "3. Nhịp tim lúc nghỉ (bpm)",
                "Số lần tim đập trong 1 phút",
                "• Bình thường: 60 – 100 nhịp/phút.\n" +
                    "• Nhịp tim nhanh (> 100 bpm): Có thể do căng thẳng, thiếu ngủ, sốt hoặc chất kích thích.\n" +
                    "• Nhịp tim chậm (< 60 bpm): Phổ biến ở người tập thể thao thường xuyên; nếu kèm chóng mặt cần đi khám."
            )
        )

        root.addView(
            UiTheme.createNoticeBox(
                ctx,
                "Khuyến cáo: Thông tin trong ứng dụng giúp gia đình tự theo dõi xu hướng sức khỏe tại nhà, không thay thế chẩn đoán của bác sĩ chuyên khoa.",
                UiTheme.ORANGE_LIGHT,
                UiTheme.ORANGE,
                UiTheme.ORANGE_BORDER
            )
        )

        root.addView(UiTheme.createSecondaryButton(ctx, "← Quay lại") { onBack() })
        return root
    }
}
