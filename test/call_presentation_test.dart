import 'package:flutter_test/flutter_test.dart';
import 'package:phone_app/call_presentation.dart';

void main() {
  test('Iranian mobiles have eleven Latin digits without a country prefix', () {
    for (final number in [
      '+98 912 345 6789',
      '00989123456789',
      '989123456789',
      '۰۹۱۲۳۴۵۶۷۸۹',
      '٠٩١٢٣٤٥٦٧٨٩',
      '0912-345-6789',
      '9123456789',
    ]) {
      expect(displayPhone(number), '09123456789');
    }
  });
  test(
    'foreign, landline, private and service numbers remain distinguishable',
    () {
      expect(displayPhone('+44 20 7946 0000'), '+442079460000');
      expect(displayPhone('021-12345678'), '02112345678');
      expect(displayPhone('+982112345678'), '02112345678');
      expect(displayPhone('*123#'), '*123#');
      expect(displayPhone(null), 'شماره خصوصی');
    },
  );
  test('call duration and SMS outcome use understandable Persian text', () {
    expect(durationLabel(0), '۰ ثانیه');
    expect(durationLabel(61), '۱ دقیقه و ۱ ثانیه');
    expect(callTypeLabel(2), 'تماس خروجی');
    expect(callTypeLabel(3), 'تماس ازدست‌رفته');
    expect(smsLabel('submitted'), 'پیامک به شبکه تحویل داده شد');
    expect(smsLabel(null), isNull);
  });
}
