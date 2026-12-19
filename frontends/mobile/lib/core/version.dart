/// This app's version, sent to the server with every request (the server
/// answers apps older than its minimum with "Update required").
///
/// Keep it the same as `version:` in pubspec.yaml; test/version_test.dart
/// fails otherwise. Raise it with every release.
const appVersion = '4.0.21+40';

/// What the app calls itself in the X-Habits-Client header.
const clientName = 'android/$appVersion';
