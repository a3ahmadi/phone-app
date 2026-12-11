import 'package:flutter/material.dart';

const telegramBlue = Color(0xff229ed9);

String displayPhone(String? value) {
  if (value == null || value.trim().isEmpty) return 'شماره خصوصی';
  final digits = value
      .split('')
      .map((c) {
        final code = c.codeUnitAt(0);
        if (code >= 0x6f0 && code <= 0x6f9) return '${code - 0x6f0}';
        if (code >= 0x660 && code <= 0x669) return '${code - 0x660}';
        return c;
      })
      .join()
      .replaceAll(RegExp(r'[^0-9+*#]'), '');
  if (RegExp(r'^\+98[1-9]\d{9}$').hasMatch(digits)) {
    return '0${digits.substring(3)}';
  }
  if (RegExp(r'^0098[1-9]\d{9}$').hasMatch(digits)) {
    return '0${digits.substring(4)}';
  }
  if (RegExp(r'^98[1-9]\d{9}$').hasMatch(digits)) {
    return '0${digits.substring(2)}';
  }
  if (RegExp(r'^9\d{9}$').hasMatch(digits)) return '0$digits';
  return digits.isEmpty ? 'شماره نامشخص' : digits;
}

String persianDigits(Object value) => '$value'.replaceAllMapped(
  RegExp('[0-9]'),
  (match) => '۰۱۲۳۴۵۶۷۸۹'[int.parse(match[0]!)],
);

String durationLabel(int seconds) {
  if (seconds < 60) return '${persianDigits(seconds)} ثانیه';
  final minutes = seconds ~/ 60;
  final rest = seconds % 60;
  return '${persianDigits(minutes)} دقیقه${rest == 0 ? '' : ' و ${persianDigits(rest)} ثانیه'}';
}

String callTypeLabel(int type) => switch (type) {
  1 => 'تماس ورودی',
  2 => 'تماس خروجی',
  3 => 'تماس ازدست‌رفته',
  4 => 'پیام صوتی',
  5 => 'تماس ردشده',
  6 => 'تماس مسدودشده',
  7 => 'پاسخ‌داده‌شده در دستگاه دیگر',
  _ => 'تماس بررسی‌شده',
};

IconData callTypeIcon(int type) => switch (type) {
  2 => Icons.call_made_rounded,
  3 => Icons.call_missed_rounded,
  4 => Icons.voicemail_rounded,
  5 || 6 => Icons.block_rounded,
  _ => Icons.call_received_rounded,
};

String? smsLabel(String? status) => switch (status) {
  'pending' => 'پیامک در انتظار ارسال',
  'submitted' => 'پیامک به شبکه تحویل داده شد',
  'failed' => 'ارسال پیامک ناموفق بود',
  'permission_missing' => 'دسترسی ارسال پیامک داده نشده',
  'subscription_required' => 'سیم‌کارت ارسال پیامک انتخاب نشده',
  _ => null,
};

const privacyText = '''مدیریت تماس، اطلاعات شما را فقط روی همین دستگاه پردازش می‌کند و سرور، تبلیغات یا ابزار تحلیل رفتار ندارد.

مخاطبین: برای نمایش نام تماس‌گیرنده و انتخاب افراد در فهرست‌ها خوانده می‌شوند.
تاریخچه تماس: برای نمایش تماس‌های ورودی، خروجی، ازدست‌رفته و مسدودشده خوانده می‌شود. برنامه تاریخچه تلفن را تغییر نمی‌دهد.
مدیریت تماس: برای اجرای حالت انتخاب‌شده به سرویس شناسایی و مسدودسازی تماس اندروید نیاز دارد. در حالت عادی تماس‌ها بدون دخالت برنامه انجام می‌شوند.
پیامک: فقط با فعال‌کردن پاسخ خودکار توسط شما، برای تماس‌های مسدودشده پیامک ارسال می‌شود. هزینه مطابق تعرفه اپراتور است. برنامه پیامک‌های شما را نمی‌خواند.
تلفن: برای نمایش و انتخاب سیم‌کارت ارسال پیامک استفاده می‌شود.
اعلان‌ها: در صورت اجازه شما برای اطلاع‌رسانی تماس‌های مسدودشده استفاده می‌شوند.

دسترسی‌ها اختیاری‌اند و از تنظیمات اندروید قابل لغو هستند. فهرست‌های برنامه و نتیجه بررسی تماس‌ها به‌صورت محلی ذخیره می‌شوند؛ با پاک‌کردن داده‌های برنامه یا حذف برنامه پاک می‌شوند. پشتیبان‌گیری ابری اطلاعات برنامه غیرفعال است.''';
