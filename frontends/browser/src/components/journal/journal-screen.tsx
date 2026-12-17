"use client";

import Link from "next/link";
import {
  type CSSProperties,
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
} from "react";
import { CircleButton, Sheet } from "@/components/hp";
import type {
  Category,
  Habit,
  Journal,
  JournalEntry,
  JournalMood,
} from "@/lib/api";
import { motionReduced, useMotionChoice } from "@/lib/appearance";
import { useBrowserOnly } from "@/lib/browser";
import { isDayString } from "@/lib/dates";
import { paletteEntry } from "@/lib/hp-days";
import { notifyProblem, showHpToast } from "@/lib/hp-toast";
import { Icon } from "@/lib/icons";
import {
  allEntryTags,
  dayScoreSummary,
  defaultJournalIdFor,
  filterJournalEntries,
  formatQuietTime,
  formatSheetTime,
  groupJournalEntries,
  JOURNAL_MOODS,
  journalDayLabel,
  legacyTagsNotInBody,
  moodMeta,
  sortJournals,
} from "@/lib/journal-view";
import {
  statsRange,
  useCategories,
  useDeleteJournalEntry,
  useHabits,
  useJournalEntries,
  useJournals,
  useScores,
} from "@/lib/queries";
import { inDayOrder } from "@/lib/routine";
import { useToday } from "@/lib/use-today";
import { JournalComposerSheet } from "./journal-composer";
import { JournalEditorSheet } from "./journal-editor-sheet";
import { MarkdownBody } from "./markdown-body";

function tintStyle(
  colorKey: string | null | undefined,
  fallback: "blue" | "orange" | "gray",
): CSSProperties {
  const pal = paletteEntry(colorKey, fallback);
  return {
    "--hcl": pal.light,
    "--hcd": pal.dark,
  } as CSSProperties;
}

export function QuietEntryRow({
  entry,
  habit,
  category,
  journal = null,
  showJournal = false,
  onOpen,
}: {
  entry: JournalEntry;
  habit: Habit | null;
  category: Category | null;
  journal?: Journal | null;
  showJournal?: boolean;
  onOpen: (entry: JournalEntry) => void;
}) {
  const mood = moodMeta(entry.mood);
  const title = entry.title?.trim() ?? "";
  const hasTitle = title.length > 0;
  const linkName = habit?.name ?? category?.name ?? null;
  const legacyTags = useMemo(() => legacyTagsNotInBody(entry), [entry]);
  const hasSource = entry.source_label.trim().length > 0;
  const showJournalName = Boolean(showJournal && journal && !journal.is_main);

  const metaItems: Array<{ key: string; label: string; isAi?: boolean }> = [];
  if (mood) metaItems.push({ key: "mood", label: mood.label });
  if (linkName) metaItems.push({ key: "link", label: linkName });
  for (const t of legacyTags) {
    metaItems.push({ key: `tag-${t}`, label: `#${t}` });
  }
  if (showJournalName && journal) {
    metaItems.push({ key: "journal", label: journal.name });
  }
  if (hasSource) {
    metaItems.push({
      key: "source",
      label: entry.source_label,
      isAi: true,
    });
  }

  return (
    <button type="button" onClick={() => onOpen(entry)} className="hp-qe">
      <span className="hp-qe__tm">
        <span>{formatQuietTime(entry.entry_at)}</span>
        {mood && (
          <span
            className="hp-qe__mdot"
            style={{ background: mood.color }}
            title={mood.label}
            aria-label={`Mood: ${mood.label}`}
          />
        )}
      </span>
      <span className="hp-qe__main">
        {hasTitle && <span className="hp-qe__title">{title}</span>}
        <span className={`hp-qe__tx${hasTitle ? " is-sub" : ""}`}>
          {!hasTitle && entry.prompt_text && (
            <span className="hp-qe__prompt">{entry.prompt_text} </span>
          )}
          <MarkdownBody text={entry.body} className="hp-qe__md" />
        </span>
        {metaItems.length > 0 && (
          <span className="hp-qe__meta">
            {metaItems.map((item, idx) => (
              <span key={item.key} className="hp-qe__meta-item">
                {idx > 0 && <span aria-hidden="true">· </span>}
                {item.isAi && <span className="hp-ai-dot" aria-hidden="true" />}
                <span>{item.label}</span>
              </span>
            ))}
          </span>
        )}
      </span>
    </button>
  );
}

