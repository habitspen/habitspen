import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart' show ValueListenable;
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/scheduler.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import 'habit_detail_screen.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_skeleton.dart';
import 'hp_theme.dart';
import 'journal_composer_sheet.dart';
import 'journal_editor_sheet.dart';
import 'journal_markdown.dart';
import 'journal_mood.dart';

/// Formats a `YYYY-MM-DD` day as `"Today, 8 Dec"`, `"Yesterday, 7 Dec"`, or
/// `"Sunday, 6 Dec"` (with year appended when it differs from [today]).
String journalDayLabel(String day, String today) {
  final d = parseDay(day);
  final t = parseDay(today);
  final month = monthShort[d.month - 1];
  final yearSuffix = d.year == t.year ? '' : ' ${d.year}';
  final datePart = '${d.day} $month$yearSuffix';
  if (day == today) return 'Today, $datePart';
  if (day == addDays(today, -1)) return 'Yesterday, $datePart';
  return '${hpDayFull[d.weekday - 1]}, $datePart';
}

/// Unpadded-hour quiet list time (`"9:54"`, `"13:20"`).
String formatQuietTime(int ms) {
  final dt = DateTime.fromMillisecondsSinceEpoch(ms);
  final mm = dt.minute.toString().padLeft(2, '0');
  return '${dt.hour}:$mm';
}

/// Zero-padded time for the Entry sheet & Focus writer (`"09:54"`, `"13:20"`).
String formatSheetTime(int ms) {
  final dt = DateTime.fromMillisecondsSinceEpoch(ms);
  final hh = dt.hour.toString().padLeft(2, '0');
  final mm = dt.minute.toString().padLeft(2, '0');
  return '$hh:$mm';
}

class JournalScreen extends StatefulWidget {
  const JournalScreen({super.key});

  /// Counts filter/group recomputations (tests verify jumping & scrolling
  /// never re-filter or re-group unchanged entries).
  @visibleForTesting
  static int debugFilterComputes = 0;

  @override
  State<JournalScreen> createState() => _JournalScreenState();
}

typedef _JournalCacheKey = (
  int revision,
  String? selectedJournalId,
  String query,
  JournalMood? moodFilter,
  String? tagFilter,
  String? habitFilter,
  String? categoryFilter,
  String? dayFilter,
  int pendingDeleteCount,
  int pendingDeleteVersion,
);

class _JournalDerived {
  const _JournalDerived({
    required this.journals,
    required this.journalsById,
    required this.mainJournal,
    required this.selectedJournal,
    required this.visibleEntries,
    required this.habitsById,
    required this.categoriesById,
    required this.sortedTags,
    required this.filtered,
    required this.days,
    required this.grouped,
    required this.totalAppEntries,
  });

  final List<Journal> journals;
  final Map<String, Journal> journalsById;
  final Journal? mainJournal;
  final Journal? selectedJournal;
  final List<JournalEntry> visibleEntries;
  final Map<String, Habit> habitsById;
  final Map<String, HabitCategory> categoriesById;
  final List<String> sortedTags;
  final List<JournalEntry> filtered;
  final List<String> days;
  final Map<String, List<JournalEntry>> grouped;
  final int totalAppEntries;
}

