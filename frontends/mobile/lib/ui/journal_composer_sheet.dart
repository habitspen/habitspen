import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/journal_prompts.dart';
import '../core/models.dart';
import '../data/repository.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'journal_markdown.dart';
import 'journal_mood.dart';
import 'journal_screen.dart' show formatSheetTime, journalDayLabel;

Future<bool?> openJournalComposer(
  BuildContext context, {
  JournalEntry? entry,
  String? initialDay,
  String? initialJournalId,
  String? initialHabitId,
  String? initialCategoryId,
}) {
  return showHpBottomSheet<bool>(
    context: context,
    tall: true,
    maxHeightFactor: 0.96,
    showHandle: false,
    guardedDrag: true,
    builder: (_) => _JournalComposerSheet(
      entry: entry,
      initialDay: initialDay,
      initialJournalId: initialJournalId,
      initialHabitId: initialHabitId,
      initialCategoryId: initialCategoryId,
      outerContext: context,
    ),
  );
}

enum _ComposerPanel { none, more, mood, link, prompt, journal, date }

class _JournalComposerSheet extends StatefulWidget {
  const _JournalComposerSheet({
    this.entry,
    this.initialDay,
    this.initialJournalId,
    this.initialHabitId,
    this.initialCategoryId,
    this.outerContext,
  });

  final JournalEntry? entry;
  final String? initialDay;
  final String? initialJournalId;
  final String? initialHabitId;
  final String? initialCategoryId;
  final BuildContext? outerContext;

  @override
  State<_JournalComposerSheet> createState() => _JournalComposerSheetState();
}

