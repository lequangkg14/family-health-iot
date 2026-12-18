// Dán vào Google Apps Script của 1 Gmail dùng làm trạm gửi thông báo chung cho cả app.
// Triển khai Ứng dụng web (Execute as: Me, Who has access: Anyone), rồi chạy hàm taoMaKetNoi.
function taoMaKetNoi() {
  const props = PropertiesService.getScriptProperties();
  const manual = (props.getProperty('URL_WEB_APP') || '').trim();
  const raw = manual || ScriptApp.getService().getUrl() || '';
  const url = raw.trim().split(/[?#]/)[0].replace(/\/+$/, '');
  if (!/^https:\/\/script\.google\.com\/macros\/s\/[A-Za-z0-9_-]+\/exec$/.test(url)) {
    const reason = !url ? 'Không tìm thấy URL ứng dụng web.' :
      url.endsWith('/dev') ? 'Đây là URL thử nghiệm /dev.' : 'URL chưa đúng định dạng.';
    throw new Error(reason + ' Vào Triển khai → Quản lý bản triển khai, sao chép URL ứng dụng web ' +
      'có đuôi /exec. Lưu vào Cài đặt dự án → Thuộc tính tập lệnh với tên URL_WEB_APP rồi chạy lại.');
  }
  const key = (Utilities.getUuid() + Utilities.getUuid()).replace(/-/g, '');
  props.setProperty('MA_KET_NOI', url + '#' + key);
  console.log('Đã tạo MA_KET_NOI. Vào Cài đặt dự án → Thuộc tính tập lệnh để sao chép mã.');
}

function reply_(status) {
  return ContentService.createTextOutput(JSON.stringify({status: status}))
    .setMimeType(ContentService.MimeType.JSON);
}

function addressHash_(email) {
  return Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, email.trim().toLowerCase(),
    Utilities.Charset.UTF_8).map(n => ('0' + (n & 255).toString(16)).slice(-2)).join('');
}

const CASE_INFO_ = {
  bp_high: {
    label: 'Huyết áp cao',
    advice: 'Ngồi nghỉ ngơi yên tĩnh 15 phút rồi đo lại; hạn chế ăn mặn, tránh căng thẳng và chất kích thích. Nếu duy trì ở mức cao nhiều lần, nên đi khám bác sĩ.'
  },
  bp_low: {
    label: 'Huyết áp thấp',
    advice: 'Ngồi hoặc nằm kê cao chân, uống thêm nước ấm hoặc trà gừng nhẹ, tránh đứng dậy đột ngột.'
  },
  pulse_high: {
    label: 'Nhịp tim nhanh',
    advice: 'Hít thở sâu chậm, nghỉ ngơi nơi thoáng mát, hạn chế cà phê/trà đặc. Theo dõi lại sau 10-15 phút.'
  },
  pulse_low: {
    label: 'Nhịp tim chậm',
    advice: 'Nếu không phải người tập thể thao thường xuyên và có kèm chóng mặt, mệt mỏi hoặc khó thở, hãy liên hệ cơ sở y tế.'
  },
  bmi_low: {
    label: 'BMI thấp (Thiếu cân)',
    advice: 'Bổ sung dinh dưỡng đủ nhóm chất, chia nhỏ bữa ăn và tập luyện tăng cơ.'
  },
  bmi_over: {
    label: 'BMI cao (Thừa cân)',
    advice: 'Kiểm soát tinh bột, tăng rau xanh và duy trì vận động ít nhất 30 phút mỗi ngày.'
  },
  bmi_obese: {
    label: 'BMI rất cao (Béo phì)',
    advice: 'Xây dựng chế độ ăn giảm calo lành mạnh và tham khảo tư vấn dinh dưỡng/y tế định kỳ.'
  }
};

function cleanMember_(raw) {
  if (typeof raw !== 'string') return '';
  return raw.replace(/https?:\/\/\S*/gi, '')
    .replace(/[\r\n\t\x00-\x1f\x7f]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 40);
}

function formatAlertEmail_(data) {
  const cases = Array.isArray(data.cases)
    ? data.cases.filter((c, i, arr) => typeof c === 'string' && CASE_INFO_[c] && arr.indexOf(c) === i)
    : [];
  if (cases.length === 0) {
    return {
      subject: 'Sức khỏe Gia đình – Có cảnh báo mới',
      body: 'Một lượt đo mới nằm ngoài ngưỡng đã cài đặt. Hãy mở ứng dụng Sức khỏe Gia đình và chọn Cảnh báo để xem chi tiết.'
    };
  }
  const bp = typeof data.bp === 'string' && /^\d{2,3}\/\d{2,3}$/.test(data.bp) ? data.bp : '';
  const pulse = typeof data.pulse === 'number' && Number.isInteger(data.pulse) && data.pulse >= 20 && data.pulse <= 250 ? data.pulse : null;
  const bmi = typeof data.bmi === 'string' && /^\d{1,2}(\.\d)?$/.test(data.bmi) ? data.bmi : '';
  const time = typeof data.time === 'string' && /^\d{2}:\d{2} \d{2}\/\d{2}\/\d{4}$/.test(data.time) ? data.time : '';
  const member = cleanMember_(data.member);

  const subject = 'Sức khỏe Gia đình – Cảnh báo: ' + cases.map(c => CASE_INFO_[c].label).join(', ');
  const lines = ['Phát hiện chỉ số sức khỏe cần lưu ý:'];
  if (member) lines.push('- Thành viên: ' + member);
  if (time) lines.push('- Thời gian đo: ' + time);
  lines.push('');

  cases.forEach((c, idx) => {
    const info = CASE_INFO_[c];
    let metric = '';
    if ((c === 'bp_high' || c === 'bp_low') && bp) metric = ' (' + bp + ' mmHg)';
    else if ((c === 'pulse_high' || c === 'pulse_low') && pulse !== null) metric = ' (' + pulse + ' bpm)';
    else if (c.startsWith('bmi_') && bmi) metric = ' (BMI ' + bmi + ')';
    lines.push((idx + 1) + '. ' + info.label + metric);
    lines.push('   → ' + info.advice);
  });

  lines.push('');
  lines.push('Mở ứng dụng Sức khỏe Gia đình → mục Cảnh báo để xem chi tiết. (Thông tin chỉ mang tính tham khảo).');
  return { subject: subject, body: lines.join('\n') };
}

function doPost(e) {
  let data;
  try {
    if (e.postData.contents.length > 1024) return reply_('invalid');
    data = JSON.parse(e.postData.contents);
  } catch (_) { return reply_('invalid'); }
  const props = PropertiesService.getScriptProperties();
  const pairing = props.getProperty('MA_KET_NOI');
  if (!pairing || !data || data.key !== pairing.split('#')[1] || !data.key) return reply_('invalid');
  // Cho phép gửi cảnh báo tới Gmail đăng nhập của từng thành viên, dùng mẫu tiêu đề và lời khuyên cố định theo từng loại cảnh báo.
  const to = typeof data.to === 'string' ? data.to.trim().toLowerCase() : '';
  if (!to || to.length > 120 || !/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(to)) return reply_('address');
  const test = data.event === 'test';
  const resetOtp = data.event === 'reset_otp';
  if (!test && !resetOtp && (typeof data.event !== 'string' || !/^[a-f0-9]{64}$/.test(data.event))) {
    return reply_('invalid');
  }
  const otp = resetOtp && typeof data.otp === 'string' ? data.otp.trim() : '';
  if (resetOtp && !/^\d{6}$/.test(otp)) return reply_('invalid');
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(5000)) return reply_('retry');
  try {
    const now = Date.now();
    const id = 'sent_' + addressHash_(to).slice(0, 16) + '_' + data.event;
    const last = Number(props.getProperty(id) || 0);
    if (last && now - last < ((test || resetOtp) ? 30000 : 3 * 86400000)) return reply_('duplicate');
    if (MailApp.getRemainingDailyQuota() < 1) return reply_('quota');
    if (resetOtp) {
      MailApp.sendEmail(
        to,
        'Sức khỏe Gia đình – Mã xác nhận đặt lại mật khẩu',
        'Mã xác nhận đặt lại mật khẩu tài khoản Sức khỏe Gia đình của bạn là:\n\n' +
          otp +
          '\n\nMã có hiệu lực trong 10 phút và chỉ dùng một lần.\nNếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.'
      );
    } else {
      const content = test
        ? {
            subject: 'Sức khỏe Gia đình – Đã kết nối Gmail',
            body: 'Đây là thư thử. Trạm thông báo Gmail của ứng dụng đã hoạt động.'
          }
        : formatAlertEmail_(data);
      MailApp.sendEmail(to, content.subject, content.body + '\n\nBạn có thể tắt nhận thư trong Cá nhân → Cảnh báo qua Gmail.');
    }
    props.setProperty(id, String(now));
    const entries = props.getProperties();
    for (const k in entries) {
      if (k.startsWith('sent_') && now - Number(entries[k]) > 3 * 86400000) props.deleteProperty(k);
    }
    return reply_('sent');
  } catch (_) { return reply_('retry'); }
  finally { lock.releaseLock(); }
}
