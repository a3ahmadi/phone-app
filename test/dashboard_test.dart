import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:phone_app/main.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const native = MethodChannel('com.example.phone_app/call_manager');
  late Map<String, dynamic> state;
  late List<MethodCall> calls;
  late bool roleAccepted;

  Map<String, dynamic> historyRow(
    String id,
    int type, {
    String? name,
    String number = '+989123456789',
  }) => {
    'id': id,
    'callType': type,
    'phoneNumber': number,
    'displayName': name,
    'timestamp': 1773991800000,
    'duration': 61,
    'dateKey': '۱۴۰۵/۰۱/۰۱',
    'dateLabel': 'شنبه ۱ فروردین ۱۴۰۵',
    'fullDate': 'شنبه ۱ فروردین ۱۴۰۵، ۱۰:۰۰',
    'timeLabel': '۱۰:۰۰',
  };

  setUp(() {
    calls = [];
    roleAccepted = true;
    state = {
      'settings': {
        'selectedMode': 'NORMAL',
        'autoReplyEnabled': true,
        'autoReplyText': 'پاسخ',
      },
      'roleHeld': true,
      'contactsGranted': true,
      'callLogGranted': true,
      'notificationsGranted': true,
      'smsGranted': true,
      'phoneStateGranted': true,
      'numbers': [],
      'subscriptions': [],
      'historyPage': {'items': [], 'hasMore': false, 'nextOffset': 100},
    };
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(native, (call) async {
          calls.add(call);
          switch (call.method) {
            case 'getState':
              return state;
            case 'setSettings':
              for (final entry in (call.arguments as Map).entries) {
                state['settings'][entry.key] = entry.value;
              }
              return null;
            case 'requestRole':
              state['roleHeld'] = roleAccepted;
              return roleAccepted;
            case 'getHistory':
              return {
                'items': [historyRow('old', 2, number: '09121111111')],
                'hasMore': false,
                'nextOffset': 200,
              };
            default:
              return false;
          }
        });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(native, null);
  });

  testWidgets(
    'mode selection activates DND and normal directly without a screening switch',
    (tester) async {
      await tester.pumpWidget(const CallManagerApp());
      await tester.pumpAndSettle();
      expect(find.text('مدیریت تماس'), findsOneWidget);
      expect(find.text('غربالگری تماس'), findsNothing);
      await tester.tap(find.text('مزاحم نشوید'));
      await tester.pumpAndSettle();
      expect(state['settings']['selectedMode'], 'DO_NOT_DISTURB');
      await tester.tap(find.text('عادی'));
      await tester.pumpAndSettle();
      expect(state['settings']['selectedMode'], 'NORMAL');
      expect(state['settings']['autoReplyEnabled'], isTrue);
      expect(calls.where((c) => c.method == 'setSettings').last.arguments, {
        'selectedMode': 'NORMAL',
      });
    },
  );

  testWidgets('denied screening role leaves the previous mode selected', (
    tester,
  ) async {
    state['roleHeld'] = false;
    roleAccepted = false;
    await tester.pumpWidget(const CallManagerApp());
    await tester.pumpAndSettle();
    await tester.tap(find.text('مزاحم نشوید'));
    await tester.pumpAndSettle();
    expect(state['settings']['selectedMode'], 'NORMAL');
    expect(calls.where((c) => c.method == 'setSettings'), isEmpty);
  });

  testWidgets(
    'history shows contact names, outgoing calls, Persian date and unknown local number',
    (tester) async {
      state['historyPage'] = {
        'items': [
          historyRow('a', 2, name: 'مریم'),
          historyRow('b', 3, number: '+989121111111'),
        ],
        'hasMore': true,
        'nextOffset': 100,
      };
      await tester.pumpWidget(const CallManagerApp());
      await tester.pumpAndSettle();
      await tester.tap(find.text('تاریخچه'));
      await tester.pumpAndSettle();
      expect(find.text('مریم'), findsOneWidget);
      expect(find.text('تماس خروجی'), findsOneWidget);
      expect(find.text('09121111111'), findsOneWidget);
      expect(find.text('شنبه ۱ فروردین ۱۴۰۵'), findsOneWidget);
      expect(find.text('۱۰:۰۰'), findsNWidgets(2));
      await tester.tap(find.text('مریم'));
      await tester.pumpAndSettle();
      expect(find.text('09123456789'), findsOneWidget);
      expect(find.text('۱ دقیقه و ۱ ثانیه'), findsOneWidget);
      expect(
        Directionality.of(tester.element(find.text('مدت تماس'))),
        TextDirection.rtl,
      );
      Navigator.of(tester.element(find.text('مدت تماس'))).pop();
      await tester.pumpAndSettle();
      await tester.tap(find.text('نمایش تماس‌های قدیمی‌تر'));
      await tester.pumpAndSettle();
      expect(calls.lastWhere((c) => c.method == 'getHistory').arguments, {
        'offset': 100,
      });
      expect(find.text('تماس خروجی'), findsNWidgets(2));
      expect(find.text('نمایش تماس‌های قدیمی‌تر'), findsNothing);
    },
  );

  testWidgets(
    'theme follows live system brightness including cards and dialogs',
    (tester) async {
      tester.platformDispatcher.platformBrightnessTestValue = Brightness.light;
      addTearDown(tester.platformDispatcher.clearPlatformBrightnessTestValue);
      await tester.pumpWidget(const CallManagerApp());
      await tester.pumpAndSettle();
      expect(
        Theme.of(tester.element(find.text('عادی'))).brightness,
        Brightness.light,
      );
      tester.platformDispatcher.platformBrightnessTestValue = Brightness.dark;
      await tester.pumpAndSettle();
      expect(
        Theme.of(tester.element(find.text('عادی'))).brightness,
        Brightness.dark,
      );
      await tester.tap(find.byTooltip('حریم خصوصی و درباره برنامه'));
      await tester.pumpAndSettle();
      expect(
        Theme.of(tester.element(find.text('بستن'))).brightness,
        Brightness.dark,
      );
      expect(
        Directionality.of(tester.element(find.text('بستن'))),
        TextDirection.rtl,
      );
    },
  );
}
