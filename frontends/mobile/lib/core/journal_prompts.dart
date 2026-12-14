/// The 24 built-in reflection prompts, matching `shared/journal-prompts.json`
/// so Android and Web never drift.
library;

class CuratedJournalPrompt {
  const CuratedJournalPrompt({
    required this.id,
    required this.text,
    required this.category,
  });

  final String id;
  final String text;
  final String category;
}

const curatedJournalPrompts = <CuratedJournalPrompt>[
  CuratedJournalPrompt(
    id: 'gratitude-1',
    text: 'What small moment today would you want to remember next month?',
    category: 'gratitude',
  ),
  CuratedJournalPrompt(
    id: 'gratitude-2',
    text: 'Who made your day a little easier or lighter today?',
    category: 'gratitude',
  ),
  CuratedJournalPrompt(
    id: 'gratitude-3',
    text:
        'What ordinary thing worked smoothly today that you usually overlook?',
    category: 'gratitude',
  ),
  CuratedJournalPrompt(
    id: 'gratitude-4',
    text: 'What skill, tool, or past choice of yours paid off today?',
    category: 'gratitude',
  ),
  CuratedJournalPrompt(
    id: 'energy-1',
    text: 'When did your energy feel highest today, and what were you doing?',
    category: 'energy',
  ),
  CuratedJournalPrompt(
    id: 'energy-2',
    text: 'What drained you more than expected today?',
    category: 'energy',
  ),
  CuratedJournalPrompt(
    id: 'energy-3',
    text: 'How did sleep, food, or movement shape your mood today?',
    category: 'energy',
  ),
  CuratedJournalPrompt(
    id: 'energy-4',
    text: 'What gave you a genuine lift without costing you later?',
    category: 'energy',
  ),
  CuratedJournalPrompt(
    id: 'friction-1',
    text: 'Where did you hesitate or put something off today, and why?',
    category: 'friction',
  ),
  CuratedJournalPrompt(
    id: 'friction-2',
    text:
        'What annoyance repeated today that you could remove once and for all?',
    category: 'friction',
  ),
  CuratedJournalPrompt(
    id: 'friction-3',
    text: 'What took more willpower than it should have today?',
    category: 'friction',
  ),
  CuratedJournalPrompt(
    id: 'friction-4',
    text: 'If you could redo one hour of today, which hour and why?',
    category: 'friction',
  ),
  CuratedJournalPrompt(
    id: 'habits-1',
    text: 'Which habit felt almost automatic today?',
    category: 'habits',
  ),
  CuratedJournalPrompt(
    id: 'habits-2',
    text: 'What cue or environment change helped (or hurt) your routine today?',
    category: 'habits',
  ),
  CuratedJournalPrompt(
    id: 'habits-3',
    text: 'If you skipped a habit today, was it timing, energy, or scope?',
    category: 'habits',
  ),
  CuratedJournalPrompt(
    id: 'habits-4',
    text: 'Which habit deserves a smaller, easier version on busy days?',
    category: 'habits',
  ),
  CuratedJournalPrompt(
    id: 'focus-1',
    text: 'What actually mattered most today, and did it get your best hours?',
    category: 'focus',
  ),
  CuratedJournalPrompt(
    id: 'focus-2',
    text: 'What pulled your attention away when you wanted to stay locked in?',
    category: 'focus',
  ),
  CuratedJournalPrompt(
    id: 'focus-3',
    text: 'What is one unfinished thing you can either schedule or drop?',
    category: 'focus',
  ),
  CuratedJournalPrompt(
    id: 'focus-4',
    text: 'What deserves your first 30 minutes tomorrow morning?',
    category: 'focus',
  ),
  CuratedJournalPrompt(
    id: 'wind_down-1',
    text: 'What can you set down tonight so tomorrow starts cleaner?',
    category: 'wind_down',
  ),
  CuratedJournalPrompt(
    id: 'wind_down-2',
    text:
        'What is one thing you handled well enough today, even if imperfectly?',
    category: 'wind_down',
  ),
  CuratedJournalPrompt(
    id: 'wind_down-3',
    text: 'How does your mind feel right now in three honest words?',
    category: 'wind_down',
  ),
  CuratedJournalPrompt(
    id: 'wind_down-4',
    text: 'What boundary or rest would serve you best tonight?',
    category: 'wind_down',
  ),
];
