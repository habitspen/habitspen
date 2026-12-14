/// Android's own document picker for the guest's backup file
/// (`MainActivity.kt`, MethodChannel `"habits/backup"`): `ACTION_CREATE_DOCUMENT`
/// to save and `ACTION_OPEN_DOCUMENT` to open, wherever the person picks
/// (Downloads, Drive, …). No storage permission and no extra package.
library;

import 'package:flutter/services.dart';

import 'backup.dart';

/// Lets tests answer the channel's calls instead of Android.
typedef BackupFilesHandler = Future<Object?> Function(
  String method,
  Object? arguments,
);

class BackupFiles {
  static const _channel = MethodChannel('habits/backup');

  /// When set (tests), answers every call instead of Android.
  static BackupFilesHandler? testHandler;

  static Future<Object?> _invoke(String method, Object? arguments) {
    final hook = testHandler;
    if (hook != null) return hook(method, arguments);
    return _channel.invokeMethod<Object?>(method, arguments);
  }

  /// Asks where to save [bytes] as [fileName] (with [mimeType]). True once
  /// it is written, false when the person closed the picker. Throws
  /// [PlatformException] when the file couldn't be written.
  static Future<bool> save(
    String fileName,
    Uint8List bytes, {
    String mimeType = 'application/json',
  }) async =>
      await _invoke('save', {
        'name': fileName,
        'mimeType': mimeType,
        'bytes': bytes,
      }) ==
      true;

  /// Lets the person pick a file and returns its bytes, or null when they
  /// closed the picker (or it was already open). Throws [BackupRefused] with
  /// the words for what went wrong: a file over [maxBackupBytes] can't be a
  /// backup this app reads; no picker on the phone, or a file the provider
  /// couldn't hand over, is the phone's problem, not the file's.
  static Future<Uint8List?> open() async {
    try {
      final result = await _invoke('open', {'maxBytes': maxBackupBytes});
      if (result == null) return null;
      if (result is Uint8List) return result;
      if (result is List<int>) return Uint8List.fromList(result);
      throw const BackupRefused.unreadable();
    } on PlatformException catch (error) {
      switch (error.code) {
        case 'busy':
          return null; // A picker is already open: this tap is ignored.
        case 'too_large':
          throw const BackupRefused.unreadable();
        case 'no_picker':
          throw const BackupRefused(backupNoPickerMessage);
        default: // read_failed, or anything else from the provider
          throw const BackupRefused(backupReadFailedMessage);
      }
    } on MissingPluginException {
      throw const BackupRefused(backupNoPickerMessage);
    }
  }
}
