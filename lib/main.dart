import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() => runApp(const CallManagerApp());

const _channel = MethodChannel('com.example.phone_app/call_manager');

class CallManagerApp extends StatelessWidget {
  const CallManagerApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    title: 'مدیریت تماس',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xff176b67)),
      useMaterial3: true,
    ),
    home: const Directionality(
      textDirection: TextDirection.rtl,
      child: Dashboard(),
    ),
  );
}

class Dashboard extends StatefulWidget {
  const Dashboard({super.key});
  @override
  State<Dashboard> createState() => _DashboardState();
}

class _DashboardState extends State<Dashboard> with WidgetsBindingObserver {
  Map<String, dynamic> state = {};
  bool loading = true;
  String? error;
  Map<String, dynamic> get settings =>
      Map<String, dynamic>.from(state['settings'] as Map? ?? {});

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    refresh();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState lifecycleState) {
    // Re-read permissions/role whenever the user returns to the app (e.g. after
    // granting a permission or the call-screening role in system settings).
    if (lifecycleState == AppLifecycleState.resumed) refresh();
  }

  Future<void> refresh() async {
    try {
      final value = await _channel.invokeMapMethod<String, dynamic>('getState');
      if (mounted)
        setState(() {
          state = value ?? {};
          loading = false;
          error = null;
        });
    } on PlatformException catch (e) {
      if (mounted)
        setState(() {
          loading = false;
          error = e.message ?? 'خطا در خواندن داده‌ها';
        });
    } on MissingPluginException {
      if (mounted)
        setState(() {
          loading = false;
          error = 'این قابلیت فقط در نسخهٔ Android در دسترس است.';
        });
    }
  }

  Future<void> change(Map<String, dynamic> values) async {
    final next = {...settings, ...values};
    await _channel.invokeMethod<void>('setSettings', next);
    await refresh();
  }

  Future<void> request(String method) async {
    try {
      // The native side now completes this call only after the user answers the
      // system dialog, so we can refresh and get the real result immediately.
      await _channel.invokeMethod<bool>(method);
    } on PlatformException catch (_) {
      // Ignore; refresh below reflects the actual permission state.
    }
    await refresh();
  }

  Future<void> requestRole() async {
    bool granted = false;
    try {
      granted = await _channel.invokeMethod<bool>('requestRole') ?? false;
    } on PlatformException catch (_) {}
    if (!mounted) return;
    await refresh();
    if (!granted && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'نقش غربالگری اعطا نشد. از «تنظیمات ← برنامه‌های پیش‌فرض ← غربالگری تماس» فعالش کنید.',
          ),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    if (loading)
      return const Scaffold(body: Center(child: CircularProgressIndicator()));
    final numbers = List<Map>.from(state['numbers'] as List? ?? const []);
    final history = List<Map>.from(state['history'] as List? ?? const []);
    final sims = List<Map>.from(state['subscriptions'] as List? ?? const []);
    // Tolerate values written by older builds (e.g. a removed style) instead of letting the
    // dropdown assert on a value that has no matching item.
    final blockStyle = settings['blockStyle'] == 'SILENT' ? 'SILENT' : 'IMMEDIATE';
    return Scaffold(
      appBar: AppBar(title: const Text('مدیریت تماس')),
      body: RefreshIndicator(
        onRefresh: refresh,
        child: ListView(
          padding: const EdgeInsets.all(16),
          children: [
            if (error != null)
              _card(Text(error!, style: const TextStyle(color: Colors.red))),
            _card(
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text(
                    'وضعیت برنامه',
                    style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold),
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('فعال‌سازی غربالگری تماس'),
                    subtitle: const Text(
                      'در حالت خاموش، تماس‌ها عادی مدیریت می‌شوند.',
                    ),
                    value: settings['screeningEnabled'] == true,
                    onChanged: (v) => change({'screeningEnabled': v}),
                  ),
                  _status('نقش غربالگری تماس', state['roleHeld'] == true),
                  if (state['roleHeld'] != true) ...[
                    const Text(
                      'برای فعال‌سازی، به «تنظیمات ← برنامه‌های پیش‌فرض ← غربالگری تماس» بروید و این برنامه را انتخاب کنید.',
                    ),
                    Align(
                      alignment: Alignment.centerRight,
                      child: TextButton(
                        onPressed: () => requestRole(),
                        child: const Text('درخواست نقش از Android'),
                      ),
                    ),
                  ],
                  _status('دسترسی مخاطبان', state['contactsGranted'] == true),
                  const Text(
                    'این دسترسی لازم است تا Android تماس مخاطبان ذخیره‌شده را نیز برای بررسی به برنامه تحویل دهد.',
                  ),
                  if (state['contactsGranted'] != true)
                    TextButton(
                      onPressed: () => request('requestContacts'),
                      child: const Text('درخواست دسترسی مخاطبان'),
                    ),
                ],
              ),
            ),
            _card(
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text(
                    'حالت تماس',
                    style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
                  ),
                  DropdownButtonFormField<String>(
                    initialValue:
                        settings['selectedMode'] as String? ?? 'NORMAL',
                    decoration: const InputDecoration(labelText: 'حالت فعلی'),
                    items: const [
                      DropdownMenuItem(value: 'NORMAL', child: Text('عادی')),
                      DropdownMenuItem(
                        value: 'ALLOWLIST',
                        child: Text('فقط فهرست مجاز'),
                      ),
                      DropdownMenuItem(
                        value: 'DO_NOT_DISTURB',
                        child: Text('رد تماس (مزاحم نشوید)'),
                      ),
                    ],
                    onChanged: (v) {
                      if (v != null) change({'selectedMode': v});
                    },
                  ),
                  const SizedBox(height: 8),
                  Text(
                    _modeDescription(
                      settings['selectedMode'] as String? ?? 'NORMAL',
                    ),
                  ),
                  const SizedBox(height: 12),
                  DropdownButtonFormField<String>(
                    initialValue: blockStyle,
                    decoration: const InputDecoration(
                      labelText: 'شیوهٔ قطع تماس بلاک‌شده',
                    ),
                    items: const [
                      DropdownMenuItem(
                        value: 'IMMEDIATE',
                        child: Text('فوری رد شود (کمترین قطعی نت)'),
                      ),
                      DropdownMenuItem(
                        value: 'SILENT',
                        child: Text('هیچ‌وقت قطع نشود (بدون بوق)'),
                      ),
                    ],
                    onChanged: (v) {
                      if (v != null) change({'blockStyle': v});
                    },
                  ),
                  const SizedBox(height: 6),
                  Text(_blockStyleDescription(blockStyle)),
                  const SizedBox(height: 8),
                  const Text(
                    'اندروید نمی‌تواند پیام «در دسترس نیست» اپراتور را جعل کند و قطعی نت پیش از بررسی برنامه رخ می‌دهد؛ این دو گزینه فقط مدت قطعی و شنیدن یا نشنیدن بوق را کنترل می‌کنند.',
                  ),
                  const SizedBox(height: 8),
                  Text(
                    state['mobileNetworkType'] == 'LTE' ||
                            state['mobileNetworkType'] == 'NR'
                        ? "شبکهٔ فعلی: ${state['mobileNetworkType']} — اگر «تماس با کیفیت ۴G/۵G (VoLTE/VoNR)» برای این سیم‌کارت فعال باشد، اینترنت هنگام تماس قطع نمی‌شود."
                        : 'برای اینکه اینترنت هنگام تماس قطع نشود، «تماس با کیفیت ۴G/۵G (VoLTE/VoNR)» را در تنظیمات شبکهٔ سیم‌کارت فعال کنید. این تنها راه واقعی جلوگیری از قطعی نت است.',
                  ),
                ],
              ),
            ),
            _card(
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text(
                    'تأیید قبل از زنگ',
                    style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('اول از من بپرس، بعد زنگ بزن'),
                    subtitle: const Text(
                      'برای هر تماس مجاز، تا ۵ ثانیه یک صفحهٔ پاسخ/رد نمایش داده می‌شود. اگر پاسخ دهید گوشی زنگ می‌زند؛ اگر رد کنید تماس مثل حالت مزاحم نشوید بسته می‌شود.',
                    ),
                    value: settings['confirmBeforeRing'] == true,
                    onChanged: (v) async {
                      if (v) {
                        if (state['notificationsGranted'] != true) {
                          await request('requestNotifications');
                        }
                        if (!mounted) return;
                        if (state['fullScreenIntentAllowed'] != true) {
                          await _channel.invokeMethod<void>(
                            'requestFullScreenIntent',
                          );
                        }
                        if (!mounted) return;
                        await refresh();
                      }
                      await change({'confirmBeforeRing': v});
                    },
                  ),
                  if (settings['confirmBeforeRing'] == true) ...[
                    if (settings['screeningEnabled'] != true)
                      const Text(
                        'توجه: تا وقتی «فعال‌سازی غربالگری تماس» خاموش است، این پرسش نمایش داده نمی‌شود.',
                        style: TextStyle(color: Colors.orange),
                      ),
                    _status('اعلان‌ها', state['notificationsGranted'] == true),
                    _status(
                      'اجازهٔ نمایش روی صفحه',
                      state['fullScreenIntentAllowed'] == true,
                    ),
                    if (state['fullScreenIntentAllowed'] != true)
                      Align(
                        alignment: Alignment.centerRight,
                        child: TextButton(
                          onPressed: () async {
                            await _channel.invokeMethod<void>(
                              'requestFullScreenIntent',
                            );
                            await refresh();
                          },
                          child: const Text('اجازهٔ نمایش تمام‌صفحه'),
                        ),
                      ),
                    const Text(
                      'برخی گوشی‌ها اجازهٔ بازشدن خودکار صفحه روی قفل را نمی‌دهند. در آن صورت برای جلوگیری از بی‌صداییِ کامل، تماس به‌صورت عادی زنگ می‌زند.',
                    ),
                  ],
                ],
              ),
            ),
            _card(
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      const Expanded(
                        child: Text(
                          'فهرست مجاز',
                          style: TextStyle(
                            fontSize: 18,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                      ),
                      Text('${numbers.length}'),
                      IconButton(
                        onPressed: addNumber,
                        icon: const Icon(Icons.add),
                      ),
                    ],
                  ),
                  if (numbers.isEmpty) const Text('شماره‌ای اضافه نشده است.'),
                  ...numbers.map(
                    (n) => SwitchListTile(
                      contentPadding: EdgeInsets.zero,
                      title: GestureDetector(
                        onTap: () => editNumber(n),
                        child: Text(
                          (n['displayName'] as String?)?.isNotEmpty == true
                              ? n['displayName'] as String
                              : n['originalNumber'] as String? ?? '',
                        ),
                      ),
                      subtitle: Text(n['normalizedNumber'] as String? ?? ''),
                      value: n['enabled'] == true,
                      onChanged: (v) async {
                        await _channel.invokeMethod<void>('setNumberEnabled', {
                          'id': n['id'],
                          'enabled': v,
                        });
                        await refresh();
                      },
                      secondary: IconButton(
                        icon: const Icon(Icons.delete_outline),
                        onPressed: () async {
                          await _channel.invokeMethod<void>(
                            'deleteNumber',
                            n['id'],
                          );
                          await refresh();
                        },
                      ),
                    ),
                  ),
                ],
              ),
            ),
            _card(
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text(
                    'پاسخ خودکار پیامکی',
                    style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('ارسال پیامک پس از رد تماس'),
                    value: settings['autoReplyEnabled'] == true,
                    onChanged: (v) async {
                      final messenger = ScaffoldMessenger.of(context);
                      if (v && state['smsGranted'] != true) {
                        await request('requestSmsPermission');
                        if (!mounted) return;
                        if (state['smsGranted'] != true) {
                          messenger.showSnackBar(
                            const SnackBar(
                              content: Text(
                                'بدون مجوز ارسال پیامک، پاسخ خودکار ارسال نمی‌شود.',
                              ),
                            ),
                          );
                        }
                      }
                      await change({'autoReplyEnabled': v});
                    },
                  ),
                  TextFormField(
                    initialValue: settings['autoReplyText'] as String? ?? '',
                    decoration: const InputDecoration(labelText: 'متن پیامک'),
                    onFieldSubmitted: (v) => change({'autoReplyText': v}),
                  ),
                  if (sims.isNotEmpty)
                    DropdownButtonFormField<int?>(
                      initialValue:
                          settings['selectedSmsSubscriptionId'] as int?,
                      decoration: const InputDecoration(
                        labelText: 'سیم‌کارت ارسال',
                      ),
                      items: [
                        const DropdownMenuItem(
                          value: null,
                          child: Text('سیم پیش‌فرض Android'),
                        ),
                        ...sims.map(
                          (s) => DropdownMenuItem<int?>(
                            value: s['id'] as int,
                            child: Text(s['label'] as String),
                          ),
                        ),
                      ],
                      onChanged: (v) =>
                          change({'selectedSmsSubscriptionId': v}),
                    ),
                  if (sims.isNotEmpty &&
                      settings['selectedSmsSubscriptionId'] == null)
                    const Padding(
                      padding: EdgeInsets.only(top: 8),
                      child: Text(
                        'برای ارسال مطمئن پیامک (خصوصاً در گوشی دو سیم‌کارته یا وقتی این برنامه پیامک پیش‌فرض نیست) یک سیم‌کارت را انتخاب کنید.',
                      ),
                    ),
                  if (state['phoneStateGranted'] != true)
                    TextButton(
                      onPressed: () => request('requestPhoneState'),
                      child: const Text('دسترسی برای نمایش سیم‌کارت‌ها'),
                    ),
                  if (state['smsGranted'] != true)
                    const Text('ارسال پیامک تا زمان اعطای مجوز در دسترس نیست.'),
                ],
              ),
            ),
            _card(
              Column(
                children: [
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('ثبت تاریخچه تماس'),
                    value: settings['callHistoryEnabled'] != false,
                    onChanged: (v) => change({'callHistoryEnabled': v}),
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('اعلان‌های برنامه'),
                    value: settings['notificationsEnabled'] != false,
                    onChanged: (v) async {
                      if (v) await request('requestNotifications');
                      await change({'notificationsEnabled': v});
                    },
                  ),
                ],
              ),
            ),
            if (settings['callHistoryEnabled'] != false)
              _card(
                Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'فعالیت‌های اخیر',
                      style: TextStyle(
                        fontSize: 18,
                        fontWeight: FontWeight.bold,
                      ),
                    ),
                    if (history.isEmpty)
                      const Text('هنوز رویدادی ثبت نشده است.'),
                    ...history
                        .take(10)
                        .map(
                          (h) => ListTile(
                            contentPadding: EdgeInsets.zero,
                            title: Text(
                              '${h['decision']} · ${h['phoneNumber'] ?? 'شماره نامشخص'}',
                            ),
                            subtitle: Text(
                              '${h['reason']} · پیامک: ${h['smsResult'] ?? '—'}',
                            ),
                          ),
                        ),
                  ],
                ),
              ),
          ],
        ),
      ),
    );
  }

  Widget _card(Widget child) => Card(
    margin: const EdgeInsets.only(bottom: 12),
    child: Padding(padding: const EdgeInsets.all(16), child: child),
  );
  Widget _status(String label, bool ok) => ListTile(
    contentPadding: EdgeInsets.zero,
    leading: Icon(
      ok ? Icons.check_circle : Icons.error_outline,
      color: ok ? Colors.green : Colors.orange,
    ),
    title: Text('$label: ${ok ? 'فعال' : 'نیازمند تنظیم'}'),
  );
  String _modeDescription(String mode) => switch (mode) {
    'ALLOWLIST' => 'شماره‌های فعال در فهرست مجاز می‌شوند؛ شماره‌های قابل‌شناسایی دیگر رد می‌شوند. شمارهٔ پنهان یا نامشخص مجاز می‌ماند.',
    'DO_NOT_DISTURB' => 'تماس‌های قابل‌شناسایی رد می‌شوند و شمارهٔ پنهان یا نامشخص مجاز می‌ماند. محدودیت‌های Android و سازنده ممکن است مانع بررسی بعضی تماس‌ها شوند.',
    _ => 'تماس‌ها عادی مدیریت می‌شوند و هیچ قاعده‌ای اعمال نمی‌شود.',
  };
  String _blockStyleDescription(String style) => switch (style) {
    'SILENT' => 'تماس روی گوشی شما زنگ نمی‌زند و هیچ‌وقت هم قطع نمی‌شود؛ تماس‌گیرنده فقط زنگ عادی می‌شنود تا خودش قطع کند یا اپراتور پاسخ‌نداد اعلام کند. هیچ بوقی شنیده نمی‌شود، ولی اینترنت تا پایان زنگ قطع می‌ماند.',
    _ => 'تماس بلافاصله رد می‌شود: کوتاه‌ترین زمان قطعی اینترنت، ولی ممکن است تماس‌گیرنده یک بوق کوتاه اشغال/قطع بشنود.',
  };

  Future<void> addNumber() async {
    final phone = TextEditingController();
    final name = TextEditingController();
    final values = await showDialog<List<String>>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('افزودن شماره'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: name,
              decoration: const InputDecoration(labelText: 'نام (اختیاری)'),
            ),
            TextField(
              controller: phone,
              keyboardType: TextInputType.phone,
              decoration: const InputDecoration(
                labelText: 'شماره موبایل ایران',
              ),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('انصراف'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, [name.text, phone.text]),
            child: const Text('ذخیره'),
          ),
        ],
      ),
    );
    if (values != null && values[1].trim().isNotEmpty) {
      try {
        await _channel.invokeMethod<void>('addNumber', {
          'name': values[0],
          'number': values[1],
        });
        await refresh();
      } on PlatformException catch (e) {
        if (mounted)
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(content: Text(e.message ?? 'شماره معتبر نیست')),
          );
      }
    }
  }

  Future<void> editNumber(Map number) async {
    final phone = TextEditingController(
      text: number['originalNumber'] as String? ?? '',
    );
    final name = TextEditingController(
      text: number['displayName'] as String? ?? '',
    );
    final values = await showDialog<List<String>>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('ویرایش شماره'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: name,
              decoration: const InputDecoration(labelText: 'نام (اختیاری)'),
            ),
            TextField(
              controller: phone,
              keyboardType: TextInputType.phone,
              decoration: const InputDecoration(
                labelText: 'شماره موبایل ایران',
              ),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('انصراف'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, [name.text, phone.text]),
            child: const Text('ذخیره'),
          ),
        ],
      ),
    );
    if (values != null) {
      try {
        await _channel.invokeMethod<void>('editNumber', {
          'id': number['id'],
          'name': values[0],
          'number': values[1],
        });
        await refresh();
      } on PlatformException catch (e) {
        if (mounted)
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(content: Text(e.message ?? 'شماره معتبر نیست')),
          );
      }
    }
  }
}
