import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../feel/feel.dart';
import '../../l10n/l10n.dart';
import '../../phone/root_shell_channel.dart';
import '../../state/phone_state.dart';
import '../common/list_page_row.dart';
import '../common/risk_notice.dart';
import '../shell/page_frame.dart';
import '../theme/app_icons.dart';
import 'phone_widgets.dart';

String rootShellErrorText(L10n l10n, String code) => switch (code) {
  'disabled' => l10n.rootShellErrorDisabled,
  'locked' => l10n.rootShellErrorLocked,
  'stopped' => l10n.rootShellErrorStopped,
  'rootUnavailable' => l10n.rootShellErrorRootUnavailable,
  'rootDisconnected' => l10n.rootShellErrorRootDisconnected,
  'cancelled' => l10n.rootShellErrorCancelled,
  'invalidArguments' => l10n.rootShellErrorInvalidArguments,
  'nativeUnavailable' => l10n.rootShellErrorNativeUnavailable,
  'invalidResponse' => l10n.rootShellErrorInvalidResponse,
  'timedOut' => l10n.rootShellErrorTimedOut,
  _ => l10n.rootShellErrorCode(code),
};

/// Root 命令的开关与通道状态。执行命令只走 agent 工具，这里不提供输入框。
class RootShellPage extends ConsumerStatefulWidget {
  const RootShellPage({super.key});

  @override
  ConsumerState<RootShellPage> createState() => _RootShellPageState();
}

class _RootShellPageState extends ConsumerState<RootShellPage> {
  static const _channel = RootShellChannel();
  static const _margin = EdgeInsets.fromLTRB(16, 12, 16, 12);

  RootShellStatus? _status;
  bool _busy = false;
  String? _errorCode;

  @override
  void initState() {
    super.initState();
    unawaited(_refresh());
  }

  Future<void> _refresh() async {
    final status = await _channel.status();
    if (!mounted) return;
    setState(() => _status = status);
  }

  Future<void> _toggle(bool value) async {
    if (value && !await confirmRisk(context, RiskNotices.rootShell)) return;
    setState(() {
      _busy = true;
      _errorCode = null;
    });
    final result = await _channel.configure(enabled: value);
    if (!mounted) return;
    setState(() {
      _busy = false;
      _errorCode = result.ok ? null : result.errorCode ?? 'invalidResponse';
    });
    await _refresh();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final phone = ref.watch(phoneProvider);
    final status = _status;
    final supported = status?.supported ?? false;
    final enabled = status?.enabled ?? false;
    final root = status?.root;
    final connected = root?.connected ?? false;
    return AppPage.list(
      title: l10n.rootShellTitle,
      children: [
        PhoneNote(text: l10n.rootShellIntro),
        if (!phone.status.enabled) PhoneNote(tone: NoteTone.warn, text: l10n.rootShellMasterOff),
        if (status != null && !supported)
          PhoneNote(
            key: const ValueKey('root-shell-native-unavailable'),
            tone: NoteTone.warn,
            text: l10n.rootShellErrorNativeUnavailable,
          ),
        if (root case final r? when r.checked && !r.connected)
          PhoneNote(
            key: const ValueKey('root-shell-need-root'),
            tone: NoteTone.warn,
            text: l10n.rootShellNeedRoot,
          ),
        ListPageCard(
          margin: _margin,
          children: [
            ListPageRow(
              key: const ValueKey('root-shell-switch'),
              icon: AppIcons.terminal,
              title: l10n.rootShellEnable,
              subtitle: l10n.rootShellEnableHint,
              subtitleMaxLines: 8,
              chevron: false,
              onTap: phone.status.enabled && supported && !_busy ? () => unawaited(_toggle(!enabled)) : null,
              trailing: Switch(
                value: enabled,
                onChanged: phone.status.enabled && supported && !_busy ? feelToggle(_toggle) : null,
              ),
            ),
          ],
        ),
        if (_errorCode case final code?)
          PhoneNote(
            key: const ValueKey('root-shell-operation-error'),
            tone: NoteTone.warn,
            text: rootShellErrorText(l10n, code),
          ),
        if (enabled)
          ListPageCard(
            margin: _margin,
            children: [
              ListPageRow(
                key: const ValueKey('root-shell-status'),
                icon: connected ? AppIcons.success : AppIcons.pending,
                title: l10n.rootShellStatus,
                value: connected ? l10n.rootShellReady : l10n.rootShellErrorRootUnavailable,
              ),
            ],
          ),
      ],
    );
  }
}
