import 'package:dsh_app/phone/root_shell_channel.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

import 'support.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = RootShellChannel();

  test('status is its own switch, typed and fail-closed', () async {
    final native = RootNative(status: rootStatus(enabled: true, checked: false))..install();
    final status = await channel.status();
    expect(native.calls.map((call) => call.method), ['rootShellStatus']);
    expect(status.supported, isTrue);
    expect(status.enabled, isTrue);
    expect(status.root.checked, isFalse);
    expect(status.root.connected, isFalse);
    for (final value in <Map<Object?, Object?>>[
      {},
      {...rootStatus(), 'v': 2},
      {...rootStatus(), 'v': 1.0},
      {...rootStatus(), 'enabled': 1},
      {...rootStatus(), 'root': 'connected'},
    ]) {
      final bad = RootShellStatus.fromMap(value);
      expect(bad.supported, isFalse);
      expect(bad.enabled, isFalse);
    }
  });

  test('configure sends the switch alone and reports the native outcome', () async {
    final native = RootNative()..install();
    expect((await channel.configure(enabled: true)).ok, isTrue);
    native.replies['configureRootShell'] = {'ok': false, 'errorCode': 'disabled'};
    final refused = await channel.configure(enabled: false);
    expect(refused.ok, isFalse);
    expect(refused.errorCode, 'disabled');
    expect(native.calls.first.arguments, {'enabled': true});
  });

  test('a missing native side never reports a usable channel', () async {
    final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(rootMethods, (call) => throw MissingPluginException(call.method));
    addTearDown(() => messenger.setMockMethodCallHandler(rootMethods, null));
    final status = await channel.status();
    expect(status.supported, isFalse);
    final result = await channel.configure(enabled: true);
    expect(result.ok, isFalse);
    expect(result.errorCode, isNotNull);
  });
}
