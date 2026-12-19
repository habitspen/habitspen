"use client";

import Link from "next/link";
import { useCallback, useMemo, useRef, useState } from "react";
import {
  CircleButton,
  Confirm,
  RaisedButton,
  Segmented,
  Sheet,
  SurfaceButton,
} from "@/components/hp";
import { type Category, type Entry, type Group, type Habit } from "@/lib/api";
import { motionReduced, useMotionChoice } from "@/lib/appearance";
import { useBrowserOnly } from "@/lib/browser";
import { weekdayIndex } from "@/lib/dates";
import {
  habitParts,
  liveGroupId,
  movedGroupIds,
  orderedGroups,
  readFolded,
  type ReorderLine,
  reorderLines,
  reorderResult,
  TILES_FOLDED_KEY,
  writeFolded,
} from "@/lib/groups";
import { currentWeekdays } from "@/lib/habits";
import {
  buildRoutineCreateInput,
  buildRoutineUpdatePatch,
  canSaveHabitDraft,
  canSaveRoutineDraft,
  formatRoutineTimeRange,
  type HabitDraft,
  isHabitDraftDirty,
  isRoutineDraftDirty,
  makeHabitDraft,
  makeRoutineDraft,
  moveItem,
  reorderedHabitIds,
  ringDaysLabel,
  type RoutineDraft,
  routinesSubtitle,
} from "@/lib/habits-editor";
import {
  clockToMins,
  daysText,
  logLabel,
  maskToDays,
  paletteEntry,
  resolveRoutineIcon,
  routineWeekdays,
  timeText,
  WEIGHT_LABEL,
} from "@/lib/hp-days";
import { notifyDone, notifyProblem } from "@/lib/hp-toast";
import { HpIcon as Icon } from "@/lib/icons";
import {
  useArchiveHabit,
  useArrangeHabits,
  useCategories,
  useCreateCategory,
  useCreateGroup,
  useCreateHabit,
  useDay,
  useDeleteCategory,
  useDeleteGroup,
  useDeleteHabit,
  useGroups,
  useHabits,
  useLogEntry,
  useMoveToGroup,
  useRenameGroup,
  useReorderGroups,
  useUpdateCategory,
  useUpdateHabit,
} from "@/lib/queries";
import { habitCategoryIds, inDayOrder } from "@/lib/routine";
import {
  buildTodayRoutines,
  habitIcon,
  type TodayRoutineHabitItem,
} from "@/lib/today-view";
import { useBreakpoint } from "@/lib/use-breakpoint";
import { useMinute, useToday } from "@/lib/use-today";
import {
  DiscardConfirm,
  EditorHeader,
  HabitEditor,
  RoutineEditor,
  saveHabitWithGroup,
} from "./editors";
import {
  GroupHeading,
  type GroupMove,
  GroupNameSheet,
  MoveToGroupSheet,
} from "./group-ui";
import { TodayTimeline } from "./today-timeline";

type Draft =
  | { kind: "habit"; isNew: boolean; d: HabitDraft; orig: HabitDraft }
  | { kind: "routine"; isNew: boolean; d: RoutineDraft; orig: RoutineDraft };

/**
 * /habits — list of habits and routines with an editor.
 * Rendered as ONE React tree across every breakpoint (CSS switches layouts so
 * resizing across 1024px / 1800px never drops open state):
 *   phone (< 1024): Habits | Routines switch, editor in a bottom sheet.
 *   desktop (1024..1799): list on the left, sticky editor panel on the right.
 *   ultra-wide (>= 1800): three columns — Habits, Routines, sticky editor.
 */
