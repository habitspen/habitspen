import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../core/models.dart';
import '../data/repository.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// Opens the Habits Pen Journal editor sheet.
/// Returns `'saved'`, `'deleted'`, or `null` if cancelled.
Future<String?> openJournalEditor(BuildContext context, {Journal? journal}) {
  return showHpBottomSheet<String>(
    context: context,
    tall: false,
    guardedDrag: true,
    builder: (_) =>
        _JournalEditorSheet(journal: journal, outerContext: context),
  );
}

class _JournalEditorSheet extends StatefulWidget {
  const _JournalEditorSheet({this.journal, this.outerContext});

  final Journal? journal;
  final BuildContext? outerContext;

  @override
  State<_JournalEditorSheet> createState() => _JournalEditorSheetState();
}

class _JournalEditorSheetState extends State<_JournalEditorSheet> {
  late final TextEditingController _name;
  late String _origName;
  late String _color;
  late String _origColor;

  bool _confirmDelete = false;
  bool _askDiscard = false;
  String? _error;

  bool get _isNew => widget.journal == null;

  @override
  void initState() {
    super.initState();
    final j = widget.journal;
    if (j == null) {
      _origName = '';
      _name = TextEditingController();
      _color = _origColor = 'orange';
    } else {
      _origName = j.name;
      _name = TextEditingController(text: j.name);
      _color = _origColor = hpNormalizeColor(j.color, fallback: 'orange');
    }
  }

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  bool get _dirty {
    if (_isNew) return _name.text.trim().isNotEmpty;
    return _name.text.trim() != _origName.trim() || _color != _origColor;
  }

  bool get _canSave {
    final trimmed = _name.text.trim();
    if (trimmed.isEmpty || hpTextLength(trimmed) > maxJournalNameLength) {
      return false;
    }
    return _dirty;
  }

  void _requestClose() {
    if (_dirty) {
      setState(() => _askDiscard = true);
    } else {
      Navigator.of(context).pop();
    }
  }

  Future<void> _save() async {
    if (!_canSave) return;
    final repo = AppScope.read(context).repository;
    final name = _name.text.trim();
    final toastContext = widget.outerContext ?? context;

    try {
      if (_isNew) {
        repo.addJournal(name, color: _color);
        if (mounted) Navigator.of(context).pop('saved');
        if (toastContext.mounted) showHpToast(toastContext, '$name added');
      } else {
        repo.updateJournal(widget.journal!, name: name, color: _color);
        if (mounted) Navigator.of(context).pop('saved');
        if (toastContext.mounted) showHpToast(toastContext, 'Journal saved');
      }
    } on QuotaReached catch (e) {
      setState(() => _error = e.message);
    } on ArgumentError catch (e) {
      setState(() => _error = '${e.message}');
    }
  }

  void _delete() {
    final journal = widget.journal;
    if (journal == null || journal.isMain) return;
    final repo = AppScope.read(context).repository;
    final toastContext = widget.outerContext ?? context;
    repo.deleteJournal(journal);
    Navigator.of(context).pop('deleted');
    if (toastContext.mounted) {
      showHpToast(toastContext, '${journal.name} deleted');
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final repo = AppScope.of(context).repository;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final journal = widget.journal;
    final entryCount = journal != null ? repo.journalEntryCount(journal) : 0;

    return PopScope(
      canPop: !_confirmDelete && !_askDiscard && !_dirty,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        setState(() {
          if (_confirmDelete) {
            _confirmDelete = false;
          } else if (_askDiscard) {
            _askDiscard = false;
          } else {
            _askDiscard = true;
          }
        });
      },
      child: Stack(
        children: [
          SingleChildScrollView(
            padding: EdgeInsets.fromLTRB(18, 10, 18, 24 + bottomPad),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                HpEditorHeader(
                  title: _isNew ? 'New journal' : 'Edit journal',
                  saveLabel: _isNew ? 'Add' : 'Save',
                  canSave: _canSave,
                  onCancel: _requestClose,
                  onSave: _save,
                ),
                const SizedBox(height: 12),
                if (_error != null) ...[
                  Container(
                    padding: const EdgeInsets.all(12),
                    decoration: BoxDecoration(
                      color: tokens.corb,
                      borderRadius: BorderRadius.circular(14),
                    ),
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
                ],
                HpFieldHeader(
                  label: 'Name',
                  trailing: Text(
                    '${hpTextLength(_name.text)}/$maxJournalNameLength',
                    style: HpType.body(
                      14,
                      weight: FontWeight.w600,
                      color: tokens.mute,
                      tabular: true,
                    ),
                  ),
                ),
                const SizedBox(height: 8),
                HpNameInput(
                  key: const ValueKey('hp-journal-name-field'),
                  controller: _name,
                  hint: 'Journal name',
                  softMax: maxJournalNameLength,
                  hardMax: maxJournalNameLength,
                  onChanged: () => setState(() => _error = null),
                ),
                const SizedBox(height: 16),
                HpColorSwatches(
                  label: 'Colour',
                  value: _color,
                  onChanged: (next) => setState(() => _color = next),
                ),
                if (journal != null) ...[
                  const SizedBox(height: 20),
                  if (journal.isMain)
                    Container(
                      padding: const EdgeInsets.all(14),
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: BorderRadius.circular(18),
                        border: Border.all(color: tokens.hairBorder),
                      ),
                      child: Text(
                        'Your main journal can be renamed but not deleted.',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.4,
                        ),
                      ),
                    )
                  else
                    HpPress(
                      key: const ValueKey('hp-journal-delete-btn'),
                      pressedScale: 0.97,
                      semanticLabel: 'Delete journal',
                      onTap: () => setState(() => _confirmDelete = true),
                      child: Container(
                        height: 48,
                        decoration: BoxDecoration(
                          color: tokens.srf,
                          borderRadius: BorderRadius.circular(24),
                          border: Border.all(
                            color: tokens.del.withValues(alpha: 0.35),
                            width: 1.5,
                          ),
                        ),
                        child: Row(
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                            HpIcon(
                              HpIconName.trash,
                              size: 18,
                              color: tokens.del,
                            ),
                            const SizedBox(width: 8),
                            Text(
                              'Delete journal',
                              style: HpType.body(
                                15,
                                weight: FontWeight.w700,
                                color: tokens.del,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                ],
              ],
            ),
          ),
          if (_confirmDelete && journal != null)
            HpConfirmOverlay(
              title:
                  "Delete '${journal.name}' and its $entryCount ${entryCount == 1 ? 'entry' : 'entries'}?",
              body: 'This deletes the journal and all of its entries from this phone and your synced devices.',
              ctaLabel: 'Delete',
              keepLabel: 'Keep',
              onCancel: () => setState(() => _confirmDelete = false),
              onConfirm: _delete,
            ),
          if (_askDiscard)
            HpDiscardOverlay(
              kind: 'journal',
              onKeep: () => setState(() => _askDiscard = false),
              onDiscard: () => Navigator.of(context).pop(),
            ),
        ],
      ),
    );
  }
}