class _JournalScreenState extends State<JournalScreen>
    with TickerProviderStateMixin {
  final _searchController = TextEditingController();
  final _searchFocus = FocusNode();
  final _searchToggleKey = GlobalKey();
  final _scrollController = ScrollController();
  final ValueNotifier<bool> _scrolled = ValueNotifier<bool>(false);
  final ValueNotifier<({bool visible, bool goUp})> _scrollNav = ValueNotifier((
    visible: false,
    goUp: false,
  ));
  late final AnimationController _listFade = AnimationController(
    vsync: this,
    value: 1.0,
  );
  late final AnimationController _searchAnim = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 240),
    reverseDuration: const Duration(milliseconds: 180),
    value: 0.0,
  );
  bool _hasEnoughEntries = false;
  double _tenEntriesThreshold = 0.0;
  final Map<int, double> _measuredDayHeights = {};
  bool _metricsSyncQueued = false;
  double? _lastPixels;
  double _dirDelta = 0.0;
  bool _programmaticJump = false;
  final ValueNotifier<bool> _settlingJump = ValueNotifier<bool>(false);
  int? _jumpPreserveFrom;
  int? _jumpPreserveTo;
  double _settleDy = 0.0;
  int _jumpSeq = 0;
  bool _searchOpen = false;
  bool _loadedLastJournal = false;
  bool _wasTabActive = true;
  String? _selectedJournalId;
  String _query = '';
  JournalMood? _moodFilter;
  String? _tagFilter;
  String? _habitFilter;
  String? _categoryFilter;
  String? _dayFilter;

  final Map<String, JournalEntry> _pendingDeletes = {};
  int _pendingDeletesVersion = 0;
  _JournalCacheKey? _cacheKey;
  _JournalDerived? _cache;
  Repository? _repo;

  @override
  void initState() {
    super.initState();
    _scrollController.addListener(_syncScrollState);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final repo = AppScope.maybeOf(context)?.repository;
    _repo = repo;
    if (repo != null && !_loadedLastJournal) {
      _loadedLastJournal = true;
      final saved = repo.db.meta(AppController.lastJournalMetaKey);
      if (saved != null && saved.isNotEmpty) {
        _selectedJournalId = saved;
      }
    }
    final active = HpTabActive.of(context);
    if (_wasTabActive && !active) {
      _searchFocus.unfocus();
      if (_searchOpen && _query.trim().isEmpty) {
        _setSearchOpen(false, animate: false);
      }
    }
    _wasTabActive = active;
  }

  @override
  void dispose() {
    if (_pendingDeletes.isNotEmpty && _repo != null) {
      for (final entry in _pendingDeletes.values) {
        _repo!.deleteJournalEntry(entry);
      }
      _pendingDeletes.clear();
    }
    _scrollController.removeListener(_syncScrollState);
    _scrollController.dispose();
    _listFade.dispose();
    _searchAnim.dispose();
    _settlingJump.dispose();
    _scrolled.dispose();
    _scrollNav.dispose();
    _searchController.dispose();
    _searchFocus.dispose();
    super.dispose();
  }

  void _selectJournal(Repository repo, String? id) {
    setState(() => _selectedJournalId = id);
    repo.db.setMeta(AppController.lastJournalMetaKey, id);
  }

  void _syncScrollState() {
    if (!mounted || !_scrollController.hasClients) return;
    final pos = _scrollController.position;
    if (!pos.hasContentDimensions) return;
    final pixels = pos.pixels;
    final max = pos.maxScrollExtent;
    final nextScrolled = pixels > 2.0;
    if (nextScrolled != _scrolled.value) {
      _scrolled.value = nextScrolled;
    }
    final scrollable = max > 24.0;
    final scrolledPastTen =
        _tenEntriesThreshold > 0.0 && pixels >= _tenEntriesThreshold;
    final visible = _hasEnoughEntries && scrollable && scrolledPastTen;
    var goUp = _scrollNav.value.goUp;
    if (pixels <= 8.0) {
      goUp = false;
      _dirDelta = 0.0;
    } else if (pixels >= max - 8.0) {
      goUp = true;
      _dirDelta = 0.0;
    } else if (!_programmaticJump && _lastPixels != null) {
      final delta = pixels - _lastPixels!;
      if (delta != 0) {
        if ((_dirDelta > 0 && delta < 0) || (_dirDelta < 0 && delta > 0)) {
          _dirDelta = 0.0;
        }
        _dirDelta += delta;
        if (_dirDelta >= 6.0) {
          goUp = false;
          _dirDelta = 0.0;
        } else if (_dirDelta <= -6.0) {
          goUp = true;
          _dirDelta = 0.0;
        }
      }
    }
    _lastPixels = pixels;
    final nextNav = (visible: visible, goUp: goUp);
    if (nextNav != _scrollNav.value) {
      _scrollNav.value = nextNav;
    }
  }

  void _queueScrollStateSync() {
    if (_metricsSyncQueued) return;
    _metricsSyncQueued = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _metricsSyncQueued = false;
      _syncScrollState();
    });
  }

  static double _estimateDayHeight(List<JournalEntry> entries, bool hasTopGap) {
    var h = (hasTopGap ? HpSpace.xl : 0.0) + 38.0;
    for (final e in entries) {
      final lines = (e.body.length / 44).ceil().clamp(1, 10);
      h += 76.0 + lines * 21.0 + (e.title.trim().isNotEmpty ? 26.0 : 0.0);
    }
    return h;
  }

  /// Cumulative scroll offset past the first 10 visible journal entries.
  double _computeTenEntriesThreshold(
    List<String> days,
    Map<String, List<JournalEntry>> grouped,
  ) {
    const targetEntries = 10;
    var count = 0;
    var height = 0.0;
    for (var i = 0; i < days.length && count < targetEntries; i++) {
      final dayEntries = grouped[days[i]]!;
      final dayH =
          _measuredDayHeights[i] ?? _estimateDayHeight(dayEntries, i > 0);
      if (count + dayEntries.length <= targetEntries) {
        height += dayH;
        count += dayEntries.length;
      } else {
        final needed = targetEntries - count;
        height += dayH * (needed / dayEntries.length);
        count = targetEntries;
      }
    }
    return height;
  }

  Future<void> _settleToTopSilently(int seq) async {
    var stableFrames = 0;
    for (var pass = 0; pass < 12; pass++) {
      if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) return;
      final pos = _scrollController.position;
      if (!pos.hasContentDimensions) return;
      if (pos.pixels <= 0.5) {
        stableFrames++;
        if (stableFrames >= 2) break;
      } else {
        stableFrames = 0;
        _scrollController.jumpTo(0.0);
      }
      await SchedulerBinding.instance.endOfFrame;
    }
  }

  Future<void> _settleToBottomSilently(int seq) async {
    var stableFrames = 0;
    double? prevMax;
    // Variable-height ListView.builder updates maxScrollExtent as each jump
    // materializes entries further down. Converge until both pixels and
    // maxScrollExtent stabilize within 1 px for two consecutive frames.
    for (var pass = 0; pass < 24; pass++) {
      if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) return;
      final pos = _scrollController.position;
      if (!pos.hasContentDimensions) return;
      final max = pos.maxScrollExtent;
      final atBottom = (max - pos.pixels).abs() <= 1.0;
      final maxStable = prevMax != null && (max - prevMax).abs() <= 1.0;
      if (atBottom && maxStable) {
        stableFrames++;
        if (stableFrames >= 2) break;
      } else {
        stableFrames = 0;
        if (!atBottom) {
          _scrollController.jumpTo(max);
        }
      }
      prevMax = max;
      await SchedulerBinding.instance.endOfFrame;
    }
  }

  Future<void> _jumpToEdge({required bool toTop}) async {
    if (!_scrollController.hasClients) return;
    final pos = _scrollController.position;
    if (!pos.hasContentDimensions) return;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    final seq = ++_jumpSeq;
    _programmaticJump = true;
    _dirDelta = 0.0;

    try {
      final dayCount = _cache?.days.length ?? 0;
      if (hpNoMotion(context)) {
        if (toTop) {
          _jumpPreserveFrom = 0;
          _jumpPreserveTo = 7;
          _settlingJump.value = true;
          await _settleToTopSilently(seq);
          _jumpPreserveFrom = null;
          _jumpPreserveTo = null;
          _settlingJump.value = false;
        } else {
          _jumpPreserveFrom = math.max(0, dayCount - 8);
          _jumpPreserveTo = math.max(0, dayCount - 1);
          _settlingJump.value = true;
          await _settleToBottomSilently(seq);
          _jumpPreserveFrom = null;
          _jumpPreserveTo = null;
          _settlingJump.value = false;
        }
        return;
      }

      final viewport = math.max(1.0, pos.viewportDimension);
      final distance = toTop
          ? pos.pixels
          : (pos.maxScrollExtent - pos.pixels).abs();

      if (distance <= viewport * 1.8) {
        await _scrollController.animateTo(
          toTop ? 0.0 : pos.maxScrollExtent,
          duration: const Duration(milliseconds: 300),
          curve: Curves.easeOutCubic,
        );
        if (!toTop &&
            mounted &&
            _scrollController.hasClients &&
            seq == _jumpSeq) {
          final after = _scrollController.position;
          if ((after.maxScrollExtent - after.pixels).abs() > 1.0) {
            await _scrollController.animateTo(
              after.maxScrollExtent,
              duration: const Duration(milliseconds: 100),
              curve: Curves.easeOut,
            );
          }
        }
        return;
      }

      // Long jump: fade the cached list layer out on GPU, converge silently
      // using cheap height spacers for intermediate days outside the visible
      // destination window so RenderSliverList never lays out hundreds of
      // markdown cards in one frame, then fade in with a gentle GPU glide.
      _settleDy = 0.0;
      _listFade.duration = const Duration(milliseconds: 110);
      await _listFade.animateTo(0.0, curve: Curves.easeIn);
      if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) return;

      if (toTop) {
        _jumpPreserveFrom = 0;
        _jumpPreserveTo = 7;
        _settlingJump.value = true;
        await _settleToTopSilently(seq);
        _jumpPreserveFrom = null;
        _jumpPreserveTo = null;
        _settlingJump.value = false;
        if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) {
          return;
        }
        await SchedulerBinding.instance.endOfFrame;
        if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) {
          return;
        }
        final settledTop = _scrollController.position;
        if (settledTop.hasContentDimensions && settledTop.pixels > 0.5) {
          _scrollController.jumpTo(0.0);
          await SchedulerBinding.instance.endOfFrame;
        }
        if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) {
          return;
        }
        _settleDy = -16.0;
        _listFade.duration = const Duration(milliseconds: 220);
        await _listFade.animateTo(1.0, curve: Curves.easeOutCubic);
        return;
      }

      _jumpPreserveFrom = math.max(0, dayCount - 8);
      _jumpPreserveTo = math.max(0, dayCount - 1);
      _settlingJump.value = true;
      await _settleToBottomSilently(seq);
      _jumpPreserveFrom = null;
      _jumpPreserveTo = null;
      _settlingJump.value = false;
      if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) return;

      // Give hydrated day headers one frame to paint and absorb any sub-pixel
      // extent adjustment while the list is still hidden.
      await SchedulerBinding.instance.endOfFrame;
      if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) return;
      final settledPos = _scrollController.position;
      if (settledPos.hasContentDimensions &&
          (settledPos.maxScrollExtent - settledPos.pixels).abs() > 1.0) {
        _scrollController.jumpTo(settledPos.maxScrollExtent);
        await SchedulerBinding.instance.endOfFrame;
      }
      if (!mounted || !_scrollController.hasClients || seq != _jumpSeq) return;

      _settleDy = 16.0;
      _listFade.duration = const Duration(milliseconds: 220);
      await _listFade.animateTo(1.0, curve: Curves.easeOutCubic);
    } finally {
      _jumpPreserveFrom = null;
      _jumpPreserveTo = null;
      _settlingJump.value = false;
      _settleDy = 0.0;
      if (seq == _jumpSeq) {
        _programmaticJump = false;
        _dirDelta = 0.0;
      }
      if (mounted) {
        if (_listFade.value < 1.0) _listFade.value = 1.0;
        _syncScrollState();
      }
    }
  }

  bool get _hasSheetFilters =>
      _moodFilter != null ||
      _tagFilter != null ||
      _habitFilter != null ||
      _categoryFilter != null ||
      _dayFilter != null;

  bool get _hasFilters => _query.isNotEmpty || _hasSheetFilters;

  void _clearFilters() {
    setState(() {
      _searchController.clear();
      _query = '';
      _moodFilter = null;
      _tagFilter = null;
      _habitFilter = null;
      _categoryFilter = null;
      _dayFilter = null;
    });
  }

  void _setSearchOpen(bool open, {bool animate = true}) {
    if (_searchOpen == open) return;
    setState(() => _searchOpen = open);
    final instant = !animate || (mounted && hpNoMotion(context));
    if (open) {
      if (instant) {
        _searchAnim.value = 1.0;
      } else {
        _searchAnim.forward();
      }
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted && _searchOpen) _searchFocus.requestFocus();
      });
    } else {
      _searchFocus.unfocus();
      if (instant) {
        _searchAnim.value = 0.0;
      } else {
        _searchAnim.reverse();
      }
    }
  }

  void _toggleSearch() => _setSearchOpen(!_searchOpen);

  void _dismissSearchKeyboard({PointerDownEvent? event}) {
    if (event != null) {
      final box =
          _searchToggleKey.currentContext?.findRenderObject() as RenderBox?;
      if (box != null && box.hasSize) {
        final rect = box.localToGlobal(Offset.zero) & box.size;
        if (rect.contains(event.position)) return;
      }
    }
    _searchFocus.unfocus();
    if (_searchOpen && _query.trim().isEmpty) {
      _setSearchOpen(false);
    }
  }

  void _scheduleDelete(Repository repo, JournalEntry entry) {
    setState(() {
      _pendingDeletes[entry.id] = entry;
      _pendingDeletesVersion++;
    });
    showHpToast(
      context,
      'Entry deleted',
      actionLabel: 'Undo',
      duration: const Duration(milliseconds: 4500),
      onAction: () {
        if (mounted) {
          setState(() {
            _pendingDeletes.remove(entry.id);
            _pendingDeletesVersion++;
          });
        } else {
          _pendingDeletes.remove(entry.id);
          _pendingDeletesVersion++;
        }
      },
      onDismiss: (undone) {
        if (!undone) {
          final target = _pendingDeletes.remove(entry.id);
          _pendingDeletesVersion++;
          if (target != null) repo.deleteJournalEntry(target);
          if (mounted) setState(() {});
        }
      },
    );
  }

  _JournalDerived _derivedFor(Repository repo) {
    final key = (
      repo.revision,
      _selectedJournalId,
      _query,
      _moodFilter,
      _tagFilter,
      _habitFilter,
      _categoryFilter,
      _dayFilter,
      _pendingDeletes.length,
      _pendingDeletesVersion,
    );
    if (_cacheKey == key && _cache != null) return _cache!;

    JournalScreen.debugFilterComputes++;
    final journals = repo.journals;
    final journalsById = {for (final j in journals) j.id: j};
    final mainJournal = repo.mainJournal;
    final selectedJournal = _selectedJournalId != null
        ? journalsById[_selectedJournalId]
        : null;

    final allEntries = repo.journalEntries;
    final totalAppEntries = _pendingDeletes.isEmpty
        ? allEntries.length
        : allEntries.where((e) => !_pendingDeletes.containsKey(e.id)).length;
    final scopedEntries = selectedJournal == null
        ? allEntries
        : repo.journalEntriesForJournal(selectedJournal);
    final visibleEntries = _pendingDeletes.isEmpty
        ? scopedEntries
        : [
            for (final e in scopedEntries)
              if (!_pendingDeletes.containsKey(e.id)) e,
          ];
    final habitsById = {for (final h in repo.habits) h.id: h};
    final categoriesById = {for (final c in repo.categories) c.id: c};

    final allTags = <String>{};
    for (final e in visibleEntries) {
      allTags.addAll(allEntryTags(e));
    }
    final sortedTags = allTags.toList()..sort();

    final rawQ = _query.trim().toLowerCase();
    final tagQ = rawQ.startsWith('#') ? rawQ.substring(1) : rawQ;
    final filtered = [
      for (final e in visibleEntries)
        if ((_moodFilter == null || e.mood == _moodFilter) &&
            (_tagFilter == null || allEntryTags(e).contains(_tagFilter)) &&
            (_habitFilter == null || e.habitId == _habitFilter) &&
            (_categoryFilter == null || e.categoryId == _categoryFilter) &&
            (_dayFilter == null || e.day == _dayFilter) &&
            (rawQ.isEmpty ||
                e.title.toLowerCase().contains(rawQ) ||
                e.body.toLowerCase().contains(rawQ) ||
                e.promptText.toLowerCase().contains(rawQ) ||
                allEntryTags(e).any((t) => t.contains(tagQ))))
          e,
    ];

    final days = <String>[];
    final grouped = <String, List<JournalEntry>>{};
    for (final e in filtered) {
      grouped
          .putIfAbsent(e.day, () {
            days.add(e.day);
            return [];
          })
          .add(e);
    }

    final derived = _JournalDerived(
      journals: journals,
      journalsById: journalsById,
      mainJournal: mainJournal,
      selectedJournal: selectedJournal,
      visibleEntries: visibleEntries,
      habitsById: habitsById,
      categoriesById: categoriesById,
      sortedTags: sortedTags,
      filtered: filtered,
      days: days,
      grouped: grouped,
      totalAppEntries: totalAppEntries,
    );
    _cacheKey = key;
    _cache = derived;
    _measuredDayHeights.clear();
    return derived;
  }

  Future<void> _openJournalsSheet(Repository repo) async {
    await showHpBottomSheet<void>(
      context: context,
      tall: false,
      builder: (sheetCtx) => ListenableBuilder(
        listenable: repo,
        builder: (context, _) {
          final tokens = context.hp;
          final journals = repo.journals;
          final totalCount = repo.journalEntries
              .where((e) => !_pendingDeletes.containsKey(e.id))
              .length;
          return SafeArea(
            top: false,
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(18, 12, 18, 22),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    alignment: WrapAlignment.spaceBetween,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    children: [
                      Text(
                        'Journals',
                        style: HpType.display(
                          22,
                          weight: FontWeight.w600,
                          color: tokens.ink,
                        ),
                      ),
                      HpPillButton(
                        key: const ValueKey('hp-journal-add-journal'),
                        icon: HpIconName.plus,
                        label: 'New journal',
                        variant: HpPillVariant.raised,
                        onTap: () {
                          Navigator.of(sheetCtx).pop();
                          openJournalEditor(this.context);
                        },
                      ),
                    ],
                  ),
                  const SizedBox(height: 14),
                  _JournalSheetRow(
                    key: const ValueKey('hp-journal-tab-all'),
                    label: 'All journals',
                    count: totalCount,
                    selected: _selectedJournalId == null,
                    onTap: () {
                      _selectJournal(repo, null);
                      Navigator.of(sheetCtx).pop();
                    },
                  ),
                  for (final j in journals) ...[
                    const SizedBox(height: 8),
                    _JournalSheetRow(
                      key: ValueKey('hp-journal-tab-${j.id}'),
                      label: j.name,
                      dotColor: hpRoutineColor(j.color, tokens.isDark).color,
                      count: repo
                          .journalEntriesForJournal(j)
                          .where((e) => !_pendingDeletes.containsKey(e.id))
                          .length,
                      selected: _selectedJournalId == j.id,
                      onTap: () {
                        _selectJournal(repo, j.id);
                        Navigator.of(sheetCtx).pop();
                      },
                      onEdit: () {
                        Navigator.of(sheetCtx).pop();
                        openJournalEditor(this.context, journal: j);
                      },
                      editKey: ValueKey('hp-journal-edit-item-${j.id}'),
                    ),
                  ],
                ],
              ),
            ),
          );
        },
      ),
    );
  }

  Future<void> _openFilterSheet(
    List<Habit> habits,
    List<HabitCategory> categories,
    List<String> allTags,
  ) async {
    await showHpBottomSheet<void>(
      context: context,
      tall: false,
      builder: (sheetCtx) => StatefulBuilder(
        builder: (context, setSheetState) {
          final tokens = context.hp;
          return SafeArea(
            top: false,
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(18, 12, 18, 22),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    alignment: WrapAlignment.spaceBetween,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    children: [
                      Text(
                        'Filter',
                        style: HpType.display(
                          22,
                          weight: FontWeight.w600,
                          color: tokens.ink,
                        ),
                      ),
                      Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          if (_hasSheetFilters) ...[
                            HpSurfaceButton(
                              label: 'Clear',
                              onTap: () {
                                setState(() {
                                  _moodFilter = null;
                                  _tagFilter = null;
                                  _habitFilter = null;
                                  _categoryFilter = null;
                                  _dayFilter = null;
                                });
                                setSheetState(() {});
                              },
                            ),
                            const SizedBox(width: 8),
                          ],
                          HpPillButton(
                            label: 'Done',
                            variant: HpPillVariant.reversed,
                            onTap: () => Navigator.of(sheetCtx).pop(),
                          ),
                        ],
                      ),
                    ],
                  ),
                  const SizedBox(height: 14),
                  Text(
                    'Mood',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w700,
                      color: tokens.mute,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      for (final m in JournalMood.values)
                        () {
                          final style = hpMoodStyle(m, isDark: tokens.isDark);
                          final selected = _moodFilter == m;
                          return _FilterOptionChip(
                            key: ValueKey('hp-filter-mood-${m.name}'),
                            label: style.label,
                            selected: selected,
                            tint: style.tint,
                            textColor: style.text,
                            onTap: () {
                              setState(() => _moodFilter = selected ? null : m);
                              setSheetState(() {});
                            },
                          );
                        }(),
                    ],
                  ),
                  if (habits.isNotEmpty || categories.isNotEmpty) ...[
                    const SizedBox(height: 16),
                    Text(
                      'Habit or routine',
                      style: HpType.body(
                        14,
                        weight: FontWeight.w700,
                        color: tokens.mute,
                      ),
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        for (final h in habits)
                          _FilterOptionChip(
                            label: h.name,
                            dotColor: hpHabitColor(
                              h.color,
                              tokens.isDark,
                            ).color,
                            selected: _habitFilter == h.id,
                            onTap: () {
                              setState(() {
                                _habitFilter = _habitFilter == h.id
                                    ? null
                                    : h.id;
                                _categoryFilter = null;
                              });
                              setSheetState(() {});
                            },
                          ),
                        for (final c in categories)
                          _FilterOptionChip(
                            label: c.name,
                            dotColor: hpRoutineColor(
                              c.color,
                              tokens.isDark,
                            ).color,
                            selected: _categoryFilter == c.id,
                            onTap: () {
                              setState(() {
                                _categoryFilter = _categoryFilter == c.id
                                    ? null
                                    : c.id;
                                _habitFilter = null;
                              });
                              setSheetState(() {});
                            },
                          ),
                      ],
                    ),
                  ],
                  if (allTags.isNotEmpty) ...[
                    const SizedBox(height: 16),
                    Text(
                      'Tags',
                      style: HpType.body(
                        14,
                        weight: FontWeight.w700,
                        color: tokens.mute,
                      ),
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        for (final tag in allTags)
                          _FilterOptionChip(
                            key: ValueKey('hp-filter-tag-$tag'),
                            label: '#$tag',
                            selected: _tagFilter == tag,
                            onTap: () {
                              setState(
                                () =>
                                    _tagFilter = _tagFilter == tag ? null : tag,
                              );
                              setSheetState(() {});
                            },
                          ),
                      ],
                    ),
                  ],
                ],
              ),
            ),
          );
        },
      ),
    );
  }

  Future<void> _openEntrySheet(Repository repo, JournalEntry entry) async {
    await showHpBottomSheet<void>(
      context: context,
      tall: true,
      maxHeightFactor: 0.96,
      showHandle: false,
      builder: (sheetCtx) => ListenableBuilder(
        listenable: repo,
        builder: (context, _) {
          final tokens = context.hp;
          final current = repo.db.journalEntry(entry.id);
          if (current == null || current.deleted) {
            return const SizedBox.shrink();
          }
          final today = todayString();
          final journalsById = {for (final j in repo.journals) j.id: j};
          final journal = current.journalId != null
              ? journalsById[current.journalId]
              : repo.mainJournal;
          final habit = current.habitId != null
              ? repo.habits.where((h) => h.id == current.habitId).firstOrNull
              : null;
          final category = current.categoryId != null
              ? repo.categories
                    .where((c) => c.id == current.categoryId)
                    .firstOrNull
              : null;
          final moodStyle = current.mood == null
              ? null
              : hpMoodStyle(current.mood!, isDark: tokens.isDark);
          final tags = allEntryTags(current);

          return Column(
            children: [
              // Header: Close · Today, 8 Dec · 09:54 · Edit · Delete
              Container(
                padding: const EdgeInsets.fromLTRB(12, 10, 14, 10),
                decoration: BoxDecoration(
                  border: Border(bottom: BorderSide(color: tokens.line)),
                ),
                child: Row(
                  children: [
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 96),
                      child: HpPress(
                        key: const ValueKey('hp-entry-sheet-close'),
                        pressedScale: 0.96,
                        minTap: 48,
                        semanticLabel: 'Close',
                        onTap: () => Navigator.of(sheetCtx).pop(),
                        child: Container(
                          constraints: const BoxConstraints(minHeight: 44),
                          padding: const EdgeInsets.symmetric(horizontal: 10),
                          alignment: Alignment.center,
                          child: FittedBox(
                            fit: BoxFit.scaleDown,
                            child: Text(
                              'Close',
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
                    const Spacer(),
                    HpCircleButton(
                      key: const ValueKey('hp-entry-sheet-edit'),
                      icon: HpIconName.pen,
                      size: 44,
                      raised: false,
                      semanticLabel: 'Edit entry',
                      onTap: () =>
                          openJournalComposer(this.context, entry: current),
                    ),
                    const SizedBox(width: 8),
                    HpCircleButton(
                      key: const ValueKey('hp-entry-sheet-delete'),
                      icon: HpIconName.trash,
                      size: 44,
                      raised: false,
                      destructive: true,
                      semanticLabel: 'Delete entry',
                      onTap: () {
                        Navigator.of(sheetCtx).pop();
                        _scheduleDelete(repo, current);
                      },
                    ),
                  ],
                ),
              ),

              // Body
              Expanded(
                child: SafeArea(
                  top: false,
                  child: ListView(
                    padding: const EdgeInsets.fromLTRB(20, 18, 20, 28),
                    children: [
                      if (current.title.isNotEmpty) ...[
                        Text(
                          current.title,
                          style: HpType.display(
                            28,
                            weight: FontWeight.w600,
                            color: tokens.ink,
                            letterSpacing: -0.5,
                            height: 1.15,
                          ),
                        ),
                        const SizedBox(height: 10),
                      ],
                      Align(
                        alignment: Alignment.centerLeft,
                        child: HpPress(
                          key: const ValueKey('hp-entry-date-pill'),
                          pressedScale: 0.95,
                          minTap: 48,
                          semanticLabel:
                              'Entry date: ${journalDayLabel(current.day, today)}, ${formatSheetTime(current.entryAt)}. Tap to change date',
                          onTap: () async {
                            final initial = parseDay(current.day);
                            final last = parseDay(today);
                            final picked = await showDatePicker(
                              context: context,
                              initialDate: initial.isAfter(last)
                                  ? last
                                  : initial,
                              firstDate: DateTime(2020, 1, 1),
                              lastDate: last,
                            );
                            if (picked == null || !context.mounted) return;
                            final nextDay = dayString(picked);
                            if (nextDay == current.day) return;
                            try {
                              repo.updateJournalEntry(current, day: nextDay);
                              if (mounted) {
                                showHpToast(this.context, 'Date updated');
                              }
                            } on QuotaReached catch (e) {
                              if (context.mounted) {
                                showHpToast(context, e.message, isError: true);
                              }
                            }
                          },
                          child: Container(
                            constraints: const BoxConstraints(minHeight: 34),
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 6,
                            ),
                            decoration: BoxDecoration(
                              color: tokens.card,
                              borderRadius: BorderRadius.circular(999),
                              border: Border.all(color: tokens.hairBorder),
                            ),
                            child: Row(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                HpIcon(
                                  HpIconName.calendar,
                                  size: 15,
                                  color: tokens.mute,
                                ),
                                const SizedBox(width: 7),
                                Flexible(
                                  child: Text(
                                    '${journalDayLabel(current.day, today)} · ${formatSheetTime(current.entryAt)}',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w600,
                                      color: tokens.mute,
                                      tabular: true,
                                    ),
                                  ),
                                ),
                                const SizedBox(width: 5),
                                HpIcon(
                                  HpIconName.down,
                                  size: 14,
                                  color: tokens.mute,
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 12),
                      if (moodStyle != null || journal != null) ...[
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            if (moodStyle != null)
                              Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 12,
                                  vertical: 5,
                                ),
                                decoration: BoxDecoration(
                                  color: moodStyle.tint,
                                  borderRadius: BorderRadius.circular(999),
                                ),
                                child: Text(
                                  moodStyle.label,
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: moodStyle.text,
                                  ),
                                ),
                              ),
                            if (journal != null)
                              Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 12,
                                  vertical: 5,
                                ),
                                decoration: BoxDecoration(
                                  color: tokens.card,
                                  borderRadius: BorderRadius.circular(999),
                                  border: Border.all(color: tokens.hairBorder),
                                ),
                                child: Row(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Container(
                                      width: 8,
                                      height: 8,
                                      decoration: BoxDecoration(
                                        color: hpRoutineColor(
                                          journal.color,
                                          tokens.isDark,
                                        ).color,
                                        shape: BoxShape.circle,
                                      ),
                                    ),
                                    const SizedBox(width: 7),
                                    Text(
                                      journal.name,
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w600,
                                        color: tokens.ink,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                          ],
                        ),
                        const SizedBox(height: 16),
                      ],
                      if (current.promptText.isNotEmpty) ...[
                        Container(
                          padding: const EdgeInsets.fromLTRB(14, 8, 12, 8),
                          decoration: BoxDecoration(
                            border: Border(
                              left: BorderSide(color: tokens.acc, width: 3),
                            ),
                          ),
                          child: Text(
                            current.promptText,
                            style: HpType.body(
                              15,
                              weight: FontWeight.w600,
                              color: tokens.mute,
                              height: 1.45,
                            ),
                          ),
                        ),
                        const SizedBox(height: 14),
                      ],
                      JournalMarkdownBody(
                        current.body,
                        fontSize: 17.5,
                        color: tokens.ink,
                        lineHeight: 1.55,
                        onTagTap: (tag) {
                          Navigator.of(sheetCtx).pop();
                          setState(() => _tagFilter = tag);
                        },
                      ),
                      if (habit != null ||
                          category != null ||
                          tags.isNotEmpty) ...[
                        const SizedBox(height: 18),
                        Wrap(
                          spacing: 8,
                          runSpacing: 8,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            if (habit != null)
                              HpPress(
                                minTap: 48,
                                semanticLabel: 'Open ${habit.name}',
                                onTap: () {
                                  Navigator.of(sheetCtx).pop();
                                  Navigator.of(this.context).push<String>(
                                    MaterialPageRoute(
                                      builder: (_) => HabitDetailScreen(
                                        habitId: habit.id,
                                        fromLabel: 'Journal',
                                      ),
                                    ),
                                  );
                                },
                                child: Container(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 12,
                                    vertical: 6,
                                  ),
                                  decoration: BoxDecoration(
                                    color: tokens.card,
                                    borderRadius: BorderRadius.circular(999),
                                    border: Border.all(
                                      color: tokens.hairBorder,
                                    ),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Container(
                                        width: 8,
                                        height: 8,
                                        decoration: BoxDecoration(
                                          color: hpHabitColor(
                                            habit.color,
                                            tokens.isDark,
                                          ).color,
                                          shape: BoxShape.circle,
                                        ),
                                      ),
                                      const SizedBox(width: 7),
                                      Text(
                                        habit.name,
                                        style: HpType.body(
                                          14,
                                          weight: FontWeight.w600,
                                          color: tokens.ink,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                            if (category != null)
                              HpPress(
                                minTap: 48,
                                semanticLabel: 'Filter by ${category.name}',
                                onTap: () {
                                  Navigator.of(sheetCtx).pop();
                                  setState(() {
                                    _categoryFilter = category.id;
                                    _habitFilter = null;
                                  });
                                },
                                child: Container(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 12,
                                    vertical: 6,
                                  ),
                                  decoration: BoxDecoration(
                                    color: tokens.card,
                                    borderRadius: BorderRadius.circular(999),
                                    border: Border.all(
                                      color: tokens.hairBorder,
                                    ),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Container(
                                        width: 8,
                                        height: 8,
                                        decoration: BoxDecoration(
                                          color: hpRoutineColor(
                                            category.color,
                                            tokens.isDark,
                                          ).color,
                                          shape: BoxShape.circle,
                                        ),
                                      ),
                                      const SizedBox(width: 7),
                                      Text(
                                        category.name,
                                        style: HpType.body(
                                          14,
                                          weight: FontWeight.w600,
                                          color: tokens.ink,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                            for (final tag in tags)
                              HpPress(
                                minTap: 48,
                                semanticLabel: 'Filter by tag $tag',
                                onTap: () {
                                  Navigator.of(sheetCtx).pop();
                                  setState(() => _tagFilter = tag);
                                },
                                child: Container(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 12,
                                    vertical: 6,
                                  ),
                                  decoration: BoxDecoration(
                                    color: tokens.card,
                                    borderRadius: BorderRadius.circular(999),
                                    border: Border.all(
                                      color: tokens.hairBorder,
                                    ),
                                  ),
                                  child: Text(
                                    '#$tag',
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w600,
                                      color: tokens.ink,
                                    ),
                                  ),
                                ),
                              ),
                          ],
                        ),
                      ],
                      if (current.sourceLabel.isNotEmpty) ...[
                        const SizedBox(height: 18),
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
                            Text(
                              'Added via ${current.sourceLabel}',
                              style: HpType.body(
                                14,
                                weight: FontWeight.w600,
                                color: tokens.mute,
                              ),
                            ),
                          ],
                        ),
                      ],
                    ],
                  ),
                ),
              ),
            ],
          );
        },
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.stableOf(context);
    final repo = app.repository;
    final sync = app.sync;
    final bottomPad = MediaQuery.paddingOf(context).bottom;

    return HpSurface(
      child: Scaffold(
        resizeToAvoidBottomInset: false,
        backgroundColor: Colors.transparent,
        body: SafeArea(
          bottom: false,
          child: Stack(
            children: [
              HpActiveListenableBuilder(
                listenable: Listenable.merge([
                  repo,
                  sync.initialSyncListenable,
                ]),
                builder: (context, _) {
                  final initialSync = sync.isInitialSync;
                  final today = todayString();
                  final derived = _derivedFor(repo);
                  final journals = derived.journals;
                  final journalsById = derived.journalsById;
                  final mainJournal = derived.mainJournal;
                  final selectedJournal = derived.selectedJournal;
                  if (_selectedJournalId != null && selectedJournal == null) {
                    WidgetsBinding.instance.addPostFrameCallback((_) {
                      if (mounted) _selectJournal(repo, null);
                    });
                  }

                  final habitsById = derived.habitsById;
                  final categoriesById = derived.categoriesById;
                  final sortedTags = derived.sortedTags;
                  final filtered = derived.filtered;
                  final days = derived.days;
                  final grouped = derived.grouped;

                  final activeLinkLabel = _habitFilter != null
                      ? (habitsById[_habitFilter]?.name ?? 'Habit')
                      : _categoryFilter != null
                      ? (categoriesById[_categoryFilter]?.name ?? 'Routine')
                      : null;

                  final headerTitle = selectedJournal == null
                      ? 'Journal.'
                      : '${selectedJournal.name}.';
                  final scopeName = selectedJournal == null
                      ? 'All journals'
                      : selectedJournal.name;
                  final entryCountWord = filtered.length == 1
                      ? 'entry'
                      : 'entries';
                  final searchActive = _searchOpen || _query.isNotEmpty;

                  // Pinned header stays visible while the journal entries scroll
                  // underneath, so journal switching, search, and filters are
                  // always one tap away.
                  final headerChildren = <Widget>[
                    // Header: "Journal." + chevron · Search & Filter circles, sub-line
                    HpTabHeader(
                      title: HpPress(
                        key: const ValueKey('hp-journal-switcher-btn'),
                        pressedScale: 0.97,
                        minTap: 48,
                        semanticLabel: '$scopeName. Tap to switch journal',
                        onTap: () => _openJournalsSheet(repo),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          crossAxisAlignment: CrossAxisAlignment.center,
                          children: [
                            Flexible(
                              child: FittedBox(
                                fit: BoxFit.scaleDown,
                                alignment: Alignment.centerLeft,
                                child: HpPageTitle(
                                  headerTitle,
                                  fontSize: 40,
                                  maxLines: 1,
                                ),
                              ),
                            ),
                            const SizedBox(width: 8),
                            Padding(
                              padding: const EdgeInsets.only(top: 4),
                              child: HpIcon(
                                HpIconName.down,
                                size: 22,
                                color: tokens.ink,
                              ),
                            ),
                          ],
                        ),
                      ),
                      subtitle: Text(
                        '$scopeName · ${filtered.length} $entryCountWord',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                        ),
                      ),
                      trailing: [
                        const SizedBox(width: 10),
                        KeyedSubtree(
                          key: _searchToggleKey,
                          child: _HeaderActionCircle(
                            key: const ValueKey('hp-journal-search-toggle'),
                            icon: HpIconName.search,
                            active: searchActive,
                            semanticLabel: 'Search entries',
                            onTap: _toggleSearch,
                          ),
                        ),
                        const SizedBox(width: 8),
                        _HeaderActionCircle(
                          key: const ValueKey('hp-journal-filter-btn'),
                          icon: HpIconName.filter,
                          active: _hasSheetFilters,
                          semanticLabel: 'Filter entries',
                          onTap: () => _openFilterSheet(
                            repo.habits.where((h) => !h.archived).toList(),
                            repo.categories,
                            sortedTags,
                          ),
                        ),
                      ],
                    ),

                    // Animated collapsible 48 dp pill search bar
                    _JournalSearchReveal(
                      animation: _searchAnim,
                      open: _searchOpen,
                      child: Padding(
                        padding: const EdgeInsets.only(top: 12),
                        child: HpFrost(
                          borderRadius: BorderRadius.circular(999),
                          sigma: tokens.surfaceBlurSigma,
                          topHighlight: tokens.hairTopHighlight,
                          child: Container(
                            constraints: const BoxConstraints(minHeight: 48),
                            decoration: BoxDecoration(
                              color: tokens.card,
                              borderRadius: BorderRadius.circular(999),
                              border: Border.all(color: tokens.hairBorder),
                            ),
                            child: Row(
                              crossAxisAlignment: CrossAxisAlignment.center,
                              children: [
                                Padding(
                                  padding: const EdgeInsets.only(
                                    left: 16,
                                    right: 10,
                                  ),
                                  child: HpIcon(
                                    HpIconName.search,
                                    key: const ValueKey(
                                      'hp-journal-search-icon',
                                    ),
                                    size: 18,
                                    color: tokens.mute,
                                  ),
                                ),
                                Expanded(
                                  child: TextField(
                                    key: const ValueKey('hp-journal-search'),
                                    controller: _searchController,
                                    focusNode: _searchFocus,
                                    textAlignVertical: TextAlignVertical.center,
                                    onTapOutside: (e) =>
                                        _dismissSearchKeyboard(event: e),
                                    style: HpType.body(
                                      15,
                                      weight: FontWeight.w500,
                                      color: tokens.ink,
                                    ),
                                    decoration: InputDecoration(
                                      hintText:
                                          'Search entries, prompts, or #tags',
                                      hintStyle: HpType.body(
                                        14,
                                        weight: FontWeight.w500,
                                        color: tokens.placeholder,
                                      ),
                                      isDense: true,
                                      border: InputBorder.none,
                                      contentPadding: EdgeInsets.fromLTRB(
                                        0,
                                        12,
                                        _query.isNotEmpty ? 4 : 16,
                                        12,
                                      ),
                                    ),
                                    onChanged: (v) =>
                                        setState(() => _query = v),
                                  ),
                                ),
                                if (_query.isNotEmpty)
                                  HpPress(
                                    key: const ValueKey(
                                      'hp-journal-search-clear',
                                    ),
                                    minTap: 44,
                                    semanticLabel: 'Clear search',
                                    onTap: () {
                                      _searchController.clear();
                                      setState(() => _query = '');
                                    },
                                    child: Padding(
                                      padding: const EdgeInsets.symmetric(
                                        horizontal: 12,
                                      ),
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
                        ),
                      ),
                    ),

                    // Removable active filter chips
                    if (_hasFilters) ...[
                      const SizedBox(height: 12),
                      Wrap(
                        spacing: 8,
                        runSpacing: 8,
                        children: [
                          if (_moodFilter != null)
                            _ActiveFilterChip(
                              label: hpMoodStyle(
                                _moodFilter!,
                                isDark: tokens.isDark,
                              ).label,
                              onRemove: () =>
                                  setState(() => _moodFilter = null),
                            ),
                          if (activeLinkLabel != null)
                            _ActiveFilterChip(
                              label: activeLinkLabel,
                              onRemove: () => setState(() {
                                _habitFilter = null;
                                _categoryFilter = null;
                              }),
                            ),
                          if (_tagFilter != null)
                            _ActiveFilterChip(
                              label: '#$_tagFilter',
                              onRemove: () => setState(() => _tagFilter = null),
                            ),
                          if (_dayFilter != null)
                            _ActiveFilterChip(
                              label: journalDayLabel(_dayFilter!, today),
                              onRemove: () => setState(() => _dayFilter = null),
                            ),
                          HpPress(
                            key: const ValueKey('hp-journal-filter-clear'),
                            minTap: 48,
                            semanticLabel: 'Clear all filters',
                            onTap: _clearFilters,
                            child: Container(
                              constraints: const BoxConstraints(minHeight: 36),
                              padding: const EdgeInsets.symmetric(
                                horizontal: 14,
                                vertical: 7,
                              ),
                              decoration: BoxDecoration(
                                color: tokens.srf,
                                borderRadius: BorderRadius.circular(999),
                                border: Border.all(color: tokens.hairBorder),
                              ),
                              child: Text(
                                'Clear',
                                style: HpType.body(
                                  14,
                                  weight: FontWeight.w600,
                                  color: tokens.on2,
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ],
                  ];
                  Widget emptyCard() => Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 24,
                      vertical: 32,
                    ),
                    decoration: BoxDecoration(
                      color: tokens.card,
                      borderRadius: BorderRadius.circular(24),
                      border: Border.all(color: tokens.hairBorder),
                    ),
                    child: Column(
                      children: [
                        Text(
                          _hasFilters ? 'No matches' : 'Your journal is empty',
                          textAlign: TextAlign.center,
                          style: HpType.display(
                            22,
                            weight: FontWeight.w600,
                            color: tokens.ink,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Text(
                          _hasFilters
                              ? 'Try clearing a filter or searching for a different word.'
                              : 'Write a quick reflection, tag your mood, or link an entry to a habit.',
                          textAlign: TextAlign.center,
                          style: HpType.body(
                            15,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                            height: 1.45,
                          ),
                        ),
                        const SizedBox(height: 16),
                        HpPillButton(
                          label: _hasFilters ? 'Clear filters' : 'New entry',
                          variant: HpPillVariant.reversed,
                          onTap: _hasFilters
                              ? _clearFilters
                              : () => openJournalComposer(
                                  context,
                                  initialDay: today,
                                  initialJournalId:
                                      selectedJournal?.id ?? mainJournal?.id,
                                ),
                        ),
                      ],
                    ),
                  );

                  _hasEnoughEntries = filtered.length > 10;
                  _tenEntriesThreshold = _hasEnoughEntries
                      ? _computeTenEntriesThreshold(days, grouped)
                      : 0.0;
                  _queueScrollStateSync();

                  return Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Padding(
                        key: const ValueKey('hp-journal-pinned-header'),
                        padding: const EdgeInsets.fromLTRB(
                          18,
                          hpTabTopPadding,
                          18,
                          12,
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: headerChildren,
                        ),
                      ),
                      ValueListenableBuilder<bool>(
                        valueListenable: _scrolled,
                        builder: (context, scrolled, _) => AnimatedContainer(
                          duration: hpFadeDuration(
                            context,
                            const Duration(milliseconds: 160),
                          ),
                          height: 1,
                          color: scrolled ? tokens.line : Colors.transparent,
                        ),
                      ),
                      Expanded(
                        child: NotificationListener<ScrollNotification>(
                          onNotification: (notification) {
                            if (notification is UserScrollNotification &&
                                notification.direction !=
                                    ScrollDirection.idle &&
                                _programmaticJump) {
                              _jumpSeq++;
                              _programmaticJump = false;
                              if (_listFade.value < 1.0) _listFade.value = 1.0;
                            }
                            if (notification is ScrollStartNotification &&
                                notification.dragDetails != null &&
                                (_searchFocus.hasFocus ||
                                    (_searchOpen && _query.trim().isEmpty))) {
                              _dismissSearchKeyboard();
                            }
                            if (notification is ScrollMetricsNotification) {
                              _syncScrollState();
                            }
                            return false;
                          },
                          child: FadeTransition(
                            opacity: _listFade,
                            child: AnimatedBuilder(
                              animation: _listFade,
                              builder: (context, child) {
                                final dy = _settleDy * (1.0 - _listFade.value);
                                return Transform.translate(
                                  offset: Offset(0, dy),
                                  child: child,
                                );
                              },
                              child: RepaintBoundary(
                                child: ListView.builder(
                                  controller: _scrollController,
                                  keyboardDismissBehavior:
                                      ScrollViewKeyboardDismissBehavior.onDrag,
                                  padding: EdgeInsets.fromLTRB(
                                    18,
                                    12,
                                    18,
                                    hpBottomBarTop(bottomPad) + 84,
                                  ),
                                  itemCount: days.isEmpty
                                      ? 1
                                      : days.length + (initialSync ? 1 : 0),
                                  itemBuilder: (context, index) {
                                    if (days.isEmpty) {
                                      if (initialSync && !_hasFilters) {
                                        return const Column(
                                          crossAxisAlignment:
                                              CrossAxisAlignment.stretch,
                                          children: [
                                            HpSyncingBanner(
                                              title:
                                                  'Downloading your journal…',
                                              margin: EdgeInsets.only(
                                                bottom: HpSpace.l,
                                              ),
                                            ),
                                            JournalSyncSkeleton(),
                                          ],
                                        );
                                      }
                                      return emptyCard();
                                    }
                                    if (initialSync && index == 0) {
                                      return const HpSyncingBanner(
                                        title: 'Downloading your journal…',
                                        margin: EdgeInsets.only(
                                          bottom: HpSpace.l,
                                        ),
                                      );
                                    }
                                    final dayIdx = initialSync
                                        ? index - 1
                                        : index;
                                    final day = days[dayIdx];
                                    final dayEntries = grouped[day]!;
                                    if (_settlingJump.value &&
                                        _jumpPreserveFrom != null &&
                                        _jumpPreserveTo != null &&
                                        (dayIdx < _jumpPreserveFrom! ||
                                            dayIdx > _jumpPreserveTo!)) {
                                      return SizedBox(
                                        height: _estimateDayHeight(
                                          dayEntries,
                                          dayIdx > 0,
                                        ),
                                      );
                                    }
                                    final section = _DayGroupSection(
                                      day: day,
                                      today: today,
                                      entries: dayEntries,
                                      settlingJump: _settlingJump,
                                      dayViewFor: () => repo.dayView(day),
                                      habitsById: habitsById,
                                      categoriesById: categoriesById,
                                      showJournalName:
                                          selectedJournal == null &&
                                          journals.length > 1,
                                      journalsById: journalsById,
                                      mainJournal: mainJournal,
                                      onTapEntry: (entry) =>
                                          _openEntrySheet(repo, entry),
                                    );
                                    Widget item = dayIdx == 0
                                        ? section
                                        : Padding(
                                            padding: const EdgeInsets.only(
                                              top: HpSpace.xl,
                                            ),
                                            child: section,
                                          );
                                    if (dayIdx < 10) {
                                      item = _MeasureDayHeight(
                                        onHeight: (h) {
                                          final prev =
                                              _measuredDayHeights[dayIdx];
                                          if (prev != null &&
                                              (prev - h).abs() < 1.0) {
                                            return;
                                          }
                                          _measuredDayHeights[dayIdx] = h;
                                          if (_hasEnoughEntries) {
                                            _tenEntriesThreshold =
                                                _computeTenEntriesThreshold(
                                                  days,
                                                  grouped,
                                                );
                                            _queueScrollStateSync();
                                          }
                                        },
                                        child: item,
                                      );
                                    }
                                    return item;
                                  },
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

              // Single right-side scroll-to-top / scroll-to-bottom button,
              // stacked vertically above the Pen FAB once scrolled past 10 entries.
              Positioned(
                right: 18,
                bottom: hpBottomBarTop(bottomPad) + 84,
                child: ValueListenableBuilder<({bool visible, bool goUp})>(
                  valueListenable: _scrollNav,
                  builder: (context, nav, _) {
                    final dur = hpDuration(
                      context,
                      const Duration(milliseconds: 200),
                    );
                    return IgnorePointer(
                      ignoring: !nav.visible,
                      child: AnimatedOpacity(
                        opacity: nav.visible ? 1.0 : 0.0,
                        duration: dur,
                        curve: Curves.easeOutCubic,
                        child: AnimatedScale(
                          scale: nav.visible ? 1.0 : 0.86,
                          duration: dur,
                          curve: Curves.easeOutCubic,
                          child: nav.visible
                              ? _JournalScrollButton(
                                  goUp: nav.goUp,
                                  onTap: () =>
                                      unawaited(_jumpToEdge(toTop: nav.goUp)),
                                )
                              : const SizedBox.square(dimension: 48),
                        ),
                      ),
                    );
                  },
                ),
              ),

              // Floating 56x56 Pen FAB
              Positioned(
                right: 14,
                bottom: hpBottomBarTop(bottomPad) + 16,
                child: _JournalPenFab(
                  onTap: () {
                    final journals = repo.journals;
                    final journalsById = {for (final j in journals) j.id: j};
                    final selected = _selectedJournalId != null
                        ? journalsById[_selectedJournalId]
                        : null;
                    openJournalComposer(
                      context,
                      initialDay: _dayFilter ?? todayString(),
                      initialJournalId: selected?.id ?? repo.mainJournal?.id,
                    );
                  },
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _HeaderActionCircle extends StatelessWidget {
  const _HeaderActionCircle({
    super.key,
    required this.icon,
    required this.active,
    required this.semanticLabel,
    required this.onTap,
  });

  final HpIconName icon;
  final bool active;
  final String semanticLabel;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.92,
      minTap: 48,
      semanticLabel: semanticLabel,
      selected: active,
      onTap: onTap,
      child: HpFrost(
        borderRadius: BorderRadius.circular(22),
        sigma: tokens.surfaceBlurSigma,
        topHighlight: active ? null : tokens.hairTopHighlight,
        child: Container(
          width: 44,
          height: 44,
          decoration: BoxDecoration(
            color: active ? tokens.rev : tokens.srf,
            shape: BoxShape.circle,
            border: active ? null : Border.all(color: tokens.hairBorder),
          ),
          alignment: Alignment.center,
          child: HpIcon(
            icon,
            size: 20,
            color: active ? tokens.revi : tokens.on2,
          ),
        ),
      ),
    );
  }
}

class _ActiveFilterChip extends StatelessWidget {
  const _ActiveFilterChip({required this.label, required this.onRemove});

  final String label;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      minTap: 48,
      semanticLabel: 'Remove $label filter',
      onTap: onRemove,
      child: Container(
        constraints: const BoxConstraints(minHeight: 36),
        padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 7),
        decoration: BoxDecoration(
          color: tokens.rev,
          borderRadius: BorderRadius.circular(999),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Flexible(
              child: Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: tokens.revi,
                ),
              ),
            ),
            const SizedBox(width: 6),
            HpIcon(HpIconName.close, size: 14, color: tokens.revi),
          ],
        ),
      ),
    );
  }
}

class _JournalScrollButton extends StatelessWidget {
  const _JournalScrollButton({required this.goUp, required this.onTap});

  final bool goUp;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    final bg = switch (tokens.id) {
      HpThemeId.light => tokens.raise,
      HpThemeId.dark => tokens.raise,
      HpThemeId.black => tokens.bg,
      HpThemeId.glass => tokens.sheetBg,
    };
    final borderColor = switch (tokens.id) {
      HpThemeId.light => tokens.raiseBorder,
      HpThemeId.dark => tokens.raiseBorder,
      HpThemeId.black => tokens.hairBorder,
      HpThemeId.glass => tokens.raiseBorder,
    };
    final shadows = switch (tokens.id) {
      HpThemeId.light => const [
        BoxShadow(
          color: Color(0x2E000000),
          blurRadius: 20,
          spreadRadius: -4,
          offset: Offset(0, 8),
        ),
      ],
      HpThemeId.dark => const [
        BoxShadow(
          color: Color(0x80000000),
          blurRadius: 20,
          spreadRadius: -4,
          offset: Offset(0, 8),
        ),
      ],
      HpThemeId.black => const <BoxShadow>[],
      HpThemeId.glass => const [
        BoxShadow(
          color: Color(0x66000000),
          blurRadius: 20,
          spreadRadius: -4,
          offset: Offset(0, 8),
        ),
      ],
    };
    final label = goUp ? 'Scroll to top' : 'Scroll to bottom';

    return Tooltip(
      message: label,
      child: HpPress(
        key: const ValueKey('hp-journal-scroll-btn'),
        pressedScale: 0.90,
        minTap: 48,
        semanticLabel: label,
        onTap: onTap,
        child: HpFrost(
          borderRadius: radius,
          sigma: 0.0,
          topHighlight: tokens.isGlass ? tokens.raiseTopHighlight : null,
          shadows: shadows,
          child: Container(
            width: 48,
            height: 48,
            decoration: BoxDecoration(
              color: bg,
              shape: BoxShape.circle,
              border: Border.all(color: borderColor, width: 1),
            ),
            alignment: Alignment.center,
            child: AnimatedRotation(
              turns: goUp ? 0.5 : 0.0,
              duration: hpDuration(context, const Duration(milliseconds: 200)),
              curve: Curves.easeOutCubic,
              child: HpIcon(
                HpIconName.down,
                size: 20,
                strokeWidth: 2.2,
                color: tokens.ink,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _JournalPenFab extends StatelessWidget {
  const _JournalPenFab({required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(28);
    final bg = switch (tokens.id) {
      HpThemeId.light => tokens.raise,
      HpThemeId.dark => tokens.raise,
      HpThemeId.black => tokens.bg,
      HpThemeId.glass => tokens.sheetBg,
    };
    final borderColor = switch (tokens.id) {
      HpThemeId.light => tokens.raiseBorder,
      HpThemeId.dark => tokens.raiseBorder,
      HpThemeId.black => tokens.hairBorder,
      HpThemeId.glass => tokens.raiseBorder,
    };
    final shadows = switch (tokens.id) {
      HpThemeId.light => const [
        BoxShadow(
          color: Color(0x2E000000),
          blurRadius: 20,
          spreadRadius: -4,
          offset: Offset(0, 8),
        ),
      ],
      HpThemeId.dark => const [
        BoxShadow(
          color: Color(0x80000000),
          blurRadius: 20,
          spreadRadius: -4,
          offset: Offset(0, 8),
        ),
      ],
      HpThemeId.black => const <BoxShadow>[],
      HpThemeId.glass => const [
        BoxShadow(
          color: Color(0x66000000),
          blurRadius: 20,
          spreadRadius: -4,
          offset: Offset(0, 8),
        ),
      ],
    };

    return HpPress(
      key: const ValueKey('hp-journal-new'),
      pressedScale: 0.92,
      minTap: 56,
      semanticLabel: 'New journal entry',
      onTap: onTap,
      child: HpFrost(
        borderRadius: radius,
        sigma: 0.0,
        topHighlight: tokens.isGlass ? tokens.raiseTopHighlight : null,
        shadows: shadows,
        child: Container(
          width: 56,
          height: 56,
          decoration: BoxDecoration(
            color: bg,
            shape: BoxShape.circle,
            border: Border.all(color: borderColor, width: 1),
          ),
          alignment: Alignment.center,
          child: HpIcon(HpIconName.pen, size: 24, color: tokens.acc),
        ),
      ),
    );
  }
}

class _DayGroupSection extends StatelessWidget {
  const _DayGroupSection({
    required this.day,
    required this.today,
    required this.entries,
    required this.settlingJump,
    required this.dayViewFor,
    required this.habitsById,
    required this.categoriesById,
    required this.showJournalName,
    required this.journalsById,
    required this.mainJournal,
    required this.onTapEntry,
  });

  final String day;
  final String today;
  final List<JournalEntry> entries;
  final ValueListenable<bool> settlingJump;
  final DayView? Function() dayViewFor;
  final Map<String, Habit> habitsById;
  final Map<String, HabitCategory> categoriesById;
  final bool showJournalName;
  final Map<String, Journal> journalsById;
  final Journal? mainJournal;
  final ValueChanged<JournalEntry> onTapEntry;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.only(bottom: HpSpace.m),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.baseline,
            textBaseline: TextBaseline.alphabetic,
            children: [
              Expanded(
                child: Text(
                  journalDayLabel(day, today),
                  style: HpType.display(
                    19,
                    weight: FontWeight.w600,
                    color: tokens.ink,
                  ),
                ),
              ),
              Flexible(
                child: ValueListenableBuilder<bool>(
                  valueListenable: settlingJump,
                  builder: (context, settling, _) {
                    if (settling) return const SizedBox.shrink();
                    final dayView = dayViewFor();
                    final score = dayView?.score?.round();
                    final scoreText = score != null && (dayView?.due ?? 0) > 0
                        ? '$score% · ${dayView!.complete} of ${dayView.due} done'
                        : null;
                    if (scoreText == null) return const SizedBox.shrink();
                    return Padding(
                      padding: const EdgeInsets.only(left: 8),
                      child: Text(
                        scoreText,
                        textAlign: TextAlign.end,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          tabular: true,
                        ),
                      ),
                    );
                  },
                ),
              ),
            ],
          ),
        ),
        for (var i = 0; i < entries.length; i++) ...[
          if (i > 0) Divider(height: 1, thickness: 1, color: tokens.line),
          _QuietEntryRow(
            entry: entries[i],
            journal: showJournalName
                ? (entries[i].journalId != null
                          ? journalsById[entries[i].journalId]
                          : mainJournal) ??
                      mainJournal
                : null,
            habit: entries[i].habitId != null
                ? habitsById[entries[i].habitId!]
                : null,
            category: entries[i].categoryId != null
                ? categoriesById[entries[i].categoryId!]
                : null,
            onTap: () => onTapEntry(entries[i]),
          ),
        ],
      ],
    );
  }
}

class _QuietEntryRow extends StatelessWidget {
  const _QuietEntryRow({
    required this.entry,
    this.journal,
    required this.habit,
    required this.category,
    required this.onTap,
  });

  final JournalEntry entry;
  final Journal? journal;
  final Habit? habit;
  final HabitCategory? category;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final moodStyle = entry.mood == null
        ? null
        : hpMoodStyle(entry.mood!, isDark: tokens.isDark);
    final hasTitle = entry.title.trim().isNotEmpty;
    final legacyTags = legacyTagsNotInBody(entry);
    final showJournal = journal != null && !journal!.isMain;

    final metaParts = <String>[
      if (moodStyle != null) moodStyle.label,
      if (habit != null) habit!.name,
      if (category != null) category!.name,
      for (final tag in legacyTags) '#$tag',
      if (showJournal) journal!.name,
    ];
    final hasAi = entry.sourceLabel.isNotEmpty;

    return HpPress(
      key: ValueKey('hp-journal-entry-${entry.id}'),
      pressedScale: 0.985,
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 14),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // 54 dp left column: time + mood dot
            SizedBox(
              width: 54,
              child: Padding(
                padding: const EdgeInsets.only(top: 2),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      formatQuietTime(entry.entryAt),
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: tokens.mute,
                        tabular: true,
                      ),
                    ),
                    if (moodStyle != null) ...[
                      const SizedBox(height: 8),
                      Container(
                        width: 9,
                        height: 9,
                        decoration: BoxDecoration(
                          color: moodStyle.bar,
                          shape: BoxShape.circle,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
            const SizedBox(width: 8),
            // Right column: title / body / meta
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  if (hasTitle) ...[
                    Text(
                      entry.title.trim(),
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.display(
                        18,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                        height: 1.25,
                      ),
                    ),
                    const SizedBox(height: 4),
                    JournalMarkdownBody(
                      entry.body,
                      fontSize: 15.5,
                      color: tokens.mute,
                      lineHeight: 1.45,
                      maxLines: 2,
                    ),
                  ] else ...[
                    if (entry.promptText.isNotEmpty) ...[
                      Text(
                        entry.promptText,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.acct,
                          height: 1.35,
                        ),
                      ),
                      const SizedBox(height: 4),
                    ],
                    JournalMarkdownBody(
                      entry.body,
                      fontSize: 16.5,
                      color: tokens.ink,
                      lineHeight: 1.45,
                      maxLines: 4,
                    ),
                  ],
                  if (metaParts.isNotEmpty || hasAi) ...[
                    const SizedBox(height: 7),
                    Wrap(
                      spacing: 6,
                      runSpacing: 4,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        if (metaParts.isNotEmpty)
                          Text(
                            metaParts.join(' · '),
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                            ),
                          ),
                        if (hasAi) ...[
                          if (metaParts.isNotEmpty)
                            Text(
                              '·',
                              style: HpType.body(
                                14,
                                weight: FontWeight.w500,
                                color: tokens.mute,
                              ),
                            ),
                          Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 7,
                                height: 7,
                                decoration: BoxDecoration(
                                  color: tokens.acc,
                                  shape: BoxShape.circle,
                                ),
                              ),
                              const SizedBox(width: 5),
                              Text(
                                entry.sourceLabel,
                                style: HpType.body(
                                  14,
                                  weight: FontWeight.w500,
                                  color: tokens.mute,
                                ),
                              ),
                            ],
                          ),
                        ],
                      ],
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _JournalSheetRow extends StatelessWidget {
  const _JournalSheetRow({
    super.key,
    required this.label,
    required this.count,
    required this.selected,
    required this.onTap,
    this.dotColor,
    this.onEdit,
    this.editKey,
  });

  final String label;
  final int count;
  final bool selected;
  final VoidCallback onTap;
  final Color? dotColor;
  final VoidCallback? onEdit;
  final Key? editKey;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Container(
      decoration: BoxDecoration(
        color: selected ? tokens.raise : tokens.card,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(
          color: selected ? tokens.raiseBorder : tokens.hairBorder,
        ),
        boxShadow: selected ? tokens.raiseShadows : const [],
      ),
      child: Row(
        children: [
          Expanded(
            child: HpPress(
              minTap: 56,
              selected: selected,
              semanticLabel: '$label, $count entries',
              onTap: onTap,
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 14,
                ),
                child: Row(
                  children: [
                    if (dotColor != null) ...[
                      Container(
                        width: 12,
                        height: 12,
                        decoration: BoxDecoration(
                          color: dotColor,
                          shape: BoxShape.circle,
                        ),
                      ),
                      const SizedBox(width: 12),
                    ],
                    Expanded(
                      child: Text(
                        label,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: tokens.ink,
                        ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      '$count',
                      style: HpType.body(
                        14,
                        weight: FontWeight.w600,
                        color: tokens.mute,
                        tabular: true,
                      ),
                    ),
                    if (selected) ...[
                      const SizedBox(width: 8),
                      HpIcon(HpIconName.check, size: 18, color: tokens.acc),
                    ],
                  ],
                ),
              ),
            ),
          ),
          if (onEdit != null)
            HpPress(
              key: editKey,
              minTap: 48,
              semanticLabel: 'Edit $label',
              onTap: onEdit,
              child: Padding(
                padding: const EdgeInsets.only(right: 12, left: 4),
                child: HpIcon(HpIconName.pen, size: 18, color: tokens.mute),
              ),
            ),
        ],
      ),
    );
  }
}

class _FilterOptionChip extends StatelessWidget {
  const _FilterOptionChip({
    super.key,
    required this.label,
    required this.selected,
    required this.onTap,
    this.tint,
    this.textColor,
    this.dotColor,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;
  final Color? tint;
  final Color? textColor;
  final Color? dotColor;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bg = tint != null
        ? (selected ? tint! : tokens.srf)
        : (selected ? tokens.rev : tokens.srf);
    final fg = textColor != null
        ? (selected ? textColor! : tokens.ink)
        : (selected ? tokens.revi : tokens.ink);
    return HpPress(
      minTap: 48,
      selected: selected,
      semanticLabel: label,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 38),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: selected ? (textColor ?? tokens.rev) : tokens.hairBorder,
            width: selected && tint != null ? 1.5 : 1,
          ),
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
                style: HpType.body(14, weight: FontWeight.w600, color: fg),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// GPU-lightweight hidden-to-reveal animation for the Journal search bar:
/// unveils full-height content cleanly with opacity + subtle glide and
/// unmounts completely when closed so hidden search fields never hold focus.
/// Keeps an identical widget tree structure across `0.0..1.0` so the mounted
/// [TextField] is never disposed when the reveal finishes (which would tear
/// down the IME connection and close the keyboard right after opening it).
class _JournalSearchReveal extends StatelessWidget {
  const _JournalSearchReveal({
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
        final settled = raw >= 0.999 && open;
        final t = settled
            ? 1.0
            : HpCurves.easeSlide.transform(raw.clamp(0.0, 1.0));
        final fade = settled
            ? 1.0
            : Curves.easeOut.transform((raw * 1.25).clamp(0.0, 1.0));
        return ClipRect(
          clipBehavior: settled ? Clip.none : Clip.hardEdge,
          child: Align(
            alignment: Alignment.topCenter,
            heightFactor: t,
            child: FadeTransition(
              opacity: AlwaysStoppedAnimation<double>(fade),
              child: Transform.translate(
                offset: Offset(0, settled ? 0.0 : -6.0 * (1.0 - t)),
                child: inner,
              ),
            ),
          ),
        );
      },
    );
  }
}

/// Reports a leading day group's actual laid-out height so the 10-entry scroll
/// button threshold matches real rendered heights rather than estimates.
class _MeasureDayHeight extends SingleChildRenderObjectWidget {
  const _MeasureDayHeight({required this.onHeight, required super.child});

  final ValueChanged<double> onHeight;

  @override
  RenderObject createRenderObject(BuildContext context) =>
      _RenderMeasureDayHeight(onHeight);

  @override
  void updateRenderObject(
    BuildContext context,
    _RenderMeasureDayHeight renderObject,
  ) {
    renderObject.onHeight = onHeight;
  }
}

class _RenderMeasureDayHeight extends RenderProxyBox {
  _RenderMeasureDayHeight(this.onHeight);

  ValueChanged<double> onHeight;
  double? _lastHeight;

  @override
  void performLayout() {
    super.performLayout();
    final h = child?.size.height;
    if (h != null && (_lastHeight == null || (_lastHeight! - h).abs() >= 1.0)) {
      _lastHeight = h;
      onHeight(h);
    }
  }
}
