import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:phone_app/main.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.example.phone_app/call_manager');

  testWidgets('dashboard loads persisted settings', (tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'getState') {
            return <String, dynamic>{
              'settings': <String, dynamic>{
                'screeningEnabled': false,
                'selectedMode': 'NORMAL',
                'autoReplyEnabled': false,
                'autoReplyText': 'پاسخ',
                'callHistoryEnabled': true,
                'notificationsEnabled': true,
              },
              'roleHeld': false,
              'contactsGranted': false,
              'smsGranted': false,
              'phoneStateGranted': false,
              'numbers': <dynamic>[],
              'history': <dynamic>[],
              'subscriptions': <dynamic>[],
            };
          }
          return null;
        });

    await tester.pumpWidget(const CallManagerApp());
    await tester.pumpAndSettle();
    expect(find.text('حالت تماس'), findsOneWidget);
    expect(find.text('فهرست مجاز'), findsOneWidget);
  });
}
