import 'package:flutter/services.dart';

import 'phone_channel.dart' show PhoneRootStatus;

Map<Object?, Object?> _map(Object? value) => value is Map ? value.cast<Object?, Object?>() : const {};

String? _code(Object? value) =>
    value is String && RegExp(r'^[a-zA-Z][a-zA-Z0-9_]{0,63}$').hasMatch(value) ? value : null;

class RootShellStatus {
  const RootShellStatus({this.supported = false, this.enabled = false, this.root = const PhoneRootStatus()});

  const RootShellStatus.unavailable() : this(supported: false);

  factory RootShellStatus.fromMap(Map<Object?, Object?> value) {
    if (value['v'] != 1 || value['v'] is! int || value['enabled'] is! bool || value['root'] is! Map) {
      return const RootShellStatus.unavailable();
    }
    return RootShellStatus(
      supported: true,
      enabled: value['enabled'] == true,
      root: PhoneRootStatus.fromMap(_map(value['root'])),
    );
  }

  final bool supported;
  final bool enabled;
  final PhoneRootStatus root;
}

class RootShellResult {
  const RootShellResult(this.ok, {this.errorCode});

  factory RootShellResult.fromMap(Map<Object?, Object?> value) {
    if (value['ok'] == true) return const RootShellResult(true);
    return RootShellResult(false, errorCode: _code(value['errorCode']) ?? 'invalidResponse');
  }

  final bool ok;
  final String? errorCode;
}

/// Reads and flips the root_shell switch; executing commands stays on the agent tools.
class RootShellChannel {
  const RootShellChannel();

  static const _channel = MethodChannel('dsh/phone');

  Future<RootShellStatus> status() async {
    try {
      final value = await _channel.invokeMethod<Object?>('rootShellStatus');
      if (value is! Map) return const RootShellStatus.unavailable();
      return RootShellStatus.fromMap(value.cast<Object?, Object?>());
    } on MissingPluginException {
      return const RootShellStatus.unavailable();
    } on PlatformException {
      return const RootShellStatus.unavailable();
    }
  }

  Future<RootShellResult> configure({required bool enabled}) async {
    try {
      final value = await _channel.invokeMethod<Object?>('configureRootShell', {'enabled': enabled});
      return RootShellResult.fromMap(_map(value));
    } on MissingPluginException {
      return const RootShellResult(false, errorCode: 'nativeUnavailable');
    } on PlatformException catch (error) {
      return RootShellResult(false, errorCode: _code(error.code) ?? 'invalidResponse');
    }
  }
}
