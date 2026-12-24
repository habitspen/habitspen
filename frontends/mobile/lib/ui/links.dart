import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../data/api_client.dart';
import '../data/system_channel.dart';
import 'hp_theme.dart';

/// Opens a web page in the phone's browser. Tests replace it.
Future<bool> Function(Uri url) openInBrowser = SystemChannel.openUrl;

String _resolvedBase(String server) {
  final base = ApiClient.normalizeUrl(server);
  return base.isEmpty ? AppController.defaultServer : base;
}

/// The privacy policy, a page of the web app on [server] (the address on the
/// sign-in screen; the default server when it's empty). Google Play asks for
/// it inside the app as well as on the store listing.
Uri privacyPolicyUrl(String server) =>
    Uri.parse('${_resolvedBase(server)}/privacy');

/// The terms page on [server].
Uri termsUrl(String server) => Uri.parse('${_resolvedBase(server)}/terms');

/// The help page on [server].
Uri helpUrl(String server) => Uri.parse('${_resolvedBase(server)}/help');

/// Opens [url] in the phone's browser, reporting cleanly if no browser exists.
Future<void> openPageInBrowser(
  BuildContext context,
  Uri url, {
  String fallbackLabel = 'The page',
}) async {
  var opened = false;
  try {
    opened = await openInBrowser(url);
  } on Exception {
    opened = false; // no browser on the phone
  }
  if (!opened && context.mounted) {
    final msg = "Couldn't open a browser. $fallbackLabel is at $url";
    showHpToast(context, msg, isError: true);
  }
}