export function HabitsScreen({
  initialTab = "habits",
}: {
  initialTab?: "habits" | "routines";
}) {
  useBrowserOnly();
  const bp = useBreakpoint();
  const today = useToday();
  const nowMins = useMinute();
  const motionPref = useMotionChoice();

  const habitsQuery = useHabits();
  const categoriesQuery = useCategories();
  const groupsQuery = useGroups();
  const dayQuery = useDay(today);

  const createHabit = useCreateHabit();
  const updateHabit = useUpdateHabit();
  const archiveHabit = useArchiveHabit();
  const deleteHabit = useDeleteHabit();
  const createCategory = useCreateCategory();
  const updateCategory = useUpdateCategory();
  const deleteCategory = useDeleteCategory();
  const arrangeHabits = useArrangeHabits();
  const createGroup = useCreateGroup();
  const renameGroup = useRenameGroup();
  const deleteGroup = useDeleteGroup();
  const moveToGroup = useMoveToGroup();
  const reorderGroups = useReorderGroups();
  const logEntry = useLogEntry();
  /** Counts editor opens, so each open starts a fresh editor. */
  const [openCount, setOpenCount] = useState(0);

  const [tab, setTab] = useState<"habits" | "routines">(initialTab);
  const [paneSlide, setPaneSlide] = useState<{ seq: number; dir: -1 | 1 }>({
    seq: 0,
    dir: 1,
  });
  const [archOpen, setArchOpen] = useState(false);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [open, setOpen] = useState(false);
  const [confirm, setConfirm] = useState(false);
  // What to do once "Discard unsaved changes?" is answered with Discard.
  const [pending, setPending] = useState<(() => void) | null>(null);
  /** Group mode (pick habits to move) or Reorder mode, at most one (G20). */
  const [mode, setMode] = useState<"browse" | "grouping" | "reordering">(
    "browse",
  );
  const reordering = mode === "reordering";
  const [picked, setPicked] = useState<ReadonlySet<string>>(() => new Set());
  /** Groups folded on Tiles, remembered on this browser (G13). */
  const [folded, setFolded] = useState<ReadonlySet<string>>(() =>
    readFolded(TILES_FOLDED_KEY),
  );
  const [moveOpen, setMoveOpen] = useState(false);
  /** The group name sheet: a new group for [habitIds], or [group] to edit. */
  const [naming, setNaming] = useState<{
    group: Group | null;
    habitIds: string[];
  } | null>(null);

  const habits = useMemo(() => habitsQuery.data ?? [], [habitsQuery.data]);
  const categories = useMemo(
    () => inDayOrder(categoriesQuery.data ?? []),
    [categoriesQuery.data],
  );
  const active = habits.filter((h) => !h.archived_on);
  const archived = habits.filter((h) => Boolean(h.archived_on));
  const groups = useMemo(
    () => orderedGroups(groupsQuery.data ?? []),
    [groupsQuery.data],
  );
  const groupIds = useMemo(() => new Set(groups.map((g) => g.id)), [groups]);

  const todayRoutines = useMemo(
    () =>
      buildTodayRoutines(
        dayQuery.data?.items ?? [],
        categories,
        habits,
        nowMins,
        false,
      ),
    [dayQuery.data?.items, categories, habits, nowMins],
  );
  const completedRoutineIds = useMemo(
    () => new Set(todayRoutines.filter((r) => r.allDone).map((r) => r.id)),
    [todayRoutines],
  );

  const entriesByHabit = useMemo(() => {
    const map = new Map<string, Entry>();
    for (const it of dayQuery.data?.items ?? []) {
      if (it.entry) map.set(it.habit.id, it.entry);
    }
    return map;
  }, [dayQuery.data?.items]);

  const toggleTimelineHabit = useCallback(
    (item: TodayRoutineHabitItem, entry: Entry | null) => {
      if (item.done) {
        logEntry.mutate({ day: today, habitId: item.id, clear: true });
        if (entry?.note?.trim()) {
          notifyDone(`${item.name} cleared`, () =>
            logEntry.mutate({
              day: today,
              habitId: item.id,
              value: entry.value,
              note: entry.note,
            }),
          );
        }
      } else {
        logEntry.mutate({ day: today, habitId: item.id, value: 100 });
      }
    },
    [logEntry, today],
  );

  const routinesOf = (habit: Habit) => {
    const ids = habitCategoryIds(habit);
    return categories.filter((c) => ids.includes(c.id));
  };

  const dirty =
    open &&
    draft !== null &&
    (draft.kind === "habit"
      ? isHabitDraftDirty(draft.d, draft.orig, draft.isNew)
      : isRoutineDraftDirty(draft.d, draft.orig, draft.isNew));

  /** Runs [action] now, or after "Discard unsaved changes?" when there are edits. */
  const guarded = (action: () => void) => {
    if (dirty) {
      setConfirm(false);
      setPending(() => action);
    } else {
      action();
    }
  };

  const showHabit = (h: Habit | null) => {
    const known = groupsQuery.data ? groupIds : undefined;
    const d = makeHabitDraft(h, known);
    setOpenCount((n) => n + 1);
    setDraft({
      kind: "habit",
      isNew: h === null,
      d,
      orig: makeHabitDraft(h, known),
    });
    setOpen(true);
    setConfirm(false);
  };

  const showRoutine = (c: Category | null) => {
    const d = makeRoutineDraft(c, habits);
    setOpenCount((n) => n + 1);
    setDraft({
      kind: "routine",
      isNew: c === null,
      d,
      orig: makeRoutineDraft(c, habits),
    });
    setOpen(true);
    setConfirm(false);
  };

  const isOpen = (kind: "habit" | "routine", id: string | null) =>
    open &&
    draft?.kind === kind &&
    (id === null ? draft.isNew : !draft.isNew && draft.d.id === id);

  // Picking the item already open keeps its edits; anything else asks first.
  const openHabit = (h: Habit | null) => {
    if (isOpen("habit", h?.id ?? null)) return;
    guarded(() => showHabit(h));
  };
  const openRoutine = (c: Category | null) => {
    if (isOpen("routine", c?.id ?? null)) return;
    guarded(() => showRoutine(c));
  };

  const forceClose = useCallback(() => {
    setOpen(false);
    setConfirm(false);
    setPending(null);
  }, []);

  /** Cancel / Close, the backdrop, Escape: asks first when there are edits. */
  const close = () => guarded(forceClose);

  const patchHabit = useCallback((p: Partial<HabitDraft>) => {
    setDraft((x) =>
      x && x.kind === "habit" ? { ...x, d: { ...x.d, ...p } } : x,
    );
  }, []);

  const patchRoutine = useCallback((p: Partial<RoutineDraft>) => {
    setDraft((x) =>
      x && x.kind === "routine" ? { ...x, d: { ...x.d, ...p } } : x,
    );
  }, []);

  const saving =
    createHabit.isPending ||
    updateHabit.isPending ||
    createGroup.isPending ||
    deleteHabit.isPending ||
    createCategory.isPending ||
    updateCategory.isPending ||
    deleteCategory.isPending;

  const canSave =
    draft !== null &&
    (draft.kind === "habit"
      ? canSaveHabitDraft(draft.d, draft.orig, draft.isNew)
      : canSaveRoutineDraft(draft.d, draft.orig, draft.isNew));

  const save = async () => {
    if (!draft || !canSave || saving) return;
    try {
      if (draft.kind === "habit") {
        await saveHabitWithGroup({
          draft: draft.d,
          orig: draft.orig,
          isNew: draft.isNew,
          today,
          createHabit: createHabit.mutateAsync,
          updateHabit: updateHabit.mutateAsync,
          createGroup: createGroup.mutateAsync,
        });
      } else {
        if (draft.isNew) {
          const input = buildRoutineCreateInput(draft.d);
          await createCategory.mutateAsync(input);
          notifyDone(`${input.name} added`);
        } else {
          const changes = buildRoutineUpdatePatch(draft.d, draft.orig);
          await updateCategory.mutateAsync({ id: draft.d.id, ...changes });
          notifyDone("Routine saved");
        }
      }
      setOpen(false);
    } catch (error) {
      notifyProblem(
        draft.isNew ? "Could not add item" : "Could not save changes",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const archiveSeqRef = useRef(0);

  const archive = () => {
    if (!draft || draft.kind !== "habit" || draft.isNew) return;
    const { id } = draft.d;
    // The saved name, not an unsaved edit in the Name box.
    const name = habits.find((h) => h.id === id)?.name ?? draft.orig.name;
    const seq = ++archiveSeqRef.current;
    forceClose();
    archiveHabit
      .mutateAsync({ id, archived_on: today })
      .then(() => {
        if (seq !== archiveSeqRef.current) return;
        notifyDone(`${name} archived`, () => {
          ++archiveSeqRef.current;
          archiveHabit.mutate({ id, archived_on: null });
        });
      })
      .catch(() => {
        /* useArchiveHabit already said it failed */
      });
  };

  const restore = (h: Habit) => {
    const seq = ++archiveSeqRef.current;
    archiveHabit
      .mutateAsync({ id: h.id, archived_on: null })
      .then(() => {
        if (seq !== archiveSeqRef.current) return;
        notifyDone(`${h.name} restored`);
      })
      .catch(() => {
        /* useArchiveHabit already said it failed */
      });
  };

  /**
   * Saves the active habits in [order] with each one's group from [groupOf]
   * (Reorder mode: a habit dragged past a heading joins that group).
   * Archived ones keep their place after them.
   */
  const arrange = (
    order: readonly string[],
    groupOf: Readonly<Record<string, string | null>>,
  ) => {
    const ids = reorderedHabitIds(habits, order);
    const moves = active
      .filter((h) => (groupOf[h.id] ?? null) !== liveGroupId(h, groupIds))
      .map((h) => ({ habitId: h.id, groupId: groupOf[h.id] ?? null }));
    if (moves.length === 0 && ids.join() === habits.map((h) => h.id).join()) {
      return;
    }
    arrangeHabits.mutate({ ids, moves });
  };

  const leaveModes = () => {
    setMode("browse");
    setPicked(new Set());
  };

  const toggleFold = (id: string) => {
    setFolded((prev) => {
      const next = new Set(prev);
      if (!next.delete(id)) next.add(id);
      writeFolded(TILES_FOLDED_KEY, next);
      return next;
    });
  };

  const openGroup = (id: string) => {
    if (folded.has(id)) toggleFold(id);
  };

  const togglePicked = (id: string) => {
    setPicked((prev) => {
      const next = new Set(prev);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  };

  /** "Moved 2 habits to Health" / "Moved 1 habit out of its group". */
  const movedNote = (count: number, group: Group | null) => {
    const what = `${count} ${count === 1 ? "habit" : "habits"}`;
    return group
      ? `Moved ${what} to ${group.name}`
      : `Moved ${what} out of their groups`;
  };

  /** "Move N to a group" (G20): where the picked habits go. */
  const pickMove = async (move: GroupMove) => {
    const ids = active.filter((h) => picked.has(h.id)).map((h) => h.id);
    setMoveOpen(false);
    if (ids.length === 0) return;
    if (move.kind === "new") {
      setNaming({ group: null, habitIds: ids });
      return;
    }
    const group = move.kind === "group" ? move.group : null;
    try {
      await moveToGroup.mutateAsync({
        habit_ids: ids,
        group_id: group?.id ?? null,
      });
      if (group) openGroup(group.id);
      setPicked(new Set());
      notifyDone(movedNote(ids.length, group));
    } catch (error) {
      notifyProblem(
        "The habits were not moved",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  /** The name sheet's Create / Save. */
  const saveGroupName = async (name: string) => {
    if (!naming) return;
    try {
      if (naming.group) {
        await renameGroup.mutateAsync({ id: naming.group.id, name });
      } else {
        const made = await createGroup.mutateAsync({
          name,
          habit_ids: naming.habitIds,
        });
        setPicked(new Set());
        notifyDone(movedNote(naming.habitIds.length, made));
      }
      setNaming(null);
    } catch (error) {
      notifyProblem(
        naming.group ? "The group was not renamed" : "The group was not made",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const removeGroup = async () => {
    const group = naming?.group;
    if (!group) return;
    try {
      await deleteGroup.mutateAsync(group.id);
      setNaming(null);
      notifyDone(`Deleted the group ${group.name}`);
    } catch (error) {
      notifyProblem(
        "The group was not deleted",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const remove = async () => {
    if (!draft || draft.isNew) return;
    const { id } = draft.d;
    const name = draft.orig.name;
    try {
      if (draft.kind === "habit") {
        await deleteHabit.mutateAsync(id);
      } else {
        await deleteCategory.mutateAsync(id);
      }
      setOpen(false);
      setConfirm(false);
      notifyDone(`${name} deleted`);
    } catch (error) {
      notifyProblem(
        draft.kind === "habit"
          ? "Could not delete habit"
          : "Could not delete routine",
        error instanceof Error ? error.message : undefined,
      );
    }
  };

  const selected = (kind: "habit" | "routine", id: string) => isOpen(kind, id);

  const habitSub = `${active.length} active ${active.length === 1 ? "habit" : "habits"}`;
  const routineSub = routinesSubtitle(
    categories,
    nowMins,
    weekdayIndex(today),
    active,
  );
  const routineCountLabel = `${categories.length} ${categories.length === 1 ? "routine" : "routines"}`;

  const loading =
    (!habitsQuery.data && !habitsQuery.error) ||
    (!categoriesQuery.data && !categoriesQuery.error);
  const loadError = habitsQuery.error ?? categoriesQuery.error;
  const reducedMotion =
    motionPref === "reduce" ||
    (typeof document !== "undefined" && motionReduced());

  const addBtn = (label: string, onClick: () => void, extraClass = "") => (
    <RaisedButton
      icon="plus"
      iconSize={18}
      onClick={onClick}
      className={`hp-habits__desk-add ${extraClass}`.trim()}
      style={{ whiteSpace: "nowrap" }}
    >
      {label}
    </RaisedButton>
  );

  const canReorder = active.length >= 2 || groups.length >= 2;

  /** One active habit: opens its editor, or in Group mode picks it. */
  const habitRow = (h: Habit) => {
    const col = paletteEntry(h.color, "blue");
    const rs = routinesOf(h);
    const days = maskToDays(currentWeekdays(h));
    const remMins = clockToMins(h.reminder_time);
    const weight = h.weight === 1 || h.weight === 3 ? h.weight : 2;
    const meta = [
      daysText(days),
      logLabel(h.kind),
      ...rs.map((r) => r.name),
      remMins !== null ? timeText(remMins).replace(" ", "\u00a0") : null,
    ]
      .filter(Boolean)
      .join(" · ");
    const grouping = mode === "grouping";
    const isPicked = grouping && picked.has(h.id);
    return (
      <button
        key={h.id}
        type="button"
        className={`hp-arow hp-tinted hp-press${isPicked ? " is-picked" : ""}`}
        style={
          {
            "--hcl": col.light,
            "--hcd": col.dark,
          } as React.CSSProperties
        }
        data-habit-row={h.id}
        onClick={() => (grouping ? togglePicked(h.id) : openHabit(h))}
        aria-current={(!grouping && selected("habit", h.id)) || undefined}
        aria-pressed={grouping ? isPicked : undefined}
        aria-label={
          grouping
            ? `Select ${h.name}. ${meta}`
            : `Edit ${h.name}. ${meta}. ${WEIGHT_LABEL[weight]} importance`
        }
      >
        <span className="hp-arow__ic" aria-hidden="true">
          <Icon name={habitIcon(h)} size={22} color="var(--c)" />
        </span>
        <span className="hp-arow__tx">
          <b className="hp-arow__name">{h.name}</b>
          <span className="hp-arow__meta">{meta}</span>
        </span>
        {grouping ? (
          <span
            className={`hp-pick-mark${isPicked ? " is-on" : ""}`}
            aria-hidden="true"
          >
            {isPicked && <Icon name="check" size={16} width={3} />}
          </span>
        ) : (
          <>
            <ImportanceDots weight={weight} />
            <Icon name="right" size={18} width={2.2} color="var(--mute)" />
          </>
        )}
      </button>
    );
  };

  const habitList = loading ? (
    <div
      data-slot="skeleton"
      role="status"
      aria-label="Loading"
      className="hp-hl"
    >
      {[0, 1, 2, 3].map((k) => (
        <div
          key={k}
          style={{
            height: 64,
            borderRadius: 20,
            background: "var(--card)",
          }}
        />
      ))}
    </div>
  ) : (
    <div className="hp-hl">
      {/* Under a load error the banner says it all: no "No habits yet". */}
      {!loadError && active.length === 0 && archived.length === 0 && (
        <EmptyHabits
          title="No habits yet"
          text="Add your first habit to start tracking your daily score and streaks."
          onNew={() => openHabit(null)}
        />
      )}
      {!loadError && active.length === 0 && archived.length > 0 && (
        <EmptyHabits
          title="All habits are archived"
          text="Restore one below, or start a new habit."
          onNew={() => openHabit(null)}
        />
      )}
      {active.length > 0 && (
        <div className="hp-habits__reorder-bar">
          <span className="hp-muted" style={{ fontSize: 14, fontWeight: 600 }}>
            {mode === "grouping"
              ? "Select habits to group"
              : reordering
                ? groups.length > 0
                  ? "Drag a habit or a group, or use the arrows. Today follows this order."
                  : "Drag a habit, or use the arrows. Today follows this order."
                : ""}
          </span>
          {mode === "browse" ? (
            <span className="hp-habits__bar-btns">
              <SurfaceButton
                data-group-toggle
                aria-pressed={false}
                aria-label="Group habits"
                icon="checklist"
                iconSize={16}
                onClick={() => {
                  leaveModes();
                  setMode("grouping");
                }}
              >
                Group
              </SurfaceButton>
              {canReorder && (
                <SurfaceButton
                  data-reorder-toggle
                  aria-pressed={false}
                  icon="grip"
                  iconSize={16}
                  onClick={() => {
                    leaveModes();
                    setMode("reordering");
                  }}
                >
                  Reorder
                </SurfaceButton>
              )}
            </span>
          ) : (
            <RaisedButton
              {...(mode === "grouping"
                ? { "data-group-toggle": true }
                : { "data-reorder-toggle": true })}
              aria-pressed={true}
              aria-label={
                mode === "grouping" ? "Done grouping" : "Done reordering"
              }
              icon="check"
              iconSize={16}
              accentCheck
              tilt
              onClick={leaveModes}
            >
              Done
            </RaisedButton>
          )}
        </div>
      )}
      {reordering && canReorder ? (
        <HabitReorderList
          habits={active}
          groups={groups}
          onArrange={arrange}
          onReorderGroups={(ids) => reorderGroups.mutate(ids)}
        />
      ) : (
        habitParts(active, groups).map((part) => {
          const group = part.group;
          if (group === null) return part.habits.map(habitRow);
          return (
            <div
              key={part.key}
              className="hp-hsec-group hp-group-part"
              data-group-part={part.key}
            >
              <GroupHeading
                title={group.name}
                groupId={group.id}
                open={!folded.has(group.id)}
                onToggle={() => toggleFold(group.id)}
                onEdit={
                  mode === "grouping"
                    ? () => setNaming({ group, habitIds: [] })
                    : undefined
                }
              />
              <div
                className={`hp-hsec-body${folded.has(part.key) ? " is-folded" : ""}`}
                inert={folded.has(part.key)}
                aria-hidden={folded.has(part.key) || undefined}
              >
                <div className="hp-hsec-clip">
                  <div className="hp-hl">
                    {part.habits.length === 0 ? (
                      <p
                        className="hp-ahint hp-group-empty"
                        data-group-empty={part.key}
                      >
                        No habits
                      </p>
                    ) : (
                      part.habits.map(habitRow)
                    )}
                  </div>
                </div>
              </div>
            </div>
          );
        })
      )}
      {mode === "grouping" && picked.size > 0 && (
        <button
          type="button"
          className="hp-group-move hp-press"
          data-group-move
          onClick={() => setMoveOpen(true)}
        >
          Move {picked.size} to a group
        </button>
      )}
      {archived.length > 0 && (
        <>
          <button
            type="button"
            aria-expanded={archOpen || active.length === 0}
            onClick={() => setArchOpen((o) => !o)}
            className="hp-fold"
          >
            <Icon
              name="right"
              size={18}
              width={2.2}
              color="var(--mute)"
              style={{
                transform:
                  archOpen || active.length === 0 ? "rotate(90deg)" : "none",
                transition: "transform 0.25s ease",
              }}
            />
            Archived · {archived.length}
          </button>
          {(archOpen || active.length === 0) &&
            archived.map((h) => (
              <div
                key={h.id}
                className="hp-arow hp-arow--archived"
                data-archived-row={h.id}
              >
                {/* Opens its page: full history, notes, Restore and Delete. */}
                <Link
                  href={`/habits/${h.id}`}
                  className="hp-arow__open hp-press"
                  aria-label={`${h.name}, archived. Open its history`}
                >
                  <span className="hp-arow__ic hp-arow__ic--muted">
                    <Icon name={habitIcon(h)} size={20} color="var(--mute)" />
                  </span>
                  <span className="hp-arow__tx">
                    <b className="hp-arow__name hp-muted">{h.name}</b>
                    <span className="hp-arow__meta">
                      History and streaks kept
                    </span>
                  </span>
                </Link>
                <SurfaceButton
                  aria-label={`Restore ${h.name}`}
                  onClick={() => restore(h)}
                  style={{ height: 44 }}
                >
                  Restore
                </SurfaceButton>
              </div>
            ))}
        </>
      )}
    </div>
  );

  const routineList = loading ? (
    <div className="hp-hl">
      {[0, 1, 2].map((k) => (
        <div
          key={k}
          style={{
            height: 64,
            borderRadius: 20,
            background: "var(--card)",
          }}
        />
      ))}
    </div>
  ) : (
    <div className="hp-hl">
      {categories.map((r) => {
        const hs = active.filter((h) => habitCategoryIds(h).includes(r.id));
        const col = paletteEntry(r.color, "gray");
        const hasTime = r.start_time !== null;
        const rMask = routineWeekdays(r);
        const rings = hasTime && rMask > 0 && hs.length > 0;
        const timePart = formatRoutineTimeRange(r.start_time, r.end_time);
        const countPart = `${hs.length} ${hs.length === 1 ? "habit" : "habits"}`;
        const ringLabel = rings
          ? `rings ${ringDaysLabel(rMask)}`
          : rMask === 0
            ? "Muted"
            : "Won’t ring without habits";
        const rIcon = resolveRoutineIcon(r.icon, r.start_time);
        const allDone = completedRoutineIds.has(r.id);
        return (
          <button
            key={r.id}
            type="button"
            className={`hp-arow hp-tinted hp-press${allDone ? " is-full" : ""}`}
            data-completed={allDone ? "true" : undefined}
            onClick={() => openRoutine(r)}
            aria-current={selected("routine", r.id) || undefined}
            aria-label={`Edit ${r.name}, ${timePart}, ${countPart}${hasTime ? `, ${ringLabel}` : ""}${allDone ? ", completed today" : ""}`}
            style={
              {
                "--hcl": col.light,
                "--hcd": col.dark,
              } as React.CSSProperties
            }
          >
            <span className="hp-arow__ic hp-arow__ic--solid" aria-hidden="true">
              <Icon name={rIcon} size={20} color="var(--sxk)" />
            </span>
            <span className="hp-arow__tx">
              <b className="hp-arow__name">{r.name}</b>
              <span className="hp-arow__meta">
                {timePart} · {countPart}
                {hasTime && (
                  <>
                    {" · "}
                    <span data-ring-line>{ringLabel}</span>
                  </>
                )}
              </span>
            </span>
            {allDone && (
              <span className="hp-arow__done" aria-hidden="true">
                <Icon name="check" size={14} width={2.3} />
              </span>
            )}
            <Icon name="right" size={18} width={2.2} color="var(--mute)" />
          </button>
        );
      })}
      <button
        type="button"
        onClick={() => openRoutine(null)}
        className="hp-dashed hp-press"
      >
        <Icon name="plus" size={18} width={2.2} color="var(--mute)" />
        New routine
      </button>
      <p className="hp-ahint" style={{ margin: "4px 6px 0" }}>
        A routine rings once for all its habits, with its own sound and
        vibration. It shows on Today as a Snap Card.
      </p>
    </div>
  );

  const editorBody = draft && (
    <>
      <EditorHeader
        title={
          draft.isNew
            ? draft.kind === "habit"
              ? "New habit"
              : "New routine"
            : draft.kind === "habit"
              ? "Edit habit"
              : "Edit routine"
        }
        saveLabel={draft.isNew ? "Add" : "Save"}
        canSave={canSave}
        busy={saving}
        onSave={() => void save()}
        onClose={close}
        closeLabel={bp === "phone" ? "Cancel" : "Close"}
      />
      <div className="hp-editor__body">
        {draft.kind === "habit" ? (
          <HabitEditor
            // A fresh editor on every open: "More options" starts folded.
            key={openCount}
            d={draft.d}
            set={patchHabit}
            categories={categories}
            groups={groups}
            isNew={draft.isNew}
          />
        ) : (
          <RoutineEditor
            key={openCount}
            d={draft.d}
            set={patchRoutine}
            habits={habits}
            active={open}
          />
        )}
        {!draft.isNew && (
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              gap: 10,
              paddingTop: 12,
              borderTop: "1px solid var(--line)",
            }}
          >
            {draft.kind === "habit" && (
              <>
                <Link
                  href={`/habits/${draft.d.id}`}
                  className="hp-abtn hp-abtn--surface hp-press"
                  style={{ width: "100%" }}
                >
                  <Icon name="stats" size={18} />
                  View history &amp; stats
                </Link>
                <button
                  type="button"
                  onClick={archive}
                  className="hp-abtn hp-abtn--out hp-press"
                  style={{ width: "100%" }}
                >
                  <Icon name="archive" size={18} />
                  Archive habit
                </button>
                <p className="hp-ahint" style={{ textAlign: "center" }}>
                  Hides it from Today. Its history and streaks are kept.
                </p>
              </>
            )}
            <button
              type="button"
              onClick={() => setConfirm(true)}
              className="hp-abtn hp-abtn--ghost"
              style={{ color: "var(--del)", width: "100%" }}
            >
              {draft.kind === "habit" ? "Delete habit" : "Delete routine"}
            </button>
          </div>
        )}
      </div>
      {confirm && (
        <Confirm
          title={`Delete ${draft.d.name}?`}
          cta={draft.kind === "habit" ? "Delete habit" : "Delete routine"}
          keep="Keep it"
          onConfirm={remove}
          onCancel={() => setConfirm(false)}
          body={
            draft.kind === "habit"
              ? "Its logs, notes and streaks are removed from Habits Pen. This can’t be undone. Archive it instead to keep its history."
              : "Its habits stay on Today; they just won’t ring together any more. This can’t be undone."
          }
        />
      )}
      {pending && !confirm && (
        <DiscardConfirm
          kind={draft.kind}
          onKeep={() => setPending(null)}
          onDiscard={() => {
            const run = pending;
            setPending(null);
            run();
          }}
        />
      )}
    </>
  );

  const tabs = (
    <Segmented
      label="Show"
      role="tablist"
      variant="slide"
      height={40}
      value={tab}
      onChange={(t) => {
        if (t !== tab) {
          leaveModes();
          setPaneSlide((s) => ({
            seq: s.seq + 1,
            dir: t === "routines" ? 1 : -1,
          }));
          setTab(t);
        }
      }}
      options={[
        { value: "habits", label: "Habits" },
        { value: "routines", label: "Routines" },
      ]}
    />
  );

  const paneSlideClass =
    !reducedMotion && bp !== "ultra" && paneSlide.seq > 0
      ? paneSlide.dir > 0
        ? "hp-pane-slide-l"
        : "hp-pane-slide-r"
      : undefined;

  return (
    <div className="hp-apage hp-habits" data-tab={tab}>
      <div className="hp-habits__main">
        <div className="hp-habits__bar">
          <div style={{ minWidth: 0 }}>
            <h1 className="hp-h1">
              Tiles<span className="hp-dot">.</span>
            </h1>
            <p
              className="hp-muted hp-habits__sub-std"
              style={{ margin: "6px 0 0", fontSize: 14, fontWeight: 500 }}
            >
              {tab === "habits" ? habitSub : routineSub}
            </p>
            <p
              className="hp-muted hp-habits__sub-ultra"
              style={{ margin: "6px 0 0", fontSize: 14, fontWeight: 500 }}
            >
              Edit what you track and when it rings
            </p>
          </div>

          <CircleButton
            variant="raised"
            size={44}
            icon="plus"
            iconSize={22}
            aria-label={tab === "habits" ? "New habit" : "New routine"}
            onClick={() =>
              tab === "habits" ? openHabit(null) : openRoutine(null)
            }
            className="hp-habits__fab"
          />

          <div className="hp-habits__controls">
            <div className="hp-habits__tabs-wrap">{tabs}</div>
            {addBtn(
              tab === "habits" ? "New habit" : "New routine",
              () => (tab === "habits" ? openHabit(null) : openRoutine(null)),
              "hp-habits__desk-add",
            )}
          </div>
        </div>

        {loadError && (
          <div
            role="alert"
            style={{
              borderRadius: 20,
              background: "var(--corb)",
              boxShadow:
                "inset 0 0 0 1.5px color-mix(in srgb, var(--del) 40%, transparent)",
              color: "var(--del)",
              padding: "16px 20px",
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              gap: 12,
              gridColumn: "1 / -1",
            }}
          >
            <span style={{ fontSize: 15, fontWeight: 600 }}>
              {loadError instanceof Error
                ? loadError.message
                : "Could not load your habits."}
            </span>
            <SurfaceButton
              onClick={() => {
                void habitsQuery.refetch();
                void categoriesQuery.refetch();
              }}
              style={{ color: "var(--del)" }}
            >
              Try again
            </SurfaceButton>
          </div>
        )}

        <section aria-label="Habits" className="hp-col hp-habits__col-h">
          <div className="hp-colhead hp-habits__colhead">
            <div>
              <h2 className="hp-h2">Habits</h2>
              <p className="hp-muted hp-asub">{habitSub}</p>
            </div>
            {addBtn("New habit", () => openHabit(null))}
          </div>
          <div
            key={bp === "ultra" ? "ultra-h" : `habits-${paneSlide.seq}`}
            data-pane-slide={paneSlide.seq > 0 ? "habits" : undefined}
            className={paneSlideClass}
          >
            {habitList}
          </div>
        </section>

        <section aria-label="Routines" className="hp-col hp-habits__col-r">
          <div className="hp-colhead hp-habits__colhead">
            <div>
              <h2 className="hp-h2">Routines</h2>
              <p className="hp-muted hp-asub">{routineCountLabel}</p>
            </div>
            {addBtn("New routine", () => openRoutine(null))}
          </div>
          <div
            key={bp === "ultra" ? "ultra-r" : `routines-${paneSlide.seq}`}
            data-pane-slide={paneSlide.seq > 0 ? "routines" : undefined}
            className={paneSlideClass}
          >
            {routineList}
          </div>
        </section>

        <TodayTimeline
          routines={todayRoutines}
          entriesByHabit={entriesByHabit}
          onToggle={toggleTimelineHabit}
        />
      </div>

      <aside className="hp-editor-panel hp-habits__panel" aria-label="Editor">
        {bp !== "phone" && open && draft ? (
          <div
            className="hp-editor"
            key={`${draft.kind}-${draft.isNew ? "new" : draft.d.id}`}
          >
            {editorBody}
          </div>
        ) : (
          <div className="hp-editor-empty">
            <span
              style={{
                width: 72,
                height: 72,
                borderRadius: 24,
                background: "var(--card)",
                boxShadow: "var(--hair)",
                display: "grid",
                placeItems: "center",
              }}
            >
              <Icon name="pencil" size={30} width={2} color="var(--acct)" />
            </span>
            <h2
              className="hp-display"
              style={{
                margin: 0,
                fontSize: 24,
                fontWeight: 600,
                letterSpacing: -0.5,
              }}
            >
              Pick something to edit
            </h2>
            <p
              className="hp-muted"
              style={{
                margin: 0,
                maxWidth: 300,
                fontSize: 15,
                fontWeight: 500,
                lineHeight: 1.5,
              }}
            >
              Choose a habit or a routine on the left. Changes show in the
              preview before you save.
            </p>
            <div style={{ display: "flex", gap: 10, marginTop: 6 }}>
              <button
                type="button"
                className="hp-abtn hp-abtn--fill hp-press"
                onClick={() => openHabit(null)}
              >
                New habit
              </button>
              <button
                type="button"
                className="hp-abtn hp-abtn--out hp-press"
                onClick={() => openRoutine(null)}
              >
                New routine
              </button>
            </div>
          </div>
        )}
      </aside>

      <Sheet
        open={bp === "phone" && open}
        onClose={close}
        label={
          draft
            ? draft.isNew
              ? draft.kind === "habit"
                ? "New habit"
                : "New routine"
              : draft.kind === "habit"
                ? "Edit habit"
                : "Edit routine"
            : "Editor"
        }
        variant="sheet"
        tall
      >
        {bp === "phone" && draft && (
          <div className="hp-editor">{editorBody}</div>
        )}
      </Sheet>

      <MoveToGroupSheet
        open={moveOpen}
        count={picked.size}
        groups={groups}
        onPick={(move) => void pickMove(move)}
        onClose={() => setMoveOpen(false)}
      />
      <GroupNameSheet
        open={naming !== null}
        group={naming?.group ?? null}
        groups={groups}
        habitCount={
          naming?.group
            ? habits.filter(
                (h) => liveGroupId(h, groupIds) === naming.group?.id,
              ).length
            : 0
        }
        busy={
          createGroup.isPending ||
          renameGroup.isPending ||
          deleteGroup.isPending
        }
        onSave={saveGroupName}
        onDelete={removeGroup}
        onClose={() => setNaming(null)}
      />
    </div>
  );
}

function EmptyHabits({
  title,
  text,
  onNew,
}: {
  title: string;
  text: string;
  onNew: () => void;
}) {
  return (
    <div
      data-empty-habits
      style={{
        borderRadius: 24,
        background: "var(--card)",
        boxShadow: "var(--hair)",
        padding: "28px 20px",
        display: "flex",
        flexDirection: "column",
        alignItems: "center",
        gap: 10,
        textAlign: "center",
      }}
    >
      <span className="hp-display" style={{ fontSize: 20, fontWeight: 600 }}>
        {title}
      </span>
      <span className="hp-muted" style={{ fontSize: 15, fontWeight: 500 }}>
        {text}
      </span>
      <button
        type="button"
        onClick={onNew}
        className="hp-abtn hp-abtn--fill hp-press"
        style={{ marginTop: 4 }}
      >
        <Icon name="plus" size={18} width={2.2} />
        New habit
      </button>
    </div>
  );
}

/** Importance as 1–3 dots (7px circles) with screen-reader text. */
function ImportanceDots({ weight }: { weight: 1 | 2 | 3 }) {
  return (
    <span
      className="hp-imp-dots"
      title={`${WEIGHT_LABEL[weight]} importance`}
      data-importance={weight}
    >
      <span className="sr-only">{WEIGHT_LABEL[weight]} importance</span>
      {[1, 2, 3].map((i) => (
        <i
          key={i}
          aria-hidden="true"
          className={i <= weight ? "is-on" : undefined}
        />
      ))}
    </span>
  );
}

/**
 * The active habits in Reorder mode, in their parts (G23): drag a row by its
 * handle (pointer: mouse, pen or touch), or use the Move up / Move down
 * buttons or the arrow keys on the handle. A habit moved past a group
 * heading joins that group; a dragged heading takes its group's habits with
 * it (they fold under it while it moves). Each finished move saves at once.
 */
function HabitReorderList({
  habits,
  groups,
  onArrange,
  onReorderGroups,
}: {
  habits: readonly Habit[];
  groups: readonly Group[];
  onArrange: (
    order: string[],
    groupOf: Readonly<Record<string, string | null>>,
  ) => void;
  onReorderGroups: (ids: string[]) => void;
}) {
  const lines = reorderLines(habits, groups);
  const ids = lines.map((l) => l.id);
  const byId = new Map(lines.map((l) => [l.id, l]));
  const [drag, setDrag] = useState<{ id: string; order: string[] } | null>(
    null,
  );
  const rows = useRef(new Map<string, HTMLElement>());
  const order = drag?.order ?? ids;
  // While a heading moves, its habits fold under it.
  const draggedGroup =
    drag && byId.get(drag.id)?.kind === "group" ? drag.id : null;
  const tucked = new Set(
    draggedGroup
      ? lines
          .filter(
            (l) => l.kind === "habit" && l.habit.group_id === draggedGroup,
          )
          .map((l) => l.id)
      : [],
  );

  /** Saves [next] (the lines in their new order) after [movedId] moved. */
  const save = (next: readonly string[], movedId: string) => {
    const result = reorderResult(
      next.map((id) => byId.get(id)!).filter(Boolean),
      movedId,
    );
    if (result.kind === "groups") {
      if (result.ids.join() !== groups.map((g) => g.id).join()) {
        onReorderGroups(result.ids);
      }
      return;
    }
    onArrange(result.order, result.groupOf);
  };

  const moveLine = (line: ReorderLine, by: -1 | 1) => {
    if (line.kind === "group") {
      const next = movedGroupIds(groups, line.id, by);
      if (next) onReorderGroups(next);
      return;
    }
    const from = ids.indexOf(line.id);
    const to = from + by;
    if (to < 0 || to >= ids.length) return;
    save(moveItem(ids, from, to), line.id);
  };

  const follow = (clientY: number) => {
    if (!drag) return;
    // The dragged row goes after every other row whose middle is above it.
    let index = 0;
    for (const id of drag.order) {
      if (id === drag.id || tucked.has(id)) continue;
      const el = rows.current.get(id);
      if (!el) continue;
      const box = el.getBoundingClientRect();
      if (clientY > box.top + box.height / 2) index++;
    }
    const visible = drag.order.filter((id) => !tucked.has(id));
    const from = visible.indexOf(drag.id);
    if (index === from) return;
    const moved = moveItem(visible, from, index);
    // Its folded habits stay right after the heading.
    const next = moved.flatMap((id) =>
      id === drag.id ? [id, ...drag.order.filter((x) => tucked.has(x))] : [id],
    );
    setDrag({ id: drag.id, order: next });
  };

  const drop = () => {
    if (!drag) return;
    const final = drag.order;
    setDrag(null);
    if (final.join() !== ids.join()) save(final, drag.id);
  };

  const habitIndex = (id: string) => ids.indexOf(id);
  const groupIndex = (id: string) => groups.findIndex((g) => g.id === id);

  return (
    <ol aria-label="Habit order" className="hp-reorder-list">
      {order.map((id) => {
        const line = byId.get(id);
        if (!line || tucked.has(id)) return null;
        const name = line.kind === "group" ? line.group.name : line.habit.name;
        const isGroup = line.kind === "group";
        const at = isGroup ? groupIndex(id) : habitIndex(id);
        const last = isGroup ? groups.length - 1 : ids.length - 1;
        const col = isGroup ? null : paletteEntry(line.habit.color, "blue");
        return (
          <li
            key={id}
            ref={(el) => {
              if (el) rows.current.set(id, el);
              else rows.current.delete(id);
            }}
            data-reorder-row={isGroup ? undefined : id}
            data-reorder-group={isGroup ? id : undefined}
            className={`hp-reorder-row${isGroup ? " hp-reorder-row--group" : ""}${drag?.id === id ? " is-dragging" : ""}`}
          >
            <button
              type="button"
              className="hp-reorder-handle"
              aria-label={
                isGroup
                  ? `Drag the group ${name}. Arrow keys move it`
                  : `Drag ${name}. Arrow keys move it`
              }
              onPointerDown={(e) => {
                e.currentTarget.setPointerCapture?.(e.pointerId);
                setDrag({ id, order: ids });
              }}
              onPointerMove={(e) => follow(e.clientY)}
              onPointerUp={drop}
              onPointerCancel={() => setDrag(null)}
              onKeyDown={(e) => {
                if (e.key === "ArrowUp" || e.key === "ArrowDown") {
                  e.preventDefault();
                  moveLine(line, e.key === "ArrowUp" ? -1 : 1);
                }
              }}
            >
              <Icon name="grip" size={20} width={3.2} />
            </button>
            {col && line.kind === "habit" && (
              <span
                className="hp-arow__ic hp-tinted"
                style={
                  {
                    "--hcl": col.light,
                    "--hcd": col.dark,
                  } as React.CSSProperties
                }
              >
                <Icon name={habitIcon(line.habit)} size={19} color="var(--c)" />
              </span>
            )}
            <span
              className={isGroup ? "hp-reorder-row__group" : undefined}
              style={{
                flex: 1,
                minWidth: 0,
                fontSize: isGroup ? 14 : 16,
                fontWeight: 700,
                overflow: "hidden",
                textOverflow: "ellipsis",
                whiteSpace: "nowrap",
              }}
            >
              {name}
            </span>
            <button
              type="button"
              className="hp-reorder-move hp-press"
              aria-label={
                isGroup ? `Move the group ${name} up` : `Move ${name} up`
              }
              aria-disabled={at <= 0}
              onClick={() => at > 0 && moveLine(line, -1)}
            >
              <Icon name="up" size={18} width={2.6} />
            </button>
            <button
              type="button"
              className="hp-reorder-move hp-press"
              aria-label={
                isGroup ? `Move the group ${name} down` : `Move ${name} down`
              }
              aria-disabled={at >= last}
              onClick={() => at < last && moveLine(line, 1)}
            >
              <Icon name="down" size={18} width={2.6} />
            </button>
          </li>
        );
      })}
    </ol>
  );
}
