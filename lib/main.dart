import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'call_presentation.dart';

void main() => runApp(const CallManagerApp());
const channel = MethodChannel('com.example.phone_app/call_manager');

class CallManagerApp extends StatelessWidget {
  const CallManagerApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    debugShowCheckedModeBanner: false,
    title: 'مدیریت تماس',
    themeMode: ThemeMode.system,
    theme: appTheme(Brightness.light),
    darkTheme: appTheme(Brightness.dark),
    builder: (context, child) =>
        Directionality(textDirection: TextDirection.rtl, child: child!),
    home: const Dashboard(),
  );

  static ThemeData appTheme(Brightness brightness) {
    final dark = brightness == Brightness.dark;
    final background = dark ? const Color(0xff101114) : const Color(0xfff2f2f7);
    return ThemeData(
      useMaterial3: true,
      brightness: brightness,
      scaffoldBackgroundColor: background,
      colorScheme: ColorScheme.fromSeed(
        seedColor: telegramBlue,
        brightness: brightness,
      ),
      appBarTheme: AppBarTheme(
        backgroundColor: background,
        surfaceTintColor: Colors.transparent,
      ),
    );
  }
}

class Dashboard extends StatefulWidget {
  const Dashboard({super.key});
  @override
  State<Dashboard> createState() => _DashboardState();
}