export function JournalScreen() {
  useBrowserOnly();
  const today = useToday();
  const motionPref = useMotionChoice();

  const [searchOpen, setSearchOpen] = useState(false);
  const [searchInput, setSearchInput] = useState("");
  const [debouncedQ, setDebouncedQ] = useState("");
  const [moodFilter, setMoodFilter] = useState<JournalMood | null>(null);
  const [tagFilter, setTagFilter] = useState<string | null>(null);
  const [linkFilter, setLinkFilter] = useState<string>("");
  const [dayFilter, setDayFilter] = useState<string | null>(null);

  const [selectedJournalId, setSelectedJournalId] = useState<string | null>(
    null,
  );
  const [journalsSheetOpen, setJournalsSheetOpen] = useState(false);
  const [filterSheetOpen, setFilterSheetOpen] = useState(false);
  const [journalEditor, setJournalEditor] = useState<{
    open: boolean;
    journal: Journal | null;
  }>({ open: false, journal: null });

  const [viewingEntryId, setViewingEntryId] = useState<string | null>(null);
  const [composerOpen, setComposerOpen] = useState(() => {
    if (typeof window === "undefined") return false;
    return new URLSearchParams(window.location.search).get("compose") === "1";
  });
  const [composerDay, setComposerDay] = useState<string | null>(() => {
    if (typeof window === "undefined") return null;
    const params = new URLSearchParams(window.location.search);
    if (params.get("compose") !== "1") return null;
    const paramDay = params.get("day");
    return paramDay && isDayString(paramDay) && paramDay <= today
      ? paramDay
      : today;
  });
  const [editingEntry, setEditingEntry] = useState<JournalEntry | null>(null);

  const [pendingDeletes, setPendingDeletes] = useState<string[]>([]);
  const committedDeletesRef = useRef(new Set<string>());
  const pendingDeletesRef = useRef<string[]>([]);

  useEffect(() => {
    pendingDeletesRef.current = pendingDeletes;
  }, [pendingDeletes]);

  useEffect(() => {
    const id = window.setTimeout(() => {
      setDebouncedQ(searchInput.trim());
    }, 220);
    return () => window.clearTimeout(id);
  }, [searchInput]);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    if (params.get("compose") === "1") {
      window.history.replaceState(null, "", window.location.pathname);
    }
  }, []);

  const filterHabitId = linkFilter.startsWith("habit:")
    ? linkFilter.slice(6)
    : null;
  const filterCategoryId = linkFilter.startsWith("category:")
    ? linkFilter.slice(9)
    : null;

  const journalsQuery = useJournals();
  const sortedJournals = useMemo(
    () => sortJournals(journalsQuery.data ?? []),
    [journalsQuery.data],
  );
  const journalById = useMemo(
    () => new Map(sortedJournals.map((j) => [j.id, j])),
    [sortedJournals],
  );
  const activeSelectedJournalId =
    selectedJournalId && journalById.has(selectedJournalId)
      ? selectedJournalId
      : null;
  const selectedJournal = activeSelectedJournalId
    ? (journalById.get(activeSelectedJournalId) ?? null)
    : null;
  const defaultJournalId = useMemo(
    () => defaultJournalIdFor(sortedJournals, activeSelectedJournalId),
    [activeSelectedJournalId, sortedJournals],
  );

  const journalQuery = useJournalEntries({
    q: debouncedQ || undefined,
    mood: moodFilter,
    tag: tagFilter,
    habit_id: filterHabitId,
    category_id: filterCategoryId,
    journal_id: activeSelectedJournalId,
    start: dayFilter,
    end: dayFilter,
    limit: 200,
  });
  const allEntriesQuery = useJournalEntries({ limit: 200 });
  const habitsQuery = useHabits();
  const categoriesQuery = useCategories();
  const [scoreStart, scoreEnd] = useMemo(() => statsRange(today), [today]);
  const scoresQuery = useScores(scoreStart, scoreEnd);
  const deleteEntry = useDeleteJournalEntry();
  const deleteMutateRef = useRef(deleteEntry.mutateAsync);

  useEffect(() => {
    deleteMutateRef.current = deleteEntry.mutateAsync;
  }, [deleteEntry.mutateAsync]);

  const commitDelete = useCallback(async (id: string) => {
    if (committedDeletesRef.current.has(id)) return;
    committedDeletesRef.current.add(id);
    try {
      await deleteMutateRef.current(id);
    } catch (err) {
      committedDeletesRef.current.delete(id);
      setPendingDeletes((cur) => cur.filter((x) => x !== id));
      notifyProblem(
        "Could not delete entry",
        err instanceof Error ? err.message : undefined,
      );
    }
  }, []);

  useEffect(() => {
    const committed = committedDeletesRef.current;
    return () => {
      for (const id of pendingDeletesRef.current) {
        if (!committed.has(id)) {
          void commitDelete(id);
        }
      }
    };
  }, [commitDelete]);

  const pendingSet = useMemo(() => new Set(pendingDeletes), [pendingDeletes]);

  const habits = useMemo(() => habitsQuery.data ?? [], [habitsQuery.data]);
  const categories = useMemo(
    () => categoriesQuery.data ?? [],
    [categoriesQuery.data],
  );
  const activeHabits = useMemo(
    () => habits.filter((h) => !h.archived_on),
    [habits],
  );
  const orderedCategories = useMemo(
    () => inDayOrder([...categories]),
    [categories],
  );

  const habitById = useMemo(
    () => new Map(habits.map((h) => [h.id, h])),
    [habits],
  );
  const categoryById = useMemo(
    () => new Map(categories.map((c) => [c.id, c])),
    [categories],
  );
  const scoresByDay = useMemo(
    () => new Map((scoresQuery.data ?? []).map((p) => [p.day, p])),
    [scoresQuery.data],
  );

  const allLiveEntries = useMemo(
    () =>
      (allEntriesQuery.data?.items ?? []).filter(
        (e) => !e.deleted && !pendingSet.has(e.id),
      ),
    [allEntriesQuery.data?.items, pendingSet],
  );

  const journalEntryCounts = useMemo(() => {
    const counts = new Map<string, number>();
    for (const item of allLiveEntries) {
      const jid = item.journal_id ?? defaultJournalId;
      if (jid) counts.set(jid, (counts.get(jid) ?? 0) + 1);
    }
    return counts;
  }, [allLiveEntries, defaultJournalId]);

  const existingTags = useMemo(() => {
    const set = new Set<string>(
      allEntriesQuery.data?.tags ?? journalQuery.data?.tags ?? [],
    );
    for (const item of allLiveEntries) {
      for (const t of allEntryTags(item)) set.add(t);
    }
    return [...set];
  }, [allEntriesQuery.data?.tags, allLiveEntries, journalQuery.data?.tags]);

  const visibleEntries = useMemo(() => {
    const raw = (journalQuery.data?.items ?? []).filter(
      (e) => !e.deleted && !pendingSet.has(e.id),
    );
    const trimmed = searchInput.trim();
    if (
      trimmed ||
      moodFilter ||
      tagFilter ||
      filterHabitId ||
      filterCategoryId ||
      dayFilter
    ) {
      return filterJournalEntries(raw, {
        q: trimmed,
        mood: moodFilter,
        tag: tagFilter,
        habitId: filterHabitId,
        categoryId: filterCategoryId,
        day: dayFilter,
      });
    }
    return raw;
  }, [
    dayFilter,
    filterCategoryId,
    filterHabitId,
    journalQuery.data?.items,
    moodFilter,
    pendingSet,
    searchInput,
    tagFilter,
  ]);

  const groups = useMemo(
    () => groupJournalEntries(visibleEntries),
    [visibleEntries],
  );

  // Single right-side jump button shown only when > 20 entries exist and the
  // page scrolls, flipping cleanly between Scroll to bottom and Scroll to top.
  const hasEnoughEntries = visibleEntries.length > 20;
  const [scrollNav, setScrollNav] = useState<{
    visible: boolean;
    goUp: boolean;
  }>({ visible: false, goUp: false });
  const scrollStateRef = useRef<{
    lastY: number | null;
    dirDelta: number;
    programmaticUntil: number;
  }>({ lastY: null, dirDelta: 0, programmaticUntil: 0 });

  useEffect(() => {
    if (!hasEnoughEntries) {
      scrollStateRef.current.lastY = null;
      scrollStateRef.current.dirDelta = 0;
      const frame = window.requestAnimationFrame(() => {
        setScrollNav((prev) =>
          prev.visible || prev.goUp ? { visible: false, goUp: false } : prev,
        );
      });
      return () => window.cancelAnimationFrame(frame);
    }

    const syncScroll = () => {
      const doc = document.documentElement;
      const maxScroll = Math.max(0, doc.scrollHeight - window.innerHeight);
      const scrollable = maxScroll > 24;
      const y = Math.max(0, window.scrollY);
      const st = scrollStateRef.current;

      setScrollNav((prev) => {
        let goUp = prev.goUp;
        if (y <= 8) {
          goUp = false;
          st.dirDelta = 0;
        } else if (y >= maxScroll - 8) {
          goUp = true;
          st.dirDelta = 0;
        } else if (Date.now() > st.programmaticUntil && st.lastY !== null) {
          const delta = y - st.lastY;
          if (delta !== 0) {
            if (
              (st.dirDelta > 0 && delta < 0) ||
              (st.dirDelta < 0 && delta > 0)
            ) {
              st.dirDelta = 0;
            }
            st.dirDelta += delta;
            if (st.dirDelta >= 6) {
              goUp = false;
              st.dirDelta = 0;
            } else if (st.dirDelta <= -6) {
              goUp = true;
              st.dirDelta = 0;
            }
          }
        }
        st.lastY = y;
        const visible = hasEnoughEntries && scrollable;
        if (prev.visible === visible && prev.goUp === goUp) return prev;
        return { visible, goUp };
      });
    };

    const rafId = window.requestAnimationFrame(syncScroll);
    window.addEventListener("scroll", syncScroll, { passive: true });
    window.addEventListener("resize", syncScroll, { passive: true });
    return () => {
      window.cancelAnimationFrame(rafId);
      window.removeEventListener("scroll", syncScroll);
      window.removeEventListener("resize", syncScroll);
    };
  }, [hasEnoughEntries, visibleEntries.length]);

  const handleJumpEdge = () => {
    const toTop = scrollNav.goUp;
    const doc = document.documentElement;
    const targetTop = toTop
      ? 0
      : Math.max(0, doc.scrollHeight - window.innerHeight);
    const instant =
      motionPref === "reduce" ||
      (typeof document !== "undefined" && motionReduced());
    scrollStateRef.current.programmaticUntil =
      Date.now() + (instant ? 120 : 650);
    scrollStateRef.current.dirDelta = 0;
    scrollStateRef.current.lastY = targetTop;
    setScrollNav((prev) => ({ ...prev, goUp: !toTop }));
    window.scrollTo({
      top: targetTop,
      behavior: instant ? "auto" : "smooth",
    });
  };

  const viewingEntry = useMemo(
    () =>
      viewingEntryId
        ? (visibleEntries.find((e) => e.id === viewingEntryId) ??
          allLiveEntries.find((e) => e.id === viewingEntryId) ??
          null)
        : null,
    [allLiveEntries, viewingEntryId, visibleEntries],
  );

  const hasFilterChips = Boolean(
    moodFilter || tagFilter || linkFilter || dayFilter,
  );
  const hasAnyFilter = Boolean(
    debouncedQ || searchInput.trim() || hasFilterChips,
  );

  const clearFilters = () => {
    setSearchInput("");
    setDebouncedQ("");
    setMoodFilter(null);
    setTagFilter(null);
    setLinkFilter("");
    setDayFilter(null);
  };

  const handleInstantDelete = (entry: JournalEntry) => {
    const id = entry.id;
    setViewingEntryId(null);
    setPendingDeletes((cur) => (cur.includes(id) ? cur : [...cur, id]));
    showHpToast("Entry deleted", {
      ms: 4500,
      undo: () => {
        setPendingDeletes((cur) => cur.filter((x) => x !== id));
      },
      onDismiss: (reason) => {
        if (reason !== "undo") {
          void commitDelete(id);
        }
      },
    });
  };

  const headerTitle =
    selectedJournal && !selectedJournal.is_main
      ? selectedJournal.name
      : selectedJournal && selectedJournal.name !== "Journal"
        ? selectedJournal.name
        : "Journal";
  const subLabel = selectedJournal ? selectedJournal.name : "All journals";
  const entryCountText = `${visibleEntries.length} ${visibleEntries.length === 1 ? "entry" : "entries"}`;

  const selectedLinkName = useMemo(() => {
    if (filterHabitId) return habitById.get(filterHabitId)?.name ?? null;
    if (filterCategoryId)
      return categoryById.get(filterCategoryId)?.name ?? null;
    return null;
  }, [categoryById, filterCategoryId, filterHabitId, habitById]);

  const viewMood = viewingEntry ? moodMeta(viewingEntry.mood) : null;
  const viewJournal = viewingEntry?.journal_id
    ? (journalById.get(viewingEntry.journal_id) ?? null)
    : (sortedJournals[0] ?? null);
  const viewHabit = viewingEntry?.habit_id
    ? (habitById.get(viewingEntry.habit_id) ?? null)
    : null;
  const viewCategory = viewingEntry?.category_id
    ? (categoryById.get(viewingEntry.category_id) ?? null)
    : null;
  const viewTags = viewingEntry ? allEntryTags(viewingEntry) : [];

  return (
    <div className="hp-apage hp-j">
      <div className="hp-j-col">
        <header className="hp-j-head">
          <div className="hp-j-head__left">
            <button
              type="button"
              onClick={() => setJournalsSheetOpen(true)}
              aria-label={`Switch journal, currently ${subLabel}`}
              className="hp-jt hp-press-btn"
            >
              <span>
                {headerTitle}
                <i className="hp-jt__dot">.</i>
              </span>
              <Icon name="down" size={22} />
            </button>
            <div className="hp-j-sub">
              {subLabel} · {entryCountText}
            </div>
          </div>

          <div className="hp-j-head__actions">
            <CircleButton
              variant="surface"
              icon="search"
              iconSize={20}
              active={searchOpen || searchInput.trim().length > 0}
              aria-label="Search"
              aria-expanded={searchOpen}
              onClick={() => {
                setSearchOpen((v) => {
                  if (v) {
                    setSearchInput("");
                    setDebouncedQ("");
                  }
                  return !v;
                });
              }}
            />
            <CircleButton
              variant="surface"
              icon="filter"
              iconSize={20}
              active={hasFilterChips}
              aria-label="Filter"
              aria-expanded={filterSheetOpen}
              onClick={() => setFilterSheetOpen(true)}
            />
          </div>
        </header>

        {searchOpen && (
          <div className="hp-j-srch">
            <Icon name="search" size={18} color="var(--mute)" />
            <label htmlFor="hp-journal-search" className="hp-sr">
              Search journal entries
            </label>
            <input
              id="hp-journal-search"
              type="search"
              placeholder="Search words or #tags"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              autoFocus
            />
            {searchInput && (
              <button
                type="button"
                aria-label="Clear search"
                onClick={() => {
                  setSearchInput("");
                  setDebouncedQ("");
                }}
                className="hp-j-srch__clear hp-hit"
              >
                <Icon name="close" size={16} />
              </button>
            )}
          </div>
        )}

        {hasFilterChips && (
          <div className="hp-j-fl" role="region" aria-label="Active filters">
            {moodFilter && (
              <button
                type="button"
                onClick={() => setMoodFilter(null)}
                className="hp-j-chip is-on hp-press-btn"
              >
                <span>{moodMeta(moodFilter)?.label ?? moodFilter}</span>
                <Icon name="close" size={14} />
              </button>
            )}
            {tagFilter && (
              <button
                type="button"
                onClick={() => setTagFilter(null)}
                className="hp-j-chip is-on hp-press-btn"
              >
                <span>#{tagFilter}</span>
                <Icon name="close" size={14} />
              </button>
            )}
            {selectedLinkName && (
              <button
                type="button"
                onClick={() => setLinkFilter("")}
                className="hp-j-chip is-on hp-press-btn"
              >
                <span>{selectedLinkName}</span>
                <Icon name="close" size={14} />
              </button>
            )}
            {dayFilter && (
              <button
                type="button"
                onClick={() => setDayFilter(null)}
                className="hp-j-chip is-on hp-press-btn"
              >
                <span>{journalDayLabel(dayFilter, today)}</span>
                <Icon name="close" size={14} />
              </button>
            )}
          </div>
        )}

        <button
          type="button"
          onClick={() => {
            setEditingEntry(null);
            setComposerDay(dayFilter ?? today);
            setComposerOpen(true);
          }}
          className="hp-j-write hp-press-btn"
        >
          <Icon name="pen" size={18} />
          <span>What&apos;s on your mind today?</span>
        </button>

        {journalQuery.isPending ? (
          <div className="hp-j-skels" role="status" aria-label="Loading">
            {[0, 1, 2].map((k) => (
              <div key={k} className="hp-j-skel" />
            ))}
          </div>
        ) : journalQuery.error ? (
          <div role="alert" className="hp-j-empty">
            <p className="hp-err" style={{ margin: 0 }}>
              {journalQuery.error instanceof Error
                ? journalQuery.error.message
                : "Could not load journal entries."}
            </p>
            <button
              type="button"
              onClick={() => void journalQuery.refetch()}
              className="hp-fw__save hp-press-btn"
            >
              Try again
            </button>
          </div>
        ) : groups.length === 0 ? (
          <div className="hp-j-empty">
            <strong>
              {hasAnyFilter ? "No matches" : "Your journal is empty"}
            </strong>
            <p>
              {hasAnyFilter
                ? "Try clearing a filter or searching for a different word."
                : "Write a quick reflection, tag your mood, or link an entry to a habit."}
            </p>
            {hasAnyFilter ? (
              <button
                type="button"
                onClick={clearFilters}
                className="hp-j-chip hp-press-btn"
              >
                Clear filters
              </button>
            ) : (
              <button
                type="button"
                onClick={() => {
                  setEditingEntry(null);
                  setComposerDay(dayFilter ?? today);
                  setComposerOpen(true);
                }}
                className="hp-fw__save hp-press-btn"
              >
                Write first entry
              </button>
            )}
          </div>
        ) : (
          <div className="hp-j-feed">
            {groups.map((group) => {
              const scoreText = dayScoreSummary(scoresByDay.get(group.day));
              const dayTitle = journalDayLabel(group.day, today);
              return (
                <section
                  key={group.day}
                  aria-label={dayTitle}
                  className="hp-j-group"
                >
                  <div className="hp-j-dh">
                    <h2>{dayTitle}</h2>
                    {scoreText && <span>{scoreText}</span>}
                  </div>
                  <div className="hp-j-rows">
                    {group.entries.map((entry) => (
                      <QuietEntryRow
                        key={entry.id}
                        entry={entry}
                        habit={
                          entry.habit_id
                            ? (habitById.get(entry.habit_id) ?? null)
                            : null
                        }
                        category={
                          entry.category_id
                            ? (categoryById.get(entry.category_id) ?? null)
                            : null
                        }
                        journal={
                          entry.journal_id
                            ? (journalById.get(entry.journal_id) ?? null)
                            : null
                        }
                        showJournal={activeSelectedJournalId === null}
                        onOpen={(item) => setViewingEntryId(item.id)}
                      />
                    ))}
                  </div>
                </section>
              );
            })}
          </div>
        )}
      </div>

      {scrollNav.visible && (
        <button
          type="button"
          className="hp-j-jump hp-press-btn"
          aria-label={scrollNav.goUp ? "Scroll to top" : "Scroll to bottom"}
          title={scrollNav.goUp ? "Scroll to top" : "Scroll to bottom"}
          onClick={handleJumpEdge}
        >
          <span
            className={`hp-j-jump__ic${scrollNav.goUp ? " is-up" : ""}`}
            aria-hidden="true"
          >
            <Icon name="down" size={20} width={2.2} />
          </span>
        </button>
      )}

      <button
        type="button"
        aria-label="New entry"
        onClick={() => {
          setEditingEntry(null);
          setComposerDay(dayFilter ?? today);
          setComposerOpen(true);
        }}
        className="hp-addb hp-j-fab"
      >
        <Icon name="pen" size={24} />
      </button>

      <Sheet
        open={Boolean(viewingEntry)}
        onClose={() => setViewingEntryId(null)}
        label="Journal entry"
        tall
        flush
      >
        {viewingEntry && (
          <div className="hp-j-entry-sheet">
            <div className="hp-j-sh__h">
              <button
                type="button"
                onClick={() => setViewingEntryId(null)}
                className="hp-j-sh__lnk hp-press-btn"
              >
                Close
              </button>
              <span className="hp-j-sh__ttl">
                {journalDayLabel(viewingEntry.day, today)} ·{" "}
                {formatSheetTime(viewingEntry.entry_at)}
              </span>
              <div className="hp-j-sh__btns">
                <CircleButton
                  variant="surface"
                  icon="pen"
                  iconSize={19}
                  aria-label="Edit entry"
                  onClick={() => {
                    setEditingEntry(viewingEntry);
                    setViewingEntryId(null);
                    setComposerOpen(true);
                  }}
                />
                <CircleButton
                  variant="surface"
                  destructive
                  icon="trash"
                  iconSize={19}
                  aria-label="Delete entry"
                  onClick={() => handleInstantDelete(viewingEntry)}
                />
              </div>
            </div>

            <div className="hp-j-sh__b">
              {viewingEntry.title?.trim() && (
                <h3 className="hp-etl">{viewingEntry.title.trim()}</h3>
              )}

              {(viewMood || viewJournal) && (
                <div className="hp-j-sh__badges">
                  {viewMood && (
                    <span
                      className="hp-mood"
                      style={{ "--m": viewMood.color } as CSSProperties}
                    >
                      {viewMood.label}
                    </span>
                  )}
                  {viewJournal && (
                    <span className="hp-j-chip hp-j-chip--compact">
                      <span
                        className="hp-j-dot hp-tinted"
                        style={tintStyle(viewJournal.color, "orange")}
                      />
                      <span>{viewJournal.name}</span>
                    </span>
                  )}
                </div>
              )}

              {viewingEntry.prompt_text && (
                <div className="hp-qp">{viewingEntry.prompt_text}</div>
              )}

              <MarkdownBody
                text={viewingEntry.body}
                className="hp-j-entry-body"
                onTagClick={(tag) => {
                  setTagFilter(tag);
                  setViewingEntryId(null);
                }}
              />

              {(viewHabit || viewCategory || viewTags.length > 0) && (
                <div className="hp-j-sh__foot">
                  {viewHabit && (
                    <Link
                      href={`/habits/${viewHabit.id}?from=journal`}
                      className="hp-j-chip hp-press-btn"
                      onClick={() => setViewingEntryId(null)}
                    >
                      <span
                        className="hp-j-dot hp-tinted"
                        style={tintStyle(viewHabit.color, "blue")}
                      />
                      <span>{viewHabit.name}</span>
                    </Link>
                  )}
                  {viewCategory && (
                    <button
                      type="button"
                      onClick={() => {
                        setLinkFilter(`category:${viewCategory.id}`);
                        setViewingEntryId(null);
                      }}
                      className="hp-j-chip hp-press-btn"
                    >
                      <span
                        className="hp-j-dot hp-tinted"
                        style={tintStyle(viewCategory.color, "gray")}
                      />
                      <span>{viewCategory.name}</span>
                    </button>
                  )}
                  {viewTags.map((tag) => (
                    <button
                      key={tag}
                      type="button"
                      onClick={() => {
                        setTagFilter(tag);
                        setViewingEntryId(null);
                      }}
                      className="hp-j-chip hp-press-btn"
                    >
                      #{tag}
                    </button>
                  ))}
                </div>
              )}

              {viewingEntry.source_label.trim() && (
                <div className="hp-j-sh__ai">
                  <span className="hp-ai-dot" aria-hidden="true" />
                  <span>Added via {viewingEntry.source_label.trim()}</span>
                </div>
              )}
            </div>
          </div>
        )}
      </Sheet>

      <Sheet
        open={journalsSheetOpen}
        onClose={() => setJournalsSheetOpen(false)}
        label="Journals"
        flush
      >
        <div className="hp-j-sh__h">
          <span className="hp-j-sh__ttl hp-j-sh__ttl--left">Journals</span>
          <button
            type="button"
            onClick={() => setJournalsSheetOpen(false)}
            className="hp-fw__save hp-press-btn"
          >
            Done
          </button>
        </div>

        <div className="hp-j-sh__b">
          <div className="hp-j-list" role="list">
            <div className="hp-j-list__item" style={{ borderTop: 0 }}>
              <button
                type="button"
                onClick={() => {
                  setSelectedJournalId(null);
                  setJournalsSheetOpen(false);
                }}
                className="hp-j-list__row"
              >
                <span
                  className="hp-j-dot"
                  style={{ background: "var(--ink)" }}
                />
                <span className="hp-j-list__name">All journals</span>
                <span className="hp-j-list__cnt">{allLiveEntries.length}</span>
                <span className="hp-j-list__chk">
                  {activeSelectedJournalId === null && (
                    <Icon name="check" size={18} color="var(--acc)" />
                  )}
                </span>
              </button>
              <span
                style={{ width: 44, flex: "0 0 auto" }}
                aria-hidden="true"
              />
            </div>

            {sortedJournals.map((j) => {
              const on = activeSelectedJournalId === j.id;
              const count = journalEntryCounts.get(j.id) ?? 0;
              return (
                <div key={j.id} className="hp-j-list__item">
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedJournalId(j.id);
                      setJournalsSheetOpen(false);
                    }}
                    className="hp-j-list__row"
                  >
                    <span
                      className="hp-j-dot hp-tinted"
                      style={tintStyle(j.color, "orange")}
                    />
                    <span className="hp-j-list__name">{j.name}</span>
                    <span className="hp-j-list__cnt">{count}</span>
                    <span className="hp-j-list__chk">
                      {on && <Icon name="check" size={18} color="var(--acc)" />}
                    </span>
                  </button>
                  <CircleButton
                    variant="ghost"
                    icon="pencil"
                    iconSize={16}
                    aria-label={`Edit ${j.name}`}
                    onClick={() => {
                      setJournalsSheetOpen(false);
                      setJournalEditor({ open: true, journal: j });
                    }}
                  />
                </div>
              );
            })}
          </div>

          <button
            type="button"
            onClick={() => {
              setJournalsSheetOpen(false);
              setJournalEditor({ open: true, journal: null });
            }}
            className="hp-j-chip hp-press-btn"
            style={{ marginTop: 14 }}
          >
            <Icon name="plus" size={16} />
            <span>New journal</span>
          </button>
        </div>
      </Sheet>

      <Sheet
        open={filterSheetOpen}
        onClose={() => setFilterSheetOpen(false)}
        label="Filter entries"
        flush
      >
        <div className="hp-j-sh__h">
          <button
            type="button"
            onClick={clearFilters}
            className="hp-j-sh__lnk hp-press-btn"
          >
            Clear
          </button>
          <span className="hp-j-sh__ttl">Filter entries</span>
          <button
            type="button"
            onClick={() => setFilterSheetOpen(false)}
            className="hp-fw__save hp-press-btn"
          >
            Done
          </button>
        </div>

        <div className="hp-j-sh__b">
          <div className="hp-j-flbl">Mood</div>
          <div className="hp-j-wrap">
            {JOURNAL_MOODS.map((m) => {
              const on = moodFilter === m.id;
              return (
                <button
                  key={m.id}
                  type="button"
                  aria-pressed={on}
                  onClick={() =>
                    setMoodFilter((cur) => (cur === m.id ? null : m.id))
                  }
                  className={`hp-j-chip hp-press-btn${on ? " is-on" : ""}`}
                >
                  {m.label}
                </button>
              );
            })}
          </div>

          {existingTags.length > 0 && (
            <>
              <div className="hp-j-flbl">Tag</div>
              <div className="hp-j-wrap">
                {existingTags.map((t) => {
                  const on = tagFilter === t;
                  return (
                    <button
                      key={t}
                      type="button"
                      aria-pressed={on}
                      onClick={() =>
                        setTagFilter((cur) => (cur === t ? null : t))
                      }
                      className={`hp-j-chip hp-press-btn${on ? " is-on" : ""}`}
                    >
                      #{t}
                    </button>
                  );
                })}
              </div>
            </>
          )}

          {(activeHabits.length > 0 || orderedCategories.length > 0) && (
            <>
              <div className="hp-j-flbl">Habit or routine</div>
              <div className="hp-j-wrap">
                {activeHabits.map((h) => {
                  const val = `habit:${h.id}`;
                  const on = linkFilter === val;
                  return (
                    <button
                      key={h.id}
                      type="button"
                      aria-pressed={on}
                      onClick={() =>
                        setLinkFilter((cur) => (cur === val ? "" : val))
                      }
                      className={`hp-j-chip hp-press-btn${on ? " is-on" : ""}`}
                    >
                      <span
                        className="hp-j-dot hp-tinted"
                        style={tintStyle(h.color, "blue")}
                      />
                      <span>{h.name}</span>
                    </button>
                  );
                })}
                {orderedCategories.map((c) => {
                  const val = `category:${c.id}`;
                  const on = linkFilter === val;
                  return (
                    <button
                      key={c.id}
                      type="button"
                      aria-pressed={on}
                      onClick={() =>
                        setLinkFilter((cur) => (cur === val ? "" : val))
                      }
                      className={`hp-j-chip hp-press-btn${on ? " is-on" : ""}`}
                    >
                      <span
                        className="hp-j-dot hp-tinted"
                        style={tintStyle(c.color, "gray")}
                      />
                      <span>{c.name}</span>
                    </button>
                  );
                })}
              </div>
            </>
          )}

          <div className="hp-j-flbl">Date</div>
          <div className="hp-j-wrap">
            <label htmlFor="hp-filter-day" className="hp-sr">
              Filter by date
            </label>
            <input
              id="hp-filter-day"
              type="date"
              max={today}
              value={dayFilter ?? ""}
              onChange={(e) => {
                const v = e.target.value;
                setDayFilter(v && v <= today ? v : null);
              }}
              className="hp-fw__date-input"
            />
          </div>
        </div>
      </Sheet>

      <JournalComposerSheet
        open={composerOpen}
        entry={editingEntry}
        initialDay={editingEntry?.day ?? composerDay ?? dayFilter ?? today}
        today={today}
        habits={habits}
        categories={categories}
        journals={sortedJournals}
        defaultJournalId={defaultJournalId}
        existingTags={existingTags}
        onClose={() => {
          setComposerOpen(false);
          setEditingEntry(null);
          setComposerDay(null);
        }}
      />

      <JournalEditorSheet
        open={journalEditor.open}
        journal={journalEditor.journal}
        onClose={() => setJournalEditor({ open: false, journal: null })}
        onCreated={(created) => setSelectedJournalId(created.id)}
        onDeleted={(id) => {
          if (selectedJournalId === id) setSelectedJournalId(null);
        }}
      />
    </div>
  );
}
