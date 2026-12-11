import 'package:dsh_app/l10n/l10n.dart';
import 'package:dsh_app/state/phone_state.dart';
import 'package:dsh_app/ui/common/risk_notice.dart';
import 'package:dsh_app/ui/phone/root_shell_page.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../shell/golden_harness.dart';
import '../harness.dart' show settlePhone;
import '../support.dart' show phoneStatus;
import 'support.dart';

class _Phone extends PhoneController {
  _Phone({required this.enabled});

  final bool enabled;

  @override
  PhoneState build() => PhoneState(
    loaded: true,
    status: PhoneStatus.fromMap(phoneStatus(enabled: enabled, a11y: false, androidOk: false)),
    policies: const PhonePolicies(confirmMode: PhoneConfirmMode.always),
  );

  @override
  Future<bool> refreshStatus() async => true;
}

Future<RootNative> _pump(WidgetTester tester, {RootNative? native, bool phoneEnabled = true}) async {
  tester.view.devicePixelRatio = 2;
  tester.view.physicalSize = const Size(390 * 2, 2600 * 2);
  addTearDown(tester.view.reset);
  final fake = native ?? RootNative();
  fake.install();
  await tester.pumpWidget(
    goldenApp(
      home: const RootShellPage(),
      brightness: Brightness.light,
      overrides: [phoneProvider.overrideWith(() => _Phone(enabled: phoneEnabled))],
    ),
  );
  await settlePhone(tester);
  return fake;
}

Future<void> _tap(WidgetTester tester, Finder finder) async {
  await Scrollable.ensureVisible(tester.element(finder), alignment: 0.5);
  await tester.pumpAndSettle();
  expect(finder.hitTestable(), findsOneWidget);
  await tester.tap(finder);
  await tester.pumpAndSettle();
}

Switch _switch(WidgetTester tester) => tester.widget<Switch>(
  find.descendant(of: find.byKey(const ValueKey('root-shell-switch')), matching: find.byType(Switch)),
);

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  testWidgets('default page shows the switch, and the native side is fail-closed without it', (tester) async {
    final native = await _pump(tester);
    expect(_switch(tester).value, isFalse);
    expect(_switch(tester).onChanged, isNotNull);
    expect(find.text(appL10n.rootShellIntro), findsOneWidget);
    expect(find.byKey(const ValueKey('root-shell-operation-error')), findsNothing);
    expect(find.byKey(const ValueKey('root-shell-status')), findsNothing);
    expect(native.calls.map((call) => call.method), ['rootShellStatus']);
    expect(tester.takeException(), isNull);
  });

  testWidgets('master off blocks the switch but keeps the page readable', (tester) async {
    await _pump(tester, phoneEnabled: false);
    expect(find.text(appL10n.rootShellMasterOff), findsOneWidget);
    expect(_switch(tester).onChanged, isNull);
  });

  testWidgets('a build without the native module reports unavailable', (tester) async {
    await _pump(tester, native: RootNative(status: const <String, Object?>{'v': 0}));
    expect(find.byKey(const ValueKey('root-shell-native-unavailable')), findsOneWidget);
    expect(_switch(tester).onChanged, isNull);
  });

  testWidgets('enabling needs the high risk notice and then configures the switch', (tester) async {
    final native = await _pump(tester);
    await _tap(tester, find.byKey(const ValueKey('root-shell-switch')));
    expect(find.byType(RiskNoticeSheet), findsOneWidget);
    final notice = tester.widget<RiskNoticeSheet>(find.byType(RiskNoticeSheet)).notice;
    expect(notice.id, 'phone.root-shell');
    expect(notice.level, RiskLevel.high);
    expect(find.byKey(const ValueKey('risk-silence')), findsNothing);
    expect(native.callsOf('configureRootShell'), isEmpty);
    await _tap(tester, find.byKey(const ValueKey('risk-confirm')));
    expect(native.callsOf('configureRootShell').single.arguments, {'enabled': true});
    expect(_switch(tester).value, isTrue);
    expect(find.byKey(const ValueKey('root-shell-status')), findsOneWidget);

    // Turning it off never opens the notice again.
    await _tap(tester, find.byKey(const ValueKey('root-shell-switch')));
    expect(find.byType(RiskNoticeSheet), findsNothing);
    expect(native.callsOf('configureRootShell'), hasLength(2));
    expect(_switch(tester).value, isFalse);
  });
}