class _JournalComposerSheetState extends State<_JournalComposerSheet>
    with SingleTickerProviderStateMixin {
  late final TextEditingController _titleController;
  late String _prevTitle;
  late final JournalRichEditingController _bodyController;
  late final FocusNode _bodyFocus;

  late String _day;
  String? _journalId;
  JournalMood? _mood;
  String? _habitId;
  String? _categoryId;
  late String _promptText;
  late List<String> _legacyTags;
  int _promptIndex = 0;
  _ComposerPanel _panel = _ComposerPanel.none;
  _ComposerPanel _renderedPanel = _ComposerPanel.none;
  late final AnimationController _panelAnim = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 260),
    reverseDuration: const Duration(milliseconds: 200),
    value: 0.0,
  )..addStatusListener(_onPanelAnimStatus);
  bool _confirmDiscard = false;
  bool _saving = false;

  late final String _initialTitle;
  late final String _initialBody;
  late final String _initialDay;
  late String? _initialJournalId;
  bool _seededJournal = false;
  late final JournalMood? _initialMood;
  late final String? _initialHabitId;
  late final String? _initialCategoryId;
  late final String _initialPromptText;
  late final List<String> _initialLegacyTags;

  @override
  void initState() {
    super.initState();
    final e = widget.entry;
    final today = todayString();
    _initialTitle = e?.title ?? '';
    _initialBody = e?.body ?? '';
    _initialDay = e?.day ?? widget.initialDay ?? today;
    _initialMood = e?.mood;
    _initialHabitId = e != null
        ? e.habitId
        : (widget.initialHabitId != null && widget.initialHabitId!.isNotEmpty
              ? widget.initialHabitId
              : null);
    _initialCategoryId = e != null
        ? e.categoryId
        : (_initialHabitId == null &&
                  widget.initialCategoryId != null &&
                  widget.initialCategoryId!.isNotEmpty
              ? widget.initialCategoryId
              : null);
    _initialPromptText = e?.promptText ?? '';
    _initialLegacyTags = e != null ? legacyTagsNotInBody(e) : const [];

    _titleController = TextEditingController(text: _initialTitle);
    _prevTitle = _initialTitle;
    _bodyController = JournalRichEditingController.fromMarkdown(_initialBody);
    _bodyFocus = FocusNode();

    _day = _initialDay;
    _initialJournalId = e?.journalId ?? widget.initialJournalId;
    _journalId = _initialJournalId;
    _mood = _initialMood;
    _habitId = _initialHabitId;
    _categoryId = _initialCategoryId;
    _promptText = _initialPromptText;
    _legacyTags = List<String>.from(_initialLegacyTags);
    _promptIndex = math.Random().nextInt(curatedJournalPrompts.length);
  }

  @override
  void dispose() {
    _panelAnim.removeStatusListener(_onPanelAnimStatus);
    _panelAnim.dispose();
    _titleController.dispose();
    _bodyController.dispose();
    _bodyFocus.dispose();
    super.dispose();
  }

  void _onPanelAnimStatus(AnimationStatus status) {
    if (status == AnimationStatus.dismissed &&
        _panel == _ComposerPanel.none &&
        mounted) {
      setState(() => _renderedPanel = _ComposerPanel.none);
    }
  }

  bool get _hasChanges {
    if (_titleController.text != _initialTitle) return true;
    if (_bodyController.toMarkdown() != _initialBody) return true;
    if (_day != _initialDay) return true;
    if (_journalId != _initialJournalId) return true;
    if (_mood != _initialMood) return true;
    if (_habitId != _initialHabitId) return true;
    if (_categoryId != _initialCategoryId) return true;
    if (_promptText != _initialPromptText) return true;
    if (_legacyTags.length != _initialLegacyTags.length) return true;
    for (var i = 0; i < _legacyTags.length; i++) {
      if (_legacyTags[i] != _initialLegacyTags[i]) return true;
    }
    return false;
  }

  void _setPanel(_ComposerPanel next) {
    if (next == _panel) return;
    final wasOpen = _panel != _ComposerPanel.none;
    final noMotion = hpNoMotion(context);
    setState(() {
      _panel = next;
      if (next != _ComposerPanel.none) {
        _renderedPanel = next;
      }
    });
    if (next == _ComposerPanel.none) {
      if (noMotion) {
        _panelAnim.value = 0.0;
        setState(() => _renderedPanel = _ComposerPanel.none);
      } else {
        _panelAnim.reverse();
      }
    } else if (!wasOpen) {
      if (noMotion) {
        _panelAnim.value = 1.0;
      } else {
        _panelAnim.forward(from: 0.0);
      }
    } else if (_panelAnim.value < 1.0) {
      if (noMotion) {
        _panelAnim.value = 1.0;
      } else {
        _panelAnim.forward();
      }
    }
  }

  void _togglePanel(_ComposerPanel target) {
    _setPanel(_panel == target ? _ComposerPanel.none : target);
  }

  List<String> _allPromptTexts(Repository repo) => [
    for (final p in repo.journalPrompts) p.text,
    for (final c in curatedJournalPrompts) c.text,
  ];

  void _shufflePrompt(List<String> prompts) {
    if (prompts.length <= 1) return;
    setState(() {
      _promptIndex = (_promptIndex + 1) % prompts.length;
    });
  }

  Future<void> _pickEarlierDate() async {
    final today = todayString();
    final initial = parseDay(_day);
    final last = parseDay(today);
    final picked = await showDatePicker(
      context: context,
      initialDate: initial.isAfter(last) ? last : initial,
      firstDate: DateTime(2020, 1, 1),
      lastDate: last,
    );
    if (picked == null || !mounted) return;
    setState(() {
      _day = dayString(picked);
    });
    _setPanel(_ComposerPanel.none);
  }

  void _insertHash() {
    final next = insertHashTag(_bodyController.value);
    setState(() {
      _bodyController.value = next;
    });
    _setPanel(_ComposerPanel.none);
    _bodyFocus.requestFocus();
  }

  Future<void> _save(Repository repo) async {
    if (_saving) return;
    final title = _titleController.text.trim();
    final body = _bodyController.toMarkdown().trim();
    if (body.isEmpty) {
      showHpToast(context, 'Write something first', isError: true);
      return;
    }
    if (body.runes.length > maxJournalBodyLength) {
      showHpToast(
        context,
        'Keep entries under ${groupDigits(maxJournalBodyLength)} characters '
        '(${groupDigits(body.runes.length)}/${groupDigits(maxJournalBodyLength)}).',
        isError: true,
      );
      return;
    }
    final mergedTags = mergeEntryTags(body, _legacyTags);
    final toastContext = widget.outerContext ?? context;
    final isEdit = widget.entry != null;

    setState(() => _saving = true);
    try {
      if (!isEdit) {
        repo.addJournalEntry(
          day: _day,
          title: title,
          body: body,
          journalId: _journalId,
          mood: _mood,
          tags: mergedTags,
          habitId: _habitId,
          categoryId: _categoryId,
          promptText: _promptText,
        );
      } else {
        repo.updateJournalEntry(
          widget.entry!,
          day: _day,
          title: title,
          body: body,
          journalId: _journalId,
          mood: _mood,
          clearMood: _mood == null,
          tags: mergedTags,
          habitId: _habitId,
          clearHabit: _habitId == null,
          categoryId: _categoryId,
          clearCategory: _categoryId == null,
          promptText: _promptText,
        );
      }
      if (mounted) Navigator.of(context).pop(true);
      if (toastContext.mounted) {
        showHpToast(toastContext, isEdit ? 'Entry updated' : 'Entry saved');
      }
    } on QuotaReached catch (e) {
      if (mounted) setState(() => _saving = false);
      if (mounted) showHpToast(context, e.message, isError: true);
    } on ArgumentError catch (e) {
      if (mounted) setState(() => _saving = false);
      if (mounted) showHpToast(context, '${e.message}', isError: true);
    }
  }

  Future<void> _openPromptsManager(Repository repo) async {
    await showHpBottomSheet<void>(
      context: context,
      tall: true,
      builder: (_) => _CustomPromptsSheet(repo: repo),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final repo = AppScope.stableOf(context).repository;
    final isEdit = widget.entry != null;
    final today = todayString();
    final yesterday = addDays(today, -1);
    final habits = repo.habits.where((h) => !h.archived).toList();
    final categories = repo.categories;
    final journals = repo.journals;
    final mainJournal = repo.mainJournal;
    if (!_seededJournal) {
      _seededJournal = true;
      if (_journalId == null && mainJournal != null) {
        _initialJournalId = mainJournal.id;
        _journalId = mainJournal.id;
      }
    }
    if (_journalId != null &&
        journals.isNotEmpty &&
        !journals.any((j) => j.id == _journalId)) {
      _journalId = mainJournal?.id ?? journals.first.id;
    }

    if (_habitId != null && !repo.habits.any((h) => h.id == _habitId)) {
      _habitId = null;
    }
    if (_categoryId != null &&
        !repo.categories.any((c) => c.id == _categoryId)) {
      _categoryId = null;
    }

    final activeJournal = journals.isEmpty
        ? null
        : journals.firstWhere(
            (j) => j.id == _journalId,
            orElse: () => mainJournal ?? journals.first,
          );
    final linkedHabit = _habitId != null
        ? habits.where((h) => h.id == _habitId).firstOrNull
        : null;
    final linkedCategory = _categoryId != null
        ? categories.where((c) => c.id == _categoryId).firstOrNull
        : null;

    final dateLabel = isEdit
        ? '${journalDayLabel(_day, today)} · ${formatSheetTime(widget.entry!.entryAt)}'
        : (_day == today
              ? '${journalDayLabel(_day, today)} · now'
              : journalDayLabel(_day, today));

    final hasExtrasAttached =
        _mood != null ||
        _habitId != null ||
        _categoryId != null ||
        _promptText.isNotEmpty;
    final moreActive =
        _panel == _ComposerPanel.more ||
        _panel == _ComposerPanel.mood ||
        _panel == _ComposerPanel.link ||
        _panel == _ComposerPanel.prompt;

    return PopScope(
      canPop: !_hasChanges && !_confirmDiscard,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        if (_confirmDiscard) {
          setState(() => _confirmDiscard = false);
          return;
        }
        setState(() => _confirmDiscard = true);
      },
      child: Stack(
        children: [
          Column(
            children: [
              // Header: Cancel · Journal pill · Add/Save
              Container(
                padding: const EdgeInsets.fromLTRB(12, 10, 14, 10),
                decoration: BoxDecoration(
                  border: Border(bottom: BorderSide(color: tokens.line)),
                ),
                child: LayoutBuilder(
                  builder: (context, constraints) {
                    final sideMax = math.max(68.0, constraints.maxWidth * 0.28);
                    return Row(
                      children: [
                        ConstrainedBox(
                          constraints: BoxConstraints(maxWidth: sideMax),
                          child: HpPress(
                            key: const ValueKey('hp-composer-cancel'),
                            pressedScale: 0.96,
                            minTap: 48,
                            semanticLabel: 'Cancel',
                            onTap: () {
                              if (_hasChanges) {
                                setState(() => _confirmDiscard = true);
                              } else {
                                Navigator.of(context).pop();
                              }
                            },
                            child: Container(
                              constraints: const BoxConstraints(minHeight: 44),
                              padding: const EdgeInsets.symmetric(
                                horizontal: 10,
                              ),
                              alignment: Alignment.center,
                              child: FittedBox(
                                fit: BoxFit.scaleDown,
                                child: Text(
                                  'Cancel',
                                  maxLines: 1,
                                  style: HpType.body(
                                    16,
                                    weight: FontWeight.w600,
                                    color: tokens.mute,
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                        Expanded(
                          child: Center(
                            child: activeJournal == null
                                ? const SizedBox.shrink()
                                : Padding(
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 4,
                                    ),
                                    child: HpPress(
                                      key: const ValueKey(
                                        'hp-composer-journal-pill',
                                      ),
                                      pressedScale: 0.95,
                                      minTap: 48,
                                      semanticLabel:
                                          'Journal: ${activeJournal.name}. Tap to switch',
                                      onTap: () =>
                                          _togglePanel(_ComposerPanel.journal),
                                      child: Container(
                                        constraints: const BoxConstraints(
                                          minHeight: 38,
                                        ),
                                        padding: const EdgeInsets.symmetric(
                                          horizontal: 12,
                                          vertical: 7,
                                        ),
                                        decoration: BoxDecoration(
                                          color: tokens.card,
                                          borderRadius: BorderRadius.circular(
                                            999,
                                          ),
                                          border: Border.all(
                                            color: tokens.hairBorder,
                                          ),
                                        ),
                                        child: Row(
                                          mainAxisSize: MainAxisSize.min,
                                          children: [
                                            Container(
                                              width: 9,
                                              height: 9,
                                              decoration: BoxDecoration(
                                                color: hpRoutineColor(
                                                  activeJournal.color,
                                                  tokens.isDark,
                                                ).color,
                                                shape: BoxShape.circle,
                                              ),
                                            ),
                                            const SizedBox(width: 7),
                                            Flexible(
                                              child: Text(
                                                activeJournal.name,
                                                maxLines: 1,
                                                overflow: TextOverflow.ellipsis,
                                                style: HpType.body(
                                                  15,
                                                  weight: FontWeight.w700,
                                                  color: tokens.ink,
                                                ),
                                              ),
                                            ),
                                            const SizedBox(width: 5),
                                            HpIcon(
                                              HpIconName.down,
                                              size: 16,
                                              color: tokens.ink,
                                            ),
                                          ],
                                        ),
                                      ),
                                    ),
                                  ),
                          ),
                        ),
                        ConstrainedBox(
                          constraints: BoxConstraints(maxWidth: sideMax),
                          child: HpPress(
                            key: const ValueKey('hp-composer-save'),
                            pressedScale: 0.92,
                            minTap: 48,
                            enabled: !_saving,
                            semanticLabel: isEdit ? 'Save' : 'Add',
                            onTap: _saving ? null : () => _save(repo),
                            child: Container(
                              constraints: const BoxConstraints(minHeight: 42),
                              padding: const EdgeInsets.symmetric(
                                horizontal: 18,
                              ),
                              decoration: BoxDecoration(
                                color: tokens.rev,
                                borderRadius: BorderRadius.circular(999),
                              ),
                              alignment: Alignment.center,
                              child: FittedBox(
                                fit: BoxFit.scaleDown,
                                child: Text(
                                  isEdit ? 'Save' : 'Add',
                                  maxLines: 1,
                                  style: HpType.body(
                                    16,
                                    weight: FontWeight.w700,
                                    color: tokens.revi,
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                      ],
                    );
                  },
                ),
              ),

              // Focus writing area
              Expanded(
                child: ListenableBuilder(
                  listenable: repo,
                  builder: (context, _) {
                    return ListView(
                      padding: const EdgeInsets.fromLTRB(20, 14, 20, 20),
                      children: [
                        if (isEdit && widget.entry!.sourceLabel.isNotEmpty) ...[
                          Row(
                            children: [
                              Container(
                                width: 7,
                                height: 7,
                                decoration: BoxDecoration(
                                  color: tokens.acc,
                                  shape: BoxShape.circle,
                                ),
                              ),
                              const SizedBox(width: 7),
                              Expanded(
                                child: Text(
                                  'Added via ${widget.entry!.sourceLabel}',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w600,
                                    color: tokens.mute,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 8),
                        ],

                        // Date row
                        Align(
                          alignment: Alignment.centerLeft,
                          child: HpPress(
                            key: const ValueKey('hp-journal-date-pick'),
                            pressedScale: 0.97,
                            minTap: 48,
                            semanticLabel: 'Entry date: $dateLabel',
                            onTap: () => _togglePanel(_ComposerPanel.date),
                            child: Padding(
                              padding: const EdgeInsets.symmetric(vertical: 4),
                              child: Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  HpIcon(
                                    HpIconName.clock,
                                    size: 17,
                                    color: tokens.mute,
                                  ),
                                  const SizedBox(width: 6),
                                  Flexible(
                                    child: Text(
                                      dateLabel,
                                      style: HpType.body(
                                        15,
                                        weight: FontWeight.w600,
                                        color: tokens.mute,
                                      ),
                                    ),
                                  ),
                                  const SizedBox(width: 4),
                                  HpIcon(
                                    HpIconName.down,
                                    size: 16,
                                    color: tokens.mute,
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),

                        const SizedBox(height: 6),

                        // Borderless Title field
                        TextField(
                          key: const ValueKey('hp-journal-title-field'),
                          controller: _titleController,
                          textCapitalization: TextCapitalization.sentences,
                          maxLines: 2,
                          minLines: 1,
                          style: HpType.display(
                            24,
                            weight: FontWeight.w600,
                            color: tokens.ink,
                            letterSpacing: -0.4,
                            height: 1.2,
                          ),
                          decoration: InputDecoration(
                            hintText: 'Title',
                            hintStyle: HpType.display(
                              24,
                              weight: FontWeight.w600,
                              color: tokens.placeholder,
                              letterSpacing: -0.4,
                              height: 1.2,
                            ),
                            border: InputBorder.none,
                            isDense: true,
                            contentPadding: const EdgeInsets.symmetric(
                              vertical: 4,
                            ),
                          ),
                          onChanged: (_) {
                            final current = _titleController.value;
                            final clamped = hpClampEditorValue(
                              current,
                              _prevTitle,
                              maxJournalTitleLength,
                              maxJournalTitleLength,
                            );
                            if (clamped != current) {
                              _titleController.value = clamped;
                            }
                            _prevTitle = clamped.text;
                            setState(() {});
                          },
                        ),

                        if (_promptText.isNotEmpty) ...[
                          const SizedBox(height: 8),
                          Container(
                            padding: const EdgeInsets.fromLTRB(12, 8, 8, 8),
                            decoration: BoxDecoration(
                              border: Border(
                                left: BorderSide(color: tokens.acc, width: 3),
                              ),
                            ),
                            child: Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Expanded(
                                  child: Text(
                                    _promptText,
                                    style: HpType.body(
                                      14.5,
                                      weight: FontWeight.w600,
                                      color: tokens.mute,
                                      height: 1.4,
                                    ),
                                  ),
                                ),
                                HpPress(
                                  key: const ValueKey(
                                    'hp-composer-prompt-dismiss',
                                  ),
                                  minTap: 48,
                                  semanticLabel: 'Remove prompt',
                                  onTap: () => setState(() => _promptText = ''),
                                  child: Padding(
                                    padding: const EdgeInsets.all(4),
                                    child: HpIcon(
                                      HpIconName.close,
                                      size: 16,
                                      color: tokens.mute,
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ],

                        const SizedBox(height: 6),

                        // Borderless Body field
                        TextField(
                          key: const ValueKey('hp-journal-body-field'),
                          controller: _bodyController,
                          focusNode: _bodyFocus,
                          minLines: 6,
                          maxLines: null,
                          textCapitalization: TextCapitalization.sentences,
                          style: HpType.body(
                            19,
                            weight: FontWeight.w400,
                            color: tokens.ink,
                            height: 1.5,
                          ),
                          decoration: InputDecoration(
                            hintText: "What's on your mind?  Type #tag to tag it, - for a list.",
                            hintStyle: HpType.body(
                              19,
                              weight: FontWeight.w400,
                              color: tokens.placeholder,
                              height: 1.5,
                            ),
                            border: InputBorder.none,
                            isDense: true,
                            contentPadding: const EdgeInsets.symmetric(
                              vertical: 4,
                            ),
                          ),
                          onChanged: (_) => setState(() {}),
                        ),

                        // Selected Mood, Link, and Legacy Tags
                        if (_mood != null ||
                            linkedHabit != null ||
                            linkedCategory != null ||
                            _legacyTags.isNotEmpty) ...[
                          const SizedBox(height: 14),
                          Wrap(
                            spacing: 8,
                            runSpacing: 8,
                            children: [
                              if (_mood != null)
                                _RemovableChip(
                                  label: hpMoodStyle(
                                    _mood!,
                                    isDark: tokens.isDark,
                                  ).label,
                                  bg: hpMoodStyle(
                                    _mood!,
                                    isDark: tokens.isDark,
                                  ).tint,
                                  fg: hpMoodStyle(
                                    _mood!,
                                    isDark: tokens.isDark,
                                  ).text,
                                  onRemove: () => setState(() => _mood = null),
                                ),
                              if (linkedHabit != null)
                                _RemovableChip(
                                  label: linkedHabit.name,
                                  dotColor: hpHabitColor(
                                    linkedHabit.color,
                                    tokens.isDark,
                                  ).color,
                                  bg: tokens.card,
                                  fg: tokens.ink,
                                  border: tokens.hairBorder,
                                  onRemove: () =>
                                      setState(() => _habitId = null),
                                ),
                              if (linkedCategory != null)
                                _RemovableChip(
                                  label: linkedCategory.name,
                                  dotColor: hpRoutineColor(
                                    linkedCategory.color,
                                    tokens.isDark,
                                  ).color,
                                  bg: tokens.card,
                                  fg: tokens.ink,
                                  border: tokens.hairBorder,
                                  onRemove: () =>
                                      setState(() => _categoryId = null),
                                ),
                              for (final tag in _legacyTags)
                                _RemovableChip(
                                  label: '#$tag',
                                  bg: tokens.card,
                                  fg: tokens.acct,
                                  border: tokens.hairBorder,
                                  onRemove: () =>
                                      setState(() => _legacyTags.remove(tag)),
                                ),
                            ],
                          ),
                        ],
                      ],
                    );
                  },
                ),
              ),

              // Hidden-to-reveal Picker Panel
              _ComposerPanelReveal(
                animation: _panelAnim,
                open: _panel != _ComposerPanel.none,
                child: _renderedPanel == _ComposerPanel.none
                    ? const SizedBox.shrink()
                    : AnimatedSwitcher(
                        duration: hpFadeDuration(
                          context,
                          const Duration(milliseconds: 180),
                        ),
                        switchInCurve: Curves.easeOutCubic,
                        switchOutCurve: Curves.easeInCubic,
                        child: KeyedSubtree(
                          key: ValueKey(_renderedPanel),
                          child: _buildPanel(
                            context: context,
                            panel: _renderedPanel,
                            tokens: tokens,
                            repo: repo,
                            today: today,
                            yesterday: yesterday,
                            habits: habits,
                            categories: categories,
                            journals: journals,
                          ),
                        ),
                      ),
              ),

              // Bottom Toolbar: Bold, Italic, Underline + three-dots (...)
              // Leaf Builder isolates viewInsets so keyboard animation never
              // rebuilds the composer sheet above.
              Builder(
                builder: (toolbarCtx) {
                  final keyboardUp =
                      MediaQuery.viewInsetsOf(toolbarCtx).bottom > 0;
                  final bottomSafe = MediaQuery.paddingOf(toolbarCtx).bottom;
                  return Container(
                    decoration: BoxDecoration(
                      border: Border(top: BorderSide(color: tokens.line)),
                    ),
                    padding: EdgeInsets.fromLTRB(
                      12,
                      6,
                      12,
                      keyboardUp ? 6 : (6 + bottomSafe),
                    ),
                    child: ListenableBuilder(
                      listenable: _bodyController,
                      builder: (context, _) => Row(
                        children: [
                          _FormatToolButton(
                            key: const ValueKey('hp-composer-tool-bold'),
                            icon: HpIconName.bold,
                            semanticLabel: 'Bold',
                            active: _bodyController.isBoldActive,
                            onTap: () {
                              _bodyController.toggleBold();
                              _bodyFocus.requestFocus();
                            },
                          ),
                          const SizedBox(width: 4),
                          _FormatToolButton(
                            key: const ValueKey('hp-composer-tool-italic'),
                            icon: HpIconName.italic,
                            semanticLabel: 'Italic',
                            active: _bodyController.isItalicActive,
                            onTap: () {
                              _bodyController.toggleItalic();
                              _bodyFocus.requestFocus();
                            },
                          ),
                          const SizedBox(width: 4),
                          _FormatToolButton(
                            key: const ValueKey('hp-composer-tool-underline'),
                            icon: HpIconName.underline,
                            semanticLabel: 'Underline',
                            active: _bodyController.isUnderlineActive,
                            onTap: () {
                              _bodyController.toggleUnderline();
                              _bodyFocus.requestFocus();
                            },
                          ),
                          const Spacer(),
                          _FormatToolButton(
                            key: const ValueKey('hp-composer-tool-more'),
                            icon: HpIconName.moreHorizontal,
                            semanticLabel:
                                'More options: mood, link, prompt, tag',
                            active: moreActive,
                            showDot: hasExtrasAttached && !moreActive,
                            onTap: () => _togglePanel(_ComposerPanel.more),
                          ),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ],
          ),

          if (_confirmDiscard)
            HpDiscardOverlay(
              kind: 'journal entry',
              onKeep: () => setState(() => _confirmDiscard = false),
              onDiscard: () => Navigator.of(context).pop(),
            ),
        ],
      ),
    );
  }

  Widget _buildPanel({
    required BuildContext context,
    required _ComposerPanel panel,
    required HpTokens tokens,
    required Repository repo,
    required String today,
    required String yesterday,
    required List<Habit> habits,
    required List<HabitCategory> categories,
    required List<Journal> journals,
  }) {
    final prompts = _allPromptTexts(repo);
    return ConstrainedBox(
      constraints: const BoxConstraints(maxHeight: 250),
      child: Container(
        width: double.infinity,
        decoration: BoxDecoration(
          color: tokens.card,
          border: Border(top: BorderSide(color: tokens.line)),
        ),
        child: switch (panel) {
          _ComposerPanel.none => const SizedBox.shrink(),
          _ComposerPanel.more => Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
            child: Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                _MoreActionChip(
                  key: const ValueKey('hp-composer-tool-mood'),
                  icon: HpIconName.smile,
                  label: 'Mood',
                  active: _mood != null,
                  onTap: () => _setPanel(_ComposerPanel.mood),
                ),
                _MoreActionChip(
                  key: const ValueKey('hp-composer-tool-link'),
                  icon: HpIconName.link,
                  label: 'Link',
                  active: _habitId != null || _categoryId != null,
                  onTap: () => _setPanel(_ComposerPanel.link),
                ),
                _MoreActionChip(
                  key: const ValueKey('hp-composer-tool-prompt'),
                  icon: HpIconName.lightbulb,
                  label: 'Prompt',
                  active: _promptText.isNotEmpty,
                  onTap: () => _setPanel(_ComposerPanel.prompt),
                ),
                _MoreActionChip(
                  key: const ValueKey('hp-composer-tool-hash'),
                  icon: HpIconName.hash,
                  label: 'Tag',
                  semanticLabel: 'Insert hashtag',
                  active: false,
                  onTap: _insertHash,
                ),
              ],
            ),
          ),
          _ComposerPanel.mood => SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
            child: Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final m in JournalMood.values)
                  _MoodChip(
                    mood: m,
                    selected: _mood == m,
                    onTap: () {
                      setState(() => _mood = _mood == m ? null : m);
                      _setPanel(_ComposerPanel.none);
                    },
                  ),
                if (_mood != null)
                  _PanelPill(
                    label: 'Clear',
                    selected: false,
                    onTap: () {
                      setState(() => _mood = null);
                      _setPanel(_ComposerPanel.none);
                    },
                  ),
              ],
            ),
          ),
          _ComposerPanel.link => SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
            child: Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                _PanelPill(
                  label: 'None',
                  selected: _habitId == null && _categoryId == null,
                  onTap: () {
                    setState(() {
                      _habitId = null;
                      _categoryId = null;
                    });
                    _setPanel(_ComposerPanel.none);
                  },
                ),
                for (final h in habits)
                  _PanelPill(
                    label: h.name,
                    dotColor: hpHabitColor(h.color, tokens.isDark).color,
                    selected: _habitId == h.id,
                    onTap: () {
                      setState(() {
                        _habitId = _habitId == h.id ? null : h.id;
                        _categoryId = null;
                      });
                      _setPanel(_ComposerPanel.none);
                    },
                  ),
                for (final c in categories)
                  _PanelPill(
                    label: c.name,
                    dotColor: hpRoutineColor(c.color, tokens.isDark).color,
                    selected: _categoryId == c.id,
                    onTap: () {
                      setState(() {
                        _categoryId = _categoryId == c.id ? null : c.id;
                        _habitId = null;
                      });
                      _setPanel(_ComposerPanel.none);
                    },
                  ),
              ],
            ),
          ),
          _ComposerPanel.journal => SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
            child: Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final j in journals)
                  _PanelPill(
                    key: ValueKey('hp-composer-journal-${j.id}'),
                    label: j.name,
                    dotColor: hpRoutineColor(j.color, tokens.isDark).color,
                    selected: _journalId == j.id,
                    showCheck: _journalId == j.id,
                    onTap: () {
                      setState(() => _journalId = j.id);
                      _setPanel(_ComposerPanel.none);
                    },
                  ),
              ],
            ),
          ),
          _ComposerPanel.date => SingleChildScrollView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
            child: Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                _PanelPill(
                  key: const ValueKey('hp-composer-date-today'),
                  label: 'Today',
                  selected: _day == today,
                  onTap: () {
                    setState(() => _day = today);
                    _setPanel(_ComposerPanel.none);
                  },
                ),
                _PanelPill(
                  key: const ValueKey('hp-composer-date-yesterday'),
                  label: 'Yesterday',
                  selected: _day == yesterday,
                  onTap: () {
                    setState(() => _day = yesterday);
                    _setPanel(_ComposerPanel.none);
                  },
                ),
                _PanelPill(
                  key: const ValueKey('hp-composer-date-earlier'),
                  label: 'Pick date…',
                  selected: _day != today && _day != yesterday,
                  onTap: _pickEarlierDate,
                ),
              ],
            ),
          ),
          _ComposerPanel.prompt => Column(
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 12, 6),
                child: Row(
                  children: [
                    HpPress(
                      key: const ValueKey('hp-journal-shuffle-prompt'),
                      minTap: 48,
                      semanticLabel: 'Shuffle prompt',
                      onTap: () => _shufflePrompt(prompts),
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 12,
                          vertical: 7,
                        ),
                        decoration: BoxDecoration(
                          color: tokens.raise,
                          borderRadius: BorderRadius.circular(999),
                          border: Border.all(color: tokens.raiseBorder),
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            HpIcon(
                              HpIconName.shuffle,
                              size: 15,
                              color: tokens.on2,
                            ),
                            const SizedBox(width: 6),
                            Text(
                              'Shuffle',
                              style: HpType.body(
                                14,
                                weight: FontWeight.w600,
                                color: tokens.on2,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    HpPress(
                      key: const ValueKey('hp-journal-my-prompts'),
                      minTap: 48,
                      semanticLabel: 'My prompts',
                      onTap: () => _openPromptsManager(repo),
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 12,
                          vertical: 7,
                        ),
                        decoration: BoxDecoration(
                          color: tokens.srf,
                          borderRadius: BorderRadius.circular(999),
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Text(
                          'My prompts',
                          style: HpType.body(
                            14,
                            weight: FontWeight.w600,
                            color: tokens.mute,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              Expanded(
                child: ListView.separated(
                  padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
                  itemCount: prompts.length,
                  separatorBuilder: (_, _) =>
                      Divider(height: 1, color: tokens.line),
                  itemBuilder: (_, i) {
                    final idx = (_promptIndex + i) % prompts.length;
                    final text = prompts[idx];
                    final chosen = _promptText == text;
                    return HpPress(
                      minTap: 44,
                      semanticLabel: text,
                      onTap: () {
                        setState(() => _promptText = chosen ? '' : text);
                        _setPanel(_ComposerPanel.none);
                      },
                      child: Padding(
                        padding: const EdgeInsets.symmetric(vertical: 10),
                        child: Row(
                          children: [
                            Expanded(
                              child: Text(
                                text,
                                style: HpType.body(
                                  14.5,
                                  weight: chosen
                                      ? FontWeight.w700
                                      : FontWeight.w500,
                                  color: chosen ? tokens.acct : tokens.ink,
                                ),
                              ),
                            ),
                            if (chosen) ...[
                              const SizedBox(width: 8),
                              HpIcon(
                                HpIconName.check,
                                size: 16,
                                color: tokens.acct,
                              ),
                            ],
                          ],
                        ),
                      ),
                    );
                  },
                ),
              ),
            ],
          ),
        },
      ),
    );
  }
}

/// Smooth hidden-to-reveal curtain animation for composer picker panels:
/// renders the panel at its natural size and unveils it with a GPU-lightweight
/// clip, opacity fade, and subtle upward glide (no cheap small-to-large grow).
class _ComposerPanelReveal extends StatelessWidget {
  const _ComposerPanelReveal({
    required this.animation,
    required this.open,
    required this.child,
  });

  final Animation<double> animation;
  final bool open;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final noMotion = hpNoMotion(context);
    return AnimatedBuilder(
      animation: animation,
      child: RepaintBoundary(child: child),
      builder: (context, inner) {
        final raw = noMotion ? (open ? 1.0 : 0.0) : animation.value;
        if (raw <= 0.001 && !open) return const SizedBox.shrink();
        if (raw >= 0.999 && open) return child;
        final t = Curves.easeOutCubic.transform(raw.clamp(0.0, 1.0));
        final fade = Curves.easeOut.transform((raw * 1.25).clamp(0.0, 1.0));
        return ClipRect(
          child: Align(
            alignment: Alignment.topCenter,
            heightFactor: t,
            child: FadeTransition(
              opacity: AlwaysStoppedAnimation<double>(fade),
              child: Transform.translate(
                offset: Offset(0, 10.0 * (1.0 - t)),
                child: inner,
              ),
            ),
          ),
        );
      },
    );
  }
}

class _FormatToolButton extends StatelessWidget {
  const _FormatToolButton({
    super.key,
    required this.icon,
    required this.semanticLabel,
    required this.active,
    required this.onTap,
    this.showDot = false,
  });

  final HpIconName icon;
  final String semanticLabel;
  final bool active;
  final VoidCallback onTap;
  final bool showDot;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fg = active ? tokens.acct : tokens.on2;
    return HpPress(
      pressedScale: 0.92,
      minTap: 44,
      semanticLabel: semanticLabel,
      selected: active,
      onTap: onTap,
      child: AnimatedContainer(
        duration: hpFadeDuration(context, const Duration(milliseconds: 160)),
        width: 40,
        height: 36,
        decoration: BoxDecoration(
          color: active
              ? tokens.acc.withValues(alpha: tokens.isDark ? 0.22 : 0.14)
              : Colors.transparent,
          borderRadius: BorderRadius.circular(10),
        ),
        alignment: Alignment.center,
        child: Stack(
          clipBehavior: Clip.none,
          alignment: Alignment.center,
          children: [
            HpIcon(icon, size: 19, strokeWidth: 2.0, color: fg),
            if (showDot)
              Positioned(
                top: -2,
                right: -4,
                child: Container(
                  width: 6,
                  height: 6,
                  decoration: BoxDecoration(
                    color: tokens.acc,
                    shape: BoxShape.circle,
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _MoreActionChip extends StatelessWidget {
  const _MoreActionChip({
    super.key,
    required this.icon,
    required this.label,
    required this.active,
    required this.onTap,
    this.semanticLabel,
  });

  final HpIconName icon;
  final String label;
  final bool active;
  final VoidCallback onTap;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fg = active ? tokens.acct : tokens.ink;
    return HpPress(
      pressedScale: 0.94,
      minTap: 48,
      semanticLabel: semanticLabel ?? label,
      selected: active,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 38),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
          color: active
              ? tokens.acc.withValues(alpha: tokens.isDark ? 0.20 : 0.12)
              : tokens.srf,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: active
                ? tokens.acc.withValues(alpha: 0.45)
                : tokens.hairBorder,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            HpIcon(icon, size: 17, color: fg),
            const SizedBox(width: 7),
            Text(
              label,
              style: HpType.body(14, weight: FontWeight.w600, color: fg),
            ),
          ],
        ),
      ),
    );
  }
}

class _RemovableChip extends StatelessWidget {
  const _RemovableChip({
    required this.label,
    required this.bg,
    required this.fg,
    required this.onRemove,
    this.dotColor,
    this.border,
  });

  final String label;
  final Color bg;
  final Color fg;
  final VoidCallback onRemove;
  final Color? dotColor;
  final Color? border;

  @override
  Widget build(BuildContext context) {
    return HpPress(
      minTap: 48,
      semanticLabel: 'Remove $label',
      onTap: onRemove,
      child: Container(
        constraints: const BoxConstraints(minHeight: 34),
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(999),
          border: border != null ? Border.all(color: border!) : null,
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (dotColor != null) ...[
              Container(
                width: 8,
                height: 8,
                decoration: BoxDecoration(
                  color: dotColor,
                  shape: BoxShape.circle,
                ),
              ),
              const SizedBox(width: 6),
            ],
            Flexible(
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(14, weight: FontWeight.w600, color: fg),
              ),
            ),
            const SizedBox(width: 6),
            HpIcon(HpIconName.close, size: 14, color: fg),
          ],
        ),
      ),
    );
  }
}

class _MoodChip extends StatelessWidget {
  const _MoodChip({
    required this.mood,
    required this.selected,
    required this.onTap,
  });

  final JournalMood mood;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final style = hpMoodStyle(mood, isDark: tokens.isDark);
    return HpPress(
      key: ValueKey('hp-mood-pick-${mood.name}'),
      minTap: 48,
      selected: selected,
      semanticLabel: 'Mood ${style.label}',
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 38),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
          color: selected ? style.tint : tokens.srf,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: selected ? style.text : tokens.hairBorder,
            width: selected ? 1.5 : 1,
          ),
        ),
        child: Text(
          style.label,
          style: HpType.body(
            14,
            weight: FontWeight.w700,
            color: selected ? style.text : tokens.ink,
          ),
        ),
      ),
    );
  }
}

class _PanelPill extends StatelessWidget {
  const _PanelPill({
    super.key,
    required this.label,
    required this.selected,
    required this.onTap,
    this.dotColor,
    this.showCheck = false,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;
  final Color? dotColor;
  final bool showCheck;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      minTap: 48,
      selected: selected,
      semanticLabel: label,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 38),
        padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 8),
        decoration: BoxDecoration(
          color: selected ? tokens.rev : tokens.srf,
          borderRadius: BorderRadius.circular(999),
          border: selected ? null : Border.all(color: tokens.hairBorder),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (dotColor != null) ...[
              Container(
                width: 8,
                height: 8,
                decoration: BoxDecoration(
                  color: dotColor,
                  shape: BoxShape.circle,
                ),
              ),
              const SizedBox(width: 7),
            ],
            Flexible(
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: selected ? tokens.revi : tokens.ink,
                ),
              ),
            ),
            if (showCheck) ...[
              const SizedBox(width: 6),
              HpIcon(HpIconName.check, size: 14, color: tokens.revi),
            ],
          ],
        ),
      ),
    );
  }
}

class _CustomPromptsSheet extends StatefulWidget {
  const _CustomPromptsSheet({required this.repo});

  final Repository repo;

  @override
  State<_CustomPromptsSheet> createState() => _CustomPromptsSheetState();
}

class _CustomPromptsSheetState extends State<_CustomPromptsSheet> {
  final _controller = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _add() {
    final text = _controller.text.trim();
    if (text.isEmpty) return;
    try {
      widget.repo.addJournalPrompt(text);
      _controller.clear();
      setState(() => _error = null);
    } on QuotaReached catch (e) {
      setState(() => _error = e.message);
    } on ArgumentError catch (e) {
      setState(() => _error = '${e.message}');
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return ListenableBuilder(
      listenable: widget.repo,
      builder: (context, _) {
        final prompts = widget.repo.journalPrompts;
        return Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(18, 10, 18, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      'My prompts',
                      style: HpType.display(
                        22,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                      ),
                    ),
                  ),
                  HpPillButton(
                    label: 'Done',
                    variant: HpPillVariant.reversed,
                    onTap: () => Navigator.of(context).pop(),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 18),
              child: Row(
                children: [
                  Expanded(
                    child: TextField(
                      key: const ValueKey('hp-custom-prompt-field'),
                      controller: _controller,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w500,
                        color: tokens.ink,
                      ),
                      decoration: InputDecoration(
                        hintText: 'Add a custom reflection prompt…',
                        hintStyle: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.placeholder,
                        ),
                        filled: true,
                        fillColor: tokens.card,
                        contentPadding: const EdgeInsets.symmetric(
                          horizontal: 14,
                          vertical: 12,
                        ),
                        border: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(16),
                          borderSide: BorderSide.none,
                        ),
                      ),
                      onSubmitted: (_) => _add(),
                    ),
                  ),
                  const SizedBox(width: 8),
                  HpPillButton(
                    key: const ValueKey('hp-custom-prompt-add'),
                    label: 'Add',
                    variant: HpPillVariant.reversed,
                    onTap: _add,
                  ),
                ],
              ),
            ),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.fromLTRB(18, 8, 18, 0),
                child: Text(
                  _error!,
                  style: HpType.body(
                    14,
                    weight: FontWeight.w600,
                    color: tokens.del,
                  ),
                ),
              ),
            const SizedBox(height: 12),
            Expanded(
              child: prompts.isEmpty
                  ? Center(
                      child: Padding(
                        padding: const EdgeInsets.all(24),
                        child: Text(
                          'No custom prompts yet. Add one above to include it when shuffling.',
                          textAlign: TextAlign.center,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ),
                    )
                  : ListView.separated(
                      padding: const EdgeInsets.fromLTRB(18, 0, 18, 24),
                      itemCount: prompts.length,
                      separatorBuilder: (_, _) => const SizedBox(height: 8),
                      itemBuilder: (context, i) {
                        final p = prompts[i];
                        return Container(
                          padding: const EdgeInsets.fromLTRB(14, 10, 8, 10),
                          decoration: BoxDecoration(
                            color: tokens.card,
                            borderRadius: BorderRadius.circular(18),
                            border: Border.all(color: tokens.hairBorder),
                          ),
                          child: Row(
                            children: [
                              Expanded(
                                child: Text(
                                  p.text,
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w600,
                                    color: tokens.ink,
                                  ),
                                ),
                              ),
                              HpPress(
                                minTap: 48,
                                semanticLabel: 'Delete prompt',
                                onTap: () => widget.repo.deleteJournalPrompt(p),
                                child: Padding(
                                  padding: const EdgeInsets.all(8),
                                  child: HpIcon(
                                    HpIconName.trash,
                                    size: 18,
                                    color: tokens.del,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        );
                      },
                    ),
            ),
          ],
        );
      },
    );
  }
}
