import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

const rootMethods = MethodChannel('dsh/phone');

Map<String, Object?> rootStatus({
  bool enabled = false,
  bool checked = true,
  bool connected = false,
  bool starting = false,
  String? reasonCode,
}) => {
  'v': 1,
  'enabled': enabled,
  'root': {'checked': checked, 'available': false, 'connected': connected, 'starting': starting, 'reasonCode': reasonCode},
};

class RootNative {
  RootNative({Map<String, Object?>? status}) : status = status ?? rootStatus();

  Map<String, Object?> status;
  final calls = <MethodCall>[];
  final replies = <String, Object?>{};
  FutureOr<Object?> Function(MethodCall call)? onCall;

  Iterable<MethodCall> callsOf(String method) => calls.where((call) => call.method == method);

  void install() {
    final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(rootMethods, _handle);
    addTearDown(() => messenger.setMockMethodCallHandler(rootMethods, null));
  }

  Future<Object?> _handle(MethodCall call) async {
    calls.add(call);
    if (onCall != null) return onCall!(call);
    if (replies.containsKey(call.method)) return replies[call.method];
    switch (call.method) {
      case 'rootShellStatus':
        return status;
      case 'configureRootShell':
        final args = call.arguments as Map;
        status = {...status, 'enabled': args['enabled']};
        return {'ok': true};
      default:
        throw MissingPluginException(call.method);
    }
  }
}
