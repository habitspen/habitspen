import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:local_auth/local_auth.dart';
import 'package:local_auth_android/local_auth_android.dart';

/// How an unlock attempt ended.
enum AuthOutcome {
  success,

  /// The user closed the prompt, or Android interrupted it.
  cancelled,

  /// The phone has no screen lock (PIN, pattern or password) set up.
  notSetUp,

  /// Too many failed attempts; Android blocks tries for a while.
  lockedOut,

  /// Anything else went wrong.
  failed,
}

/// Asks the phone to confirm it is the owner: fingerprint (or face), with
/// the phone's own PIN, pattern or password as the fallback.
abstract class Authenticator {
  /// Whether this phone can confirm the owner at all.
  Future<bool> available();

  Future<AuthOutcome> authenticate(String reason);
}

class DeviceAuthenticator implements Authenticator {
  final _auth = LocalAuthentication();

  @override
  Future<bool> available() async {
    try {
      return await _auth.isDeviceSupported();
    } catch (error) {
      debugPrint('Device authentication unavailable: $error');
      return false;
    }
  }

  @override
  Future<AuthOutcome> authenticate(String reason) async {
    try {
      final ok = await _auth.authenticate(
        localizedReason: reason,
        authMessages: const [
          AndroidAuthMessages(signInTitle: 'Unlock Habits Pen'),
        ],
        // A face match unlocks straight away, without an extra confirm tap.
        sensitiveTransaction: false,
      );
      return ok ? AuthOutcome.success : AuthOutcome.cancelled;
    } on LocalAuthException catch (error) {
      switch (error.code) {
        case LocalAuthExceptionCode.noCredentialsSet:
          return AuthOutcome.notSetUp;
        case LocalAuthExceptionCode.temporaryLockout:
        case LocalAuthExceptionCode.biometricLockout:
          return AuthOutcome.lockedOut;
        case LocalAuthExceptionCode.userCanceled:
        case LocalAuthExceptionCode.systemCanceled:
        case LocalAuthExceptionCode.timeout:
        case LocalAuthExceptionCode.userRequestedFallback:
        case LocalAuthExceptionCode.authInProgress:
        case LocalAuthExceptionCode.uiUnavailable:
          return AuthOutcome.cancelled;
        default:
          debugPrint('Unlock failed: ${error.code} ${error.description}');
          return AuthOutcome.failed;
      }
    } catch (error) {
      debugPrint('Unlock failed: $error');
      return AuthOutcome.failed;
    }
  }
}

/// Keeps the app's content out of Android's recent-apps view while the
/// lock is on (Android 13 and later; screenshots still work).
class RecentsPrivacy {
  static const _channel = MethodChannel('habits/privacy');

  static Future<void> hideContent(bool hide) async {
    if (defaultTargetPlatform != TargetPlatform.android || kIsWeb) return;
    try {
      await _channel.invokeMethod<void>('hideInRecents', hide);
    } on MissingPluginException {
      // Tests and other platforms have no such channel.
    } catch (error) {
      debugPrint('Could not change the recent-apps preview: $error');
    }
  }
}