class _DashboardState extends State<Dashboard> with WidgetsBindingObserver {
  Map state = {};
  int tab = 0;
  String list = 'ALLOWLIST';
  String? error;
  List<Map> history = [];
  bool hasMoreHistory = false;
  bool loadingHistory = false;
  bool changingMode = false;
  int historyOffset = 0;
  int refreshVersion = 0;
  String historyFilter = 'ALL';
  Timer? historyRefresh;
  Map get settings => state['settings'] as Map? ?? {};
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    channel.setMethodCallHandler((call) async {
      if (call.method == 'historyChanged') {
        historyRefresh?.cancel();
        historyRefresh = Timer(const Duration(milliseconds: 350), refresh);
      }
    });
    refresh();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    historyRefresh?.cancel();
    channel.setMethodCallHandler(null);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState s) {
    if (s == AppLifecycleState.resumed) refresh();
  }

  Future<dynamic> invoke(String method, [dynamic args]) async {
    try {
      return await channel.invokeMethod(method, args);
    } on PlatformException catch (e) {
      if (mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(e.message ?? 'خطا')));
      }
    } on MissingPluginException {
      if (mounted) setState(() => error = 'این برنامه به اندروید نیاز دارد');
    }
  }

  Future<void> refresh() async {
    final version = ++refreshVersion;
    final value = await invoke('getState');
    if (!mounted || version != refreshVersion || value is! Map) return;
    final page = value['historyPage'] as Map? ?? {};
    setState(() {
      state = value;
      history = List<Map>.from(page['items'] as List? ?? []);
      hasMoreHistory = page['hasMore'] == true;
      historyOffset = page['nextOffset'] as int? ?? 0;
      error = null;
    });
  }

  Future<void> change(Map values) async {
    await invoke('setSettings', values);
    await refresh();
  }

  Future<void> permission(String method) async {
    await invoke(method);
    await refresh();
  }

  Future<void> selectMode(String mode) async {
    if (changingMode) return;
    setState(() => changingMode = true);
    try {
      if (mode != 'NORMAL' && state['roleHeld'] != true) {
        await permission('requestRole');
        if (state['roleHeld'] != true) return;
      }
      if (mode != 'NORMAL' && state['contactsGranted'] != true) {
        await permission('requestContacts');
        // Android only supplies saved contacts to the screening service with this permission.
        if (state['contactsGranted'] != true) {
          if (mounted) {
            ScaffoldMessenger.of(context).showSnackBar(
              const SnackBar(
                content: Text(
                  'برای اجرای این حالت روی تماس مخاطبین، دسترسی مخاطبین لازم است.',
                ),
              ),
            );
          }
          return;
        }
      }
      await change({'selectedMode': mode});
    } finally {
      if (mounted) setState(() => changingMode = false);
    }
  }

  Future<void> loadMoreHistory() async {
    if (loadingHistory || !hasMoreHistory) return;
    setState(() => loadingHistory = true);
    final version = refreshVersion;
    try {
      final page = await invoke('getHistory', {'offset': historyOffset});
      if (!mounted || page is! Map || version != refreshVersion) return;
      setState(() {
        final ids = history.map((h) => h['id']).toSet();
        history.addAll(
          (page['items'] as List).cast<Map>().where(
            (h) => !ids.contains(h['id']),
          ),
        );
        hasMoreHistory = page['hasMore'] == true;
        historyOffset = page['nextOffset'] as int;
      });
    } finally {
      if (mounted) setState(() => loadingHistory = false);
    }
  }

  Widget group(List<Widget> children) => Container(
    margin: const EdgeInsets.only(bottom: 24),
    decoration: BoxDecoration(
      color: Theme.of(context).colorScheme.surface,
      borderRadius: BorderRadius.circular(22),
    ),
    child: Material(
      color: Theme.of(context).colorScheme.surface,
      borderRadius: BorderRadius.circular(22),
      clipBehavior: Clip.antiAlias,
      child: Column(children: children),
    ),
  );
  Widget empty(String text, IconData icon) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 64),
    child: Center(
      child: Column(
        children: [
          Icon(icon, size: 54, color: Colors.blueGrey.shade200),
          const SizedBox(height: 16),
          Text(text, style: const TextStyle(color: Colors.grey)),
        ],
      ),
    ),
  );
  @override
  Widget build(BuildContext context) {
    final numbers = (state['numbers'] as List? ?? [])
        .where((n) => (n['listType'] ?? 'ALLOWLIST') == list)
        .toList();
    return Scaffold(
      appBar: AppBar(
        title: Text(
          ['مدیریت تماس', 'تاریخچه', 'مخاطبین', 'پیامک'][tab],
          style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 30),
        ),
        actions: [
          IconButton(
            tooltip: 'حریم خصوصی و درباره برنامه',
            onPressed: showPrivacy,
            icon: const Icon(Icons.info_outline_rounded),
          ),
          if (tab == 2)
            IconButton(
              onPressed: add,
              icon: const Icon(Icons.add_circle_outline),
            ),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: tab,
        onDestinationSelected: (v) => setState(() => tab = v),
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.phone_outlined),
            label: 'تلفن',
          ),
          NavigationDestination(icon: Icon(Icons.history), label: 'تاریخچه'),
          NavigationDestination(
            icon: Icon(Icons.people_outline),
            label: 'مخاطبین',
          ),
          NavigationDestination(
            icon: Icon(Icons.chat_bubble_outline),
            label: 'پیامک',
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: refresh,
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(20),
          children: [
            if (error != null) Text(error!),
            if (tab == 0) ...[
              const SizedBox(height: 16),
              const Icon(
                Icons.phone_in_talk_rounded,
                size: 72,
                color: telegramBlue,
              ),
              const SizedBox(height: 24),
              group([
                for (final mode in [
                  ('NORMAL', 'عادی', Icons.phone_outlined),
                  ('ALLOWLIST', 'فقط مجازها', Icons.verified_user_outlined),
                  ('BLOCKLIST', 'بلاک‌لیست', Icons.block),
                  (
                    'DO_NOT_DISTURB',
                    'مزاحم نشوید',
                    Icons.do_not_disturb_on_outlined,
                  ),
                ])
                  ListTile(
                    enabled: !changingMode,
                    leading: Icon(mode.$3, color: telegramBlue),
                    title: Text(mode.$2),
                    subtitle: Text(switch (mode.$1) {
                      'NORMAL' => 'تماس‌ها به‌صورت عادی انجام می‌شوند',
                      'ALLOWLIST' => 'فقط شماره‌های فهرست مجاز زنگ می‌زنند',
                      'BLOCKLIST' => 'شماره‌های فهرست غیرمجاز مسدود می‌شوند',
                      _ => 'تماس‌های ورودی مسدود می‌شوند',
                    }),
                    trailing: (settings['selectedMode'] ?? 'NORMAL') == mode.$1
                        ? const Icon(Icons.check, color: telegramBlue)
                        : null,
                    onTap: () => selectMode(mode.$1),
                  ),
              ]),
              if (changingMode) const LinearProgressIndicator(),
              if (settings['selectedMode'] != null &&
                  settings['selectedMode'] != 'NORMAL' &&
                  (state['roleHeld'] != true ||
                      state['contactsGranted'] != true))
                group([
                  ListTile(
                    title: const Text(
                      'برای اجرای حالت انتخاب‌شده، دسترسی تماس و مخاطبین لازم است',
                    ),
                    trailing: const Icon(Icons.chevron_left),
                    onTap: () => selectMode(settings['selectedMode']),
                  ),
                ]),
              SwitchListTile.adaptive(
                title: const Text('اعلان تماس‌های مسدودشده'),
                value:
                    settings['notificationsEnabled'] != false &&
                    state['notificationsGranted'] == true,
                onChanged: (value) async {
                  if (value) await permission('requestNotifications');
                  if (value && state['notificationsGranted'] != true) return;
                  await change({'notificationsEnabled': value});
                },
              ),
            ],
            if (tab == 1) ...historyContent(),
            if (tab == 2) ...[
              SegmentedButton<String>(
                segments: const [
                  ButtonSegment(value: 'ALLOWLIST', label: Text('مجازها')),
                  ButtonSegment(value: 'BLOCKLIST', label: Text('غیرمجازها')),
                ],
                selected: {list},
                onSelectionChanged: (v) => setState(() => list = v.first),
              ),
              const SizedBox(height: 20),
              if (numbers.isEmpty)
                empty('افزودن از مخاطبین یا شماره جدید', Icons.person_add_alt),
              group([
                for (final n in numbers)
                  ListTile(
                    leading: CircleAvatar(
                      child: Text(
                        (n['displayName'] as String? ?? '').isEmpty
                            ? '#'
                            : n['displayName'][0],
                      ),
                    ),
                    title: Text(
                      n['displayName'] == ''
                          ? displayPhone(n['originalNumber'])
                          : n['displayName'],
                    ),
                    subtitle: Text(
                      displayPhone(n['originalNumber']),
                      textDirection: TextDirection.ltr,
                      textAlign: TextAlign.right,
                    ),
                    onTap: () => manual(n),
                    trailing: IconButton(
                      icon: const Icon(
                        Icons.remove_circle_outline,
                        color: Colors.redAccent,
                      ),
                      onPressed: () async {
                        await invoke('deleteNumber', n['id']);
                        await refresh();
                      },
                    ),
                  ),
              ]),
            ],
            if (tab == 3) ...[
              group([
                SwitchListTile.adaptive(
                  title: const Text('پاسخ خودکار پیامکی'),
                  subtitle: const Text(
                    'برای تماس‌های مسدودشده؛ با هزینه طبق تعرفه اپراتور',
                  ),
                  value: settings['autoReplyEnabled'] == true,
                  onChanged: (v) async {
                    if (v && state['smsGranted'] != true) {
                      await permission('requestSmsPermission');
                    }
                    if (v && state['smsGranted'] != true) return;
                    await change({'autoReplyEnabled': v});
                  },
                ),
                ListTile(
                  title: const Text('متن پیام'),
                  subtitle: Text(
                    settings['autoReplyText'] ??
                        'در حال حاضر امکان پاسخ‌گویی ندارم.',
                  ),
                  trailing: const Icon(Icons.edit_outlined),
                  onTap: editSms,
                ),
              ]),
              group([
                RadioGroup<int>(
                  groupValue:
                      settings['selectedSmsSubscriptionId'] as int? ?? -1,
                  onChanged: (value) => change({
                    'selectedSmsSubscriptionId': value == -1 ? null : value,
                  }),
                  child: Column(
                    children: [
                      const RadioListTile<int>(
                        title: Text('سیم‌کارت پیش‌فرض پیامک گوشی'),
                        value: -1,
                      ),
                      for (final sim in state['subscriptions'] as List? ?? [])
                        RadioListTile<int>(
                          title: Text(sim['label']),
                          value: sim['id'],
                        ),
                    ],
                  ),
                ),
                if (state['phoneStateGranted'] != true)
                  ListTile(
                    title: const Text('انتخاب سیم‌کارت'),
                    onTap: () => permission('requestPhoneState'),
                  ),
              ]),
            ],
          ],
        ),
      ),
    );
  }

  List<Widget> historyContent() {
    final visible = history
        .where((h) => historyFilter == 'ALL' || h['callType'] == 3)
        .toList();
    final days = <String, List<Map>>{};
    for (final h in visible) {
      days.putIfAbsent(h['dateKey'] as String? ?? '', () => []).add(h);
    }
    return [
      if (state['callLogGranted'] != true)
        group([
          ListTile(
            leading: const Icon(Icons.history_rounded),
            title: const Text('نمایش تاریخچه کامل گوشی'),
            subtitle: const Text(
              'برای تماس‌های ورودی، خروجی و ازدست‌رفته، اجازه خواندن تاریخچه را بدهید.',
            ),
            trailing: const Icon(Icons.chevron_left),
            onTap: () => explainPermission(
              'تاریخچه تماس',
              'برای نمایش تماس‌های گوشی، تاریخچه فقط روی همین دستگاه خوانده می‌شود و به جایی ارسال نمی‌شود.',
              'requestCallLog',
            ),
          ),
        ]),
      if (state['contactsGranted'] != true)
        group([
          ListTile(
            leading: const Icon(Icons.contacts_outlined),
            title: const Text('نمایش نام مخاطبین'),
            subtitle: const Text(
              'نام‌های ذخیره‌شده در دفترچه تلفن را نمایش بده',
            ),
            onTap: () => explainPermission(
              'مخاطبین',
              'برای نمایش نام تماس‌گیرنده، مخاطبین فقط روی همین دستگاه خوانده می‌شوند.',
              'requestContacts',
            ),
          ),
        ]),
      SegmentedButton<String>(
        segments: const [
          ButtonSegment(value: 'ALL', label: Text('همه تماس‌ها')),
          ButtonSegment(value: 'MISSED', label: Text('ازدست‌رفته')),
        ],
        selected: {historyFilter},
        onSelectionChanged: (value) =>
            setState(() => historyFilter = value.first),
      ),
      const SizedBox(height: 24),
      if (visible.isEmpty) empty('تماسی برای نمایش وجود ندارد', Icons.history),
      for (final day in days.values) ...[
        Padding(
          padding: const EdgeInsetsDirectional.only(start: 16, bottom: 12),
          child: Text(
            day.first['dateLabel'] as String? ?? '',
            style: Theme.of(context).textTheme.labelLarge,
          ),
        ),
        group([
          for (var i = 0; i < day.length; i++) ...[
            historyRow(day[i]),
            if (i < day.length - 1)
              const Divider(height: 1, indent: 72, endIndent: 16),
          ],
        ]),
      ],
      if (hasMoreHistory)
        Center(
          child: TextButton.icon(
            onPressed: loadingHistory ? null : loadMoreHistory,
            icon: loadingHistory
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(Icons.expand_more),
            label: const Text('نمایش تماس‌های قدیمی‌تر'),
          ),
        ),
    ];
  }

  Future<void> explainPermission(
    String title,
    String text,
    String method,
  ) async {
    final accepted = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(title),
        content: Text(text),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx, false),
            child: const Text('فعلاً نه'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('ادامه'),
          ),
        ],
      ),
    );
    if (accepted == true) await permission(method);
  }

  Widget historyRow(Map h) {
    final type = h['callType'] as int? ?? 0;
    final missed = type == 3 || type == 5 || type == 6;
    final scheme = Theme.of(context).colorScheme;
    final color = missed ? scheme.error : const Color(0xff28a86b);
    final name = h['displayName'] as String?;
    final number =
        h['displayNumber'] as String? ?? displayPhone(h['phoneNumber']);
    return ListTile(
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      leading: CircleAvatar(
        backgroundColor: scheme.primaryContainer,
        foregroundColor: scheme.onPrimaryContainer,
        child: const Icon(Icons.person_rounded),
      ),
      title: Text(
        name?.isNotEmpty == true ? name! : number,
        textDirection: name?.isNotEmpty == true ? null : TextDirection.ltr,
        textAlign: TextAlign.right,
        style: TextStyle(
          fontWeight: FontWeight.w600,
          color: missed ? scheme.error : null,
        ),
      ),
      subtitle: Padding(
        padding: const EdgeInsets.only(top: 5),
        child: Row(
          children: [
            Icon(callTypeIcon(type), size: 15, color: color),
            const SizedBox(width: 5),
            Expanded(child: Text(callTypeLabel(type), maxLines: 2)),
          ],
        ),
      ),
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            h['timeLabel'] as String? ?? '',
            textDirection: TextDirection.ltr,
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(width: 4),
          IconButton(
            tooltip: 'جزئیات تماس',
            icon: const Icon(Icons.info_outline_rounded, size: 22),
            onPressed: () => historyDetails(h),
          ),
        ],
      ),
      onTap: () => historyDetails(h),
    );
  }

  Future<void> historyDetails(Map h) => showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    builder: (ctx) => SafeArea(
      child: SingleChildScrollView(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const CircleAvatar(
                radius: 32,
                child: Icon(Icons.person_rounded, size: 36),
              ),
              const SizedBox(height: 16),
              if ((h['displayName'] as String? ?? '').isNotEmpty)
                Text(
                  h['displayName'],
                  style: Theme.of(ctx).textTheme.titleLarge,
                ),
              SelectableText(
                h['displayNumber'] ?? displayPhone(h['phoneNumber']),
                textDirection: TextDirection.ltr,
              ),
              const SizedBox(height: 20),
              ListTile(
                leading: Icon(callTypeIcon(h['callType'] as int? ?? 0)),
                title: Text(callTypeLabel(h['callType'] as int? ?? 0)),
                subtitle: Text(h['fullDate'] ?? ''),
              ),
              if ((h['duration'] as int? ?? 0) > 0 ||
                  h['callType'] == 1 ||
                  h['callType'] == 2)
                ListTile(
                  leading: const Icon(Icons.timer_outlined),
                  title: const Text('مدت تماس'),
                  subtitle: Text(durationLabel(h['duration'] as int? ?? 0)),
                ),
              if ((h['accountLabel'] as String? ?? '').isNotEmpty)
                ListTile(
                  leading: const Icon(Icons.sim_card_outlined),
                  title: const Text('سیم‌کارت'),
                  subtitle: Text(h['accountLabel']),
                ),
              if (smsLabel(h['smsResult']) != null)
                ListTile(
                  leading: const Icon(Icons.sms_outlined),
                  title: Text(smsLabel(h['smsResult'])!),
                ),
              if ((h['phoneNumber'] as String? ?? '').isNotEmpty)
                FilledButton.icon(
                  onPressed: () =>
                      invoke('dialNumber', {'number': h['phoneNumber']}),
                  icon: const Icon(Icons.call_rounded),
                  label: const Text('تماس'),
                ),
            ],
          ),
        ),
      ),
    ),
  );

  Future<void> showPrivacy() => showDialog<void>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: const Text('مدیریت تماس · نسخه ۱.۰.۰'),
      content: const SingleChildScrollView(child: Text(privacyText)),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(ctx),
          child: const Text('بستن'),
        ),
      ],
    ),
  );

  Future<void> editSms() async {
    final c = TextEditingController(
      text: settings['autoReplyText'] ?? 'در حال حاضر امکان پاسخ‌گویی ندارم.',
    );
    final text = await showDialog<String>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('متن پیامک'),
        content: TextField(controller: c, maxLines: 4),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('انصراف'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, c.text),
            child: const Text('ذخیره'),
          ),
        ],
      ),
    );
    if (text != null && text.trim().isNotEmpty) {
      await change({'autoReplyText': text.trim()});
    }
    c.dispose();
  }

  Future<void> manual([Map? n]) async {
    final name = TextEditingController(text: n?['displayName']);
    final phone = TextEditingController(text: n?['originalNumber']);
    final saved = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(n == null ? 'شماره جدید' : 'ویرایش مخاطب'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: name,
              decoration: const InputDecoration(labelText: 'نام'),
            ),
            TextField(
              controller: phone,
              keyboardType: TextInputType.phone,
              textDirection: TextDirection.ltr,
              decoration: const InputDecoration(
                labelText: 'شماره موبایل',
                hintText: '09123456789',
              ),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(ctx),
            child: const Text('انصراف'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('ذخیره'),
          ),
        ],
      ),
    );
    if (saved == true) {
      await invoke(n == null ? 'addNumber' : 'editNumber', {
        'id': n?['id'],
        'name': name.text,
        'number': phone.text,
        'listType': list,
      });
      await refresh();
    }
    name.dispose();
    phone.dispose();
  }

  Future<void> add() async {
    final choice = await showModalBottomSheet<int>(
      context: context,
      builder: (ctx) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              leading: const Icon(Icons.contacts_outlined),
              title: const Text('انتخاب از مخاطبین'),
              onTap: () => Navigator.pop(ctx, 0),
            ),
            ListTile(
              leading: const Icon(Icons.dialpad),
              title: const Text('ورود دستی'),
              onTap: () => Navigator.pop(ctx, 1),
            ),
          ],
        ),
      ),
    );
    if (choice == 1) {
      await manual();
      return;
    }
    if (choice != 0) return;
    if (state['contactsGranted'] != true) await permission('requestContacts');
    if (state['contactsGranted'] != true) return;
    final contacts = await invoke('getContacts') as List? ?? [];
    if (!mounted) return;
    final selected = <int>{};
    String search = '';
    final done = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, update) => SafeArea(
          child: SizedBox(
            height: MediaQuery.sizeOf(ctx).height * .85,
            child: Column(
              children: [
                ListTile(
                  title: const Text('انتخاب مخاطبین'),
                  trailing: TextButton(
                    onPressed: () => Navigator.pop(ctx, true),
                    child: Text('افزودن (${selected.length})'),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.all(16),
                  child: TextField(
                    decoration: const InputDecoration(
                      prefixIcon: Icon(Icons.search),
                      hintText: 'جستجو',
                    ),
                    onChanged: (v) => update(() => search = v),
                  ),
                ),
                Expanded(
                  child: ListView.builder(
                    itemCount: contacts.length,
                    itemBuilder: (ctx, i) {
                      final c = contacts[i];
                      if (!'${c['name']} ${displayPhone(c['number'])}'.contains(
                        search,
                      )) {
                        return const SizedBox.shrink();
                      }
                      return CheckboxListTile(
                        title: Text(c['name']),
                        subtitle: Text(
                          displayPhone(c['number']),
                          textDirection: TextDirection.ltr,
                          textAlign: TextAlign.right,
                        ),
                        value: selected.contains(i),
                        onChanged: (v) => update(
                          () =>
                              v == true ? selected.add(i) : selected.remove(i),
                        ),
                      );
                    },
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
    if (done == true) {
      for (final i in selected) {
        await invoke('addNumber', {
          ...Map<String, dynamic>.from(contacts[i]),
          'listType': list,
        });
      }
      await refresh();
    }
  }
}
