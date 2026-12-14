import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/ui/links.dart';

void main() {
  test('the privacy policy is a page of the web app on the same server', () {
    expect(
      privacyPolicyUrl('https://habits.example.com'),
      Uri.parse('https://habits.example.com/privacy'),
    );
  });

  test('the address is tidied the way the sign-in screen does it', () {
    expect(
      privacyPolicyUrl(' habits.example.com/api/ '),
      Uri.parse('https://habits.example.com/privacy'),
    );
  });

  test('an empty server field means the default server', () {
    expect(
      privacyPolicyUrl(''),
      Uri.parse('${AppController.defaultServer}/privacy'),
    );
  });
}
