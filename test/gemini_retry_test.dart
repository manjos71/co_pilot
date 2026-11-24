import 'package:flutter_test/flutter_test.dart';
import 'package:gcodeflow/services/gemini_service.dart';

void main() {
  test('cascata não usa modelos desligados pelo Google', () {
    expect(GeminiAssistantService.candidateModels, isNot(contains('gemini-2.5-flash')));
    expect(GeminiAssistantService.retiredModels, contains('gemini-2.5-flash'));
    for (final m in GeminiAssistantService.candidateModels) {
      expect(GeminiAssistantService.retiredModels, isNot(contains(m)));
    }
  });
}
