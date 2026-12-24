import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../data/backup.dart';
import '../data/importers/importers.dart';
import 'hp_controls.dart';
import 'hp_theme.dart';

/// Opens the data import sheet (JSON backup, CSV, or Loop Habit Tracker).
Future<void> openImportSheet(BuildContext context) async {
  final app = AppScope.read(context);
  ImportPreview? preview;
  try {
    preview = await app.pickImport();
  } on BackupRefused catch (e) {
    if (context.mounted) showHpToast(context, e.message, isError: true);
    return;
  } catch (e) {
    if (context.mounted) {
      showHpToast(context, 'Could not read that file.', isError: true);
    }
    return;
  }
  if (preview == null || !context.mounted) return;
  await showHpBottomSheet<void>(
    context: context,
    tall: false,
    builder: (_) =>
        _ImportPreviewSheet(preview: preview!, outerContext: context),
  );
}

class _ImportPreviewSheet extends StatefulWidget {
  const _ImportPreviewSheet({
    required this.preview,
    required this.outerContext,
  });

  final ImportPreview preview;
  final BuildContext outerContext;

  @override
  State<_ImportPreviewSheet> createState() => _ImportPreviewSheetState();
}

class _ImportPreviewSheetState extends State<_ImportPreviewSheet> {
  ImportMode _mode = ImportMode.merge;
  bool _confirmReplace = false;
  bool _busy = false;
  String? _error;

  Future<void> _run() async {
    if (_busy) return;
    if (_mode == ImportMode.replace && !_confirmReplace) {
      setState(() => _confirmReplace = true);
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    final app = AppScope.read(context);
    try {
      await app.applyImport(widget.preview, _mode);
      if (mounted) Navigator.of(context).pop();
      if (widget.outerContext.mounted) {
        showHpToast(widget.outerContext, 'Import complete.');
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = '$e';
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final c = widget.preview.contents;
    final bottomPad = MediaQuery.paddingOf(context).bottom;

    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(20, 14, 20, 24 + bottomPad),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            'Import ${widget.preview.sourceLabel}',
            style: HpType.display(
              24,
              weight: FontWeight.w600,
              color: tokens.ink,
              letterSpacing: -0.5,
            ),
          ),
          const SizedBox(height: 8),
          Text(
            '${c.categories.length} routines · ${c.habits.length} habits · '
            '${c.entries.length} check-ins · ${c.journals.length} journals · '
            '${c.journalEntries.length} journal entries',
            style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
          ),
          if (widget.preview.warnings.isNotEmpty) ...[
            const SizedBox(height: 6),
            Text(
              '${widget.preview.warnings.length} row(s) skipped due to missing or invalid fields.',
              style: HpType.body(
                13,
                weight: FontWeight.w500,
                color: tokens.mute,
              ),
            ),
          ],
          const SizedBox(height: 16),
          HpSegmented<ImportMode>(
            value: _mode,
            options: const [
              HpSegmentOption(
                value: ImportMode.merge,
                semanticLabel: 'Merge with existing data',
                child: Text('Merge'),
              ),
              HpSegmentOption(
                value: ImportMode.replace,
                semanticLabel: 'Replace all existing data',
                child: Text('Replace all'),
              ),
            ],
            onChanged: (next) {
              if (_busy) return;
              setState(() {
                _mode = next;
                _confirmReplace = false;
              });
            },
          ),
          const SizedBox(height: 10),
          Text(
            _mode == ImportMode.merge
                ? 'Keeps your existing habits, logs, and journal entries and adds the imported items.'
                : 'Erases your current habits, logs, and journal entries and replaces them with this file.',
            style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
          ),
          if (_confirmReplace) ...[
            const SizedBox(height: 12),
            Text(
              'Tap "Confirm replace" to permanently overwrite your current data.',
              style: HpType.body(
                14,
                weight: FontWeight.w600,
                color: tokens.del,
              ),
            ),
          ],
          if (_error != null) ...[
            const SizedBox(height: 12),
            Text(
              _error!,
              style: HpType.body(
                14,
                weight: FontWeight.w600,
                color: tokens.del,
              ),
            ),
          ],
          const SizedBox(height: 18),
          Row(
            children: [
              Expanded(
                child: HpPillButton(
                  label: 'Cancel',
                  variant: HpPillVariant.surface,
                  onTap: _busy ? null : () => Navigator.of(context).pop(),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: HpPillButton(
                  label: _busy
                      ? 'Importing…'
                      : _confirmReplace
                      ? 'Confirm replace'
                      : 'Import',
                  variant: HpPillVariant.accent,
                  onTap: _busy ? null : _run,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
