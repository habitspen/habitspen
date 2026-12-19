/// Groups (G5–G27): the name rules, and the habit list split into parts.
library;

import 'models.dart';

/// Why [name] can't be a group's name, in words for people, or null (G16):
/// it needs a name, at most [maxGroupNameLength] characters, not
/// [reservedGroupName], and none of [groups] may have it already, capitals
/// ignored. [renaming] is the group being renamed: its own name is fine.
/// The server's routes say the same (backend/app/routers/groups.py).
String? groupNameIssue(
  String name,
  Iterable<HabitGroup> groups, {
  HabitGroup? renaming,
}) {
  final trimmed = name.trim();
  if (trimmed.isEmpty) return 'Type a name for the group.';
  if (trimmed.runes.length > maxGroupNameLength) {
    return 'A group name can be up to $maxGroupNameLength characters.';
  }
  final folded = trimmed.toLowerCase();
  if (folded == reservedGroupName.toLowerCase()) {
    return '"$reservedGroupName" is used for done habits on Today. '
        'Choose another name.';
  }
  for (final group in groups) {
    if (group.deleted || group.id == renaming?.id) continue;
    if (group.name.trim().toLowerCase() == folded) {
      return 'You already have a group called ${group.name}.';
    }
  }
  return null;
}

/// One part of the habit list: the ungrouped habits ([group] null, shown
/// without a heading), or one group's habits.
class HabitPart {
  const HabitPart(this.group, this.habits);

  final HabitGroup? group;
  final List<Habit> habits;

  /// A stable key for the part ("ungrouped" or the group's id).
  String get key => group?.id ?? ungroupedKey;

  static const ungroupedKey = 'ungrouped';
}

/// The group [habit] is in, if [groupIds] (the live groups) has it; a habit
/// in a group that no longer exists is ungrouped.
String? liveGroupId(Habit habit, Set<String> groupIds) =>
    habit.groupId != null && groupIds.contains(habit.groupId)
    ? habit.groupId
    : null;

/// [habits] (already in Habit order) split into parts (G19): ungrouped ones
/// first, when there are any, then each of [groups] in its order, its habits
/// in Habit order. [keepEmptyGroups]: Tiles shows a group with no habits
/// (G15); Today leaves it out.
List<HabitPart> habitParts(
  Iterable<Habit> habits,
  List<HabitGroup> groups, {
  bool keepEmptyGroups = true,
}) {
  final ids = {for (final g in groups) g.id};
  final ungrouped = <Habit>[];
  final byGroup = <String, List<Habit>>{for (final g in groups) g.id: []};
  for (final habit in habits) {
    final id = liveGroupId(habit, ids);
    (id == null ? ungrouped : byGroup[id]!).add(habit);
  }
  return [
    if (ungrouped.isNotEmpty) HabitPart(null, ungrouped),
    for (final group in groups)
      if (keepEmptyGroups || byGroup[group.id]!.isNotEmpty)
        HabitPart(group, byGroup[group.id]!),
  ];
}
