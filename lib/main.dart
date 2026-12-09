import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

void main() => runApp(const CallManagerApp());
const channel = MethodChannel('com.example.phone_app/call_manager');

class CallManagerApp extends StatelessWidget {
  const CallManagerApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: ThemeData(
      useMaterial3: true,
      scaffoldBackgroundColor: const Color(0xfff2f2f7),
      colorScheme: ColorScheme.fromSeed(seedColor: const Color(0xff007aff)),
      appBarTheme: const AppBarTheme(
        backgroundColor: Color(0xfff2f2f7),
        surfaceTintColor: Colors.transparent,
      ),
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
  Map state = {};
  int tab = 0;
  String list = 'ALLOWLIST';
  String query = '';
  String? error;
  Map get settings => state['settings'] as Map? ?? {};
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
  void didChangeAppLifecycleState(AppLifecycleState s) {
    if (s == AppLifecycleState.resumed) refresh();
  }

  Future<dynamic> invoke(String method, [dynamic args]) async {
    try {
      return await channel.invokeMethod(method, args);
    } on PlatformException catch (e) {
      if (mounted)
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(e.message ?? 'خطا')));
    } on MissingPluginException {
      if (mounted) setState(() => error = 'این برنامه به اندروید نیاز دارد');
    }
  }

  Future<void> refresh() async {
    final value = await invoke('getState');
    if (mounted) setState(() => state = value as Map? ?? {});
  }

  Future<void> change(Map values) async {
    await invoke('setSettings', {...settings, ...values});
    await refresh();
  }

  Future<void> permission(String method) async {
    await invoke(method);
    await refresh();
  }

  Widget group(List<Widget> children) => Container(
    margin: const EdgeInsets.only(bottom: 24),
    decoration: BoxDecoration(
      color: Colors.white,
      borderRadius: BorderRadius.circular(22),
    ),
    child: Material(color: Colors.white, borderRadius: BorderRadius.circular(22), clipBehavior: Clip.antiAlias, child: Column(children: children)),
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
    final history = state['history'] as List? ?? [];
    return Scaffold(
      appBar: AppBar(
        title: Text(
          ['تلفن', 'اخیر', 'مخاطبین', 'پیامک'][tab],
          style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 30),
        ),
        actions: [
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
          NavigationDestination(icon: Icon(Icons.history), label: 'اخیر'),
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
          padding: const EdgeInsets.all(20),
          children: [
            if (error != null) Text(error!),
            if (tab == 0) ...[
              const SizedBox(height: 16),
              const Icon(
                Icons.phone_in_talk_rounded,
                size: 72,
                color: Color(0xff007aff),
              ),
              const SizedBox(height: 24),
              group([
                SwitchListTile.adaptive(
                  title: const Text('غربالگری تماس'),
                  value: settings['screeningEnabled'] == true,
                  onChanged: (v) async {
                    if (v && state['roleHeld'] != true)
                      await permission('requestRole');
                    if (v && state['contactsGranted'] != true)
                      await permission('requestContacts');
                    await change({'screeningEnabled': v});
                  },
                ),
                for (final mode in [
                  ('NORMAL', 'عادی', Icons.phone_outlined),
                  ('ALLOWLIST', 'فقط مجازها', Icons.verified_user_outlined),
                  ('BLOCKLIST', 'بلاک‌لیست', Icons.block),
                ])
                  ListTile(
                    leading: Icon(mode.$3, color: const Color(0xff007aff)),
                    title: Text(mode.$2),
                    trailing: settings['selectedMode'] == mode.$1
                        ? const Icon(Icons.check, color: Colors.blue)
                        : null,
                    onTap: () => change({'selectedMode': mode.$1}),
                  ),
              ]),
              if (state['roleHeld'] != true)
                group([
                  ListTile(
                    title: const Text('فعال‌سازی دسترسی تماس'),
                    trailing: const Icon(Icons.chevron_left),
                    onTap: () => permission('requestRole'),
                  ),
                ]),
            ],
            if (tab == 1) ...[
              if (history.isEmpty) empty('هنوز تماسی ثبت نشده', Icons.history),
              for (final h in history) historyRow(h),
            ],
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
                          ? n['originalNumber']
                          : n['displayName'],
                    ),
                    subtitle: Text(n['originalNumber']),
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
                  value: settings['autoReplyEnabled'] == true,
                  onChanged: (v) async {
                    if (v && state['smsGranted'] != true)
                      await permission('requestSmsPermission');
                    if (v && state['smsGranted'] != true) return;
                    await change({'autoReplyEnabled': v});
                  },
                ),
                ListTile(
                  title: const Text('متن پیام'),
                  subtitle: Text(settings['autoReplyText'] ?? ''),
                  trailing: const Icon(Icons.edit_outlined),
                  onTap: editSms,
                ),
              ]),
              group([
                for (final sim in state['subscriptions'] as List? ?? [])
                  RadioListTile<int>(
                    title: Text(sim['label']),
                    value: sim['id'],
                    groupValue: settings['selectedSmsSubscriptionId'],
                    onChanged: (v) => change({'selectedSmsSubscriptionId': v}),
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

  Widget historyRow(Map h) {
    final rejected = h['decision'] == 'REJECT';
    final time = DateTime.fromMillisecondsSinceEpoch(
      h['timestamp'] as int? ?? 0,
    ).toLocal();
    String name = h['phoneNumber'] ?? 'ناشناس';
    for (final n in state['numbers'] as List? ?? []) {
      if (n['originalNumber'] == name || n['normalizedNumber'] == name) {
        if (n['displayName'] != '') name = n['displayName'];
      }
    }
    return ListTile(
      contentPadding: const EdgeInsets.symmetric(vertical: 6),
      leading: CircleAvatar(
        backgroundColor: rejected
            ? const Color(0xffffecec)
            : const Color(0xffe5f1ff),
        child: Icon(
          rejected ? Icons.call_missed : Icons.call_received,
          color: rejected ? Colors.red : Colors.blue,
        ),
      ),
      title: Text(
        name,
        style: TextStyle(
          fontWeight: FontWeight.w600,
          color: rejected ? Colors.red : null,
        ),
      ),
      subtitle: Text(
        '${rejected ? 'مسدودشده' : 'ورودی'}${h['smsResult'] == null ? '' : ' · پیامک: ${h['smsResult']}'}',
      ),
      trailing: Text(
        '${time.month}/${time.day}\n${time.hour.toString().padLeft(2, '0')}:${time.minute.toString().padLeft(2, '0')}',
        textAlign: TextAlign.center,
        style: const TextStyle(color: Colors.grey, fontSize: 12),
      ),
    );
  }

  Future<void> editSms() async {
    final c = TextEditingController(text: settings['autoReplyText']);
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
    if (text != null) await change({'autoReplyText': text});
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
              decoration: const InputDecoration(labelText: 'شماره موبایل'),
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
                      if (!'${c['name']} ${c['number']}'.contains(search))
                        return const SizedBox.shrink();
                      return CheckboxListTile(
                        title: Text(c['name']),
                        subtitle: Text(c['number']),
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
