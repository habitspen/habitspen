"use client";

import {
  type CSSProperties,
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
} from "react";
import { Confirm, Sheet } from "@/components/hp";
import {
  type Category,
  type Habit,
  type Journal,
  type JournalEntry,
  type JournalMood,
} from "@/lib/api";
import { addDays } from "@/lib/dates";
import { paletteEntry } from "@/lib/hp-days";
import { notifyDone, showHpToast } from "@/lib/hp-toast";
import { Icon } from "@/lib/icons";
import {
  allPrompts,
  defaultJournalIdFor,
  formatSheetTime,
  JOURNAL_BODY_MAX,
  JOURNAL_MOODS,
  JOURNAL_TITLE_MAX,
  journalDayLabel,
  legacyTagsNotInBody,
  moodMeta,
  shufflePrompt,
  sortJournals,
} from "@/lib/journal-view";
import {
  activeMarks,
  applyBold,
  applyItalic,
  applyUnderline,
  breakLine,
  extractInlineTags,
  insertHashTag,
  type Mark,
  mergeEntryTags,
  type TextEditResult,
  typedWith,
  type WaitingMarks,
  waitForTyping,
} from "@/lib/markdown";
import {
  useCreateJournalEntry,
  useJournalPrompts,
  useJournals,
  useUpdateJournalEntry,
} from "@/lib/queries";
import { inDayOrder } from "@/lib/routine";
import { CustomPromptsSheet } from "./prompts-sheet";

type LinkChoice =
  | { type: "none" }
  | { type: "habit"; id: string }
  | { type: "category"; id: string };

type PickerKind = "mood" | "link" | "prompt" | "journal" | null;

/** The writer's style buttons, in the phone's order and words. */
const STYLES: { mark: Mark; label: string; apply: typeof applyBold }[] = [
  { mark: "bold", label: "Bold", apply: applyBold },
  { mark: "italic", label: "Italic", apply: applyItalic },
  { mark: "underline", label: "Underline", apply: applyUnderline },
];

function encodeLink(link: LinkChoice): string {
  if (link.type === "habit") return `habit:${link.id}`;
  if (link.type === "category") return `category:${link.id}`;
  return "";
}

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

export interface JournalComposerProps {
  mode?: "inline" | "sheet";
  entry?: JournalEntry | null;
  initialDay: string;
  initialHabitId?: string | null;
  initialCategoryId?: string | null;
  today: string;
  habits: readonly Habit[];
  categories: readonly Category[];
  journals?: readonly Journal[];
  defaultJournalId?: string | null;
  existingTags: readonly string[];
  onSaved?: () => void;
  onCancel?: () => void;
  onDirtyChange?: (dirty: boolean) => void;
}

export function JournalComposer({
  mode = "sheet",
  entry = null,
  initialDay,
  initialHabitId = null,
  initialCategoryId = null,
  today,
  habits,
  categories,
  journals: journalsProp,
  defaultJournalId = null,
  onSaved,
  onCancel,
  onDirtyChange,
}: JournalComposerProps) {
  const uid = useId();
  const titleId = `${uid}-title`;
  const bodyId = `${uid}-body`;
  const dateInputId = `${uid}-date`;

  const createEntry = useCreateJournalEntry();
  const updateEntry = useUpdateJournalEntry();
  const promptsQuery = useJournalPrompts();
  const journalsQuery = useJournals(journalsProp === undefined);

  const sortedJournals = useMemo(
    () => sortJournals(journalsProp ?? journalsQuery.data ?? []),
    [journalsProp, journalsQuery.data],
  );
  const resolvedDefaultJournalId = useMemo(
    () => defaultJournalIdFor(sortedJournals, defaultJournalId),
    [defaultJournalId, sortedJournals],
  );
  const customPrompts = useMemo(
    () => promptsQuery.data ?? [],
    [promptsQuery.data],
  );
  const promptPool = useMemo(() => allPrompts(customPrompts), [customPrompts]);

  const initialLink = useMemo<LinkChoice>(
    () =>
      entry
        ? entry.habit_id
          ? { type: "habit", id: entry.habit_id }
          : entry.category_id
            ? { type: "category", id: entry.category_id }
            : { type: "none" }
        : initialHabitId
          ? { type: "habit", id: initialHabitId }
          : initialCategoryId
            ? { type: "category", id: initialCategoryId }
            : { type: "none" },
    [entry, initialCategoryId, initialHabitId],
  );

  const [title, setTitle] = useState(entry?.title ?? "");
  const [body, setBody] = useState(entry?.body ?? "");
  const [day, setDay] = useState(entry?.day ?? initialDay);
  const [datePickerOpen, setDatePickerOpen] = useState(false);
  const [mood, setMood] = useState<JournalMood | null>(entry?.mood ?? null);
  const [legacyTags, setLegacyTags] = useState<string[]>(() =>
    entry ? legacyTagsNotInBody(entry) : [],
  );
  const [link, setLink] = useState<LinkChoice>(initialLink);
  const [pickedJournalId, setPickedJournalId] = useState<string | null>(
    () => entry?.journal_id ?? null,
  );
  const effectiveJournalId = pickedJournalId ?? resolvedDefaultJournalId ?? "";
  const activeJournal =
    sortedJournals.find((j) => j.id === effectiveJournalId) ??
    sortedJournals[0] ??
    null;

  const [promptText, setPromptText] = useState(entry?.prompt_text ?? "");
  const [shownPromptId, setShownPromptId] = useState<string | null>(
    () => promptPool[0]?.id ?? null,
  );
  const [activePicker, setActivePicker] = useState<PickerKind>(null);
  const [promptsSheetOpen, setPromptsSheetOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const [selection, setSelection] = useState<[number, number]>([0, 0]);
  // A style picked with nothing selected. Kept in a ref too, for the text box's
  // events that run before the next render.
  const [waiting, setWaiting] = useState<WaitingMarks | null>(null);
  const waitingRef = useRef<WaitingMarks | null>(null);
  const holdStyle = (next: WaitingMarks | null) => {
    waitingRef.current = next;
    setWaiting(next);
  };
  // The text box counts a line break as one character.
  const marksOn = activeMarks(
    body.replace(/\r\n?/g, "\n"),
    selection[0],
    selection[1],
    waiting,
  );

  const activePrompt = useMemo(() => {
    if (promptPool.length === 0) return null;
    return (
      promptPool.find((p) => p.id === shownPromptId) ?? promptPool[0] ?? null
    );
  }, [promptPool, shownPromptId]);

  const initialLegacyTags = useMemo(
    () => (entry ? legacyTagsNotInBody(entry) : []),
    [entry],
  );

  const dirty = useMemo(() => {
    if (entry) {
      const origLink = entry.habit_id
        ? `habit:${entry.habit_id}`
        : entry.category_id
          ? `category:${entry.category_id}`
          : "";
      return (
        title !== (entry.title ?? "") ||
        body !== entry.body ||
        day !== entry.day ||
        mood !== entry.mood ||
        legacyTags.join(",") !== initialLegacyTags.join(",") ||
        encodeLink(link) !== origLink ||
        promptText !== entry.prompt_text ||
        (effectiveJournalId !== "" &&
          effectiveJournalId !== (entry.journal_id ?? ""))
      );
    }
    return (
      title.trim().length > 0 ||
      body.trim().length > 0 ||
      mood !== null ||
      promptText.length > 0 ||
      encodeLink(link) !== encodeLink(initialLink) ||
      day !== initialDay
    );
  }, [
    body,
    day,
    effectiveJournalId,
    entry,
    initialDay,
    initialLegacyTags,
    initialLink,
    legacyTags,
    link,
    mood,
    promptText,
    title,
  ]);

  useEffect(() => {
    onDirtyChange?.(dirty);
  }, [dirty, onDirtyChange]);

  const activeHabits = useMemo(
    () => habits.filter((h) => !h.archived_on),
    [habits],
  );
  const orderedCategories = useMemo(
    () => inDayOrder([...categories]),
    [categories],
  );

  const selectedHabit =
    link.type === "habit"
      ? (habits.find((h) => h.id === link.id) ?? null)
      : null;
  const selectedCategory =
    link.type === "category"
      ? (categories.find((c) => c.id === link.id) ?? null)
      : null;
  const selectedMood = moodMeta(mood);

  /** Puts an edit into the text box, with its cursor, at once. */
  const writeBody = (el: HTMLTextAreaElement, next: TextEditResult) => {
    if (next.value.length > JOURNAL_BODY_MAX) return;
    el.value = next.value;
    el.setSelectionRange(next.selectionStart, next.selectionEnd);
    setBody(next.value);
    setSelection([next.selectionStart, next.selectionEnd]);
  };

  /** Gives newly typed words the style that was waiting for them. */
  const styleTyped = (el: HTMLTextAreaElement) => {
    if (!waitingRef.current) return;
    const after = typedWith(waitingRef.current, el.value);
    if (after.edit) writeBody(el, after.edit);
    holdStyle(after.waiting);
  };

  const pressStyle = ({ mark, apply }: (typeof STYLES)[number]) => {
    const el = textareaRef.current;
    if (!el) return;
    el.focus();
    const { value, selectionStart: s, selectionEnd: e } = el;
    if (s === e) {
      holdStyle(waitForTyping(value, s, mark, waitingRef.current));
      setSelection([s, e]);
    } else {
      holdStyle(null);
      writeBody(el, apply(value, s, e));
    }
  };

  const handleSelect = (el: HTMLTextAreaElement) => {
    const held = waitingRef.current;
    // Moving the cursor drops the style; typing is left to `styleTyped`.
    if (
      held &&
      el.value === held.text &&
      (el.selectionStart !== held.at || el.selectionEnd !== held.at)
    ) {
      holdStyle(null);
    }
    setSelection([el.selectionStart, el.selectionEnd]);
  };

  const handleBodyKey = (event: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (
      event.key !== "Enter" ||
      event.nativeEvent.isComposing ||
      event.ctrlKey ||
      event.metaKey ||
      event.altKey
    ) {
      return;
    }
    const el = event.currentTarget;
    const next = breakLine(el.value, el.selectionStart, el.selectionEnd);
    if (!next) return;
    event.preventDefault();
    holdStyle(null);
    writeBody(el, next);
  };

  const handleInsertHash = () => {
    const el = textareaRef.current;
    const start = el?.selectionStart ?? body.length;
    const end = el?.selectionEnd ?? body.length;
    const next = insertHashTag(body, start, end);
    setBody(next.value);
    requestAnimationFrame(() => {
      if (!textareaRef.current) return;
      textareaRef.current.focus();
      textareaRef.current.setSelectionRange(
        next.selectionStart,
        next.selectionEnd,
      );
    });
  };

  const togglePicker = (kind: Exclude<PickerKind, null>) => {
    setActivePicker((cur) => (cur === kind ? null : kind));
  };

  const busy = createEntry.isPending || updateEntry.isPending;

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (busy) return;
    if (!body.trim()) {
      showHpToast("Write something first", { tone: "problem" });
      textareaRef.current?.focus();
      return;
    }
    setError(null);
    const habit_id = link.type === "habit" ? link.id : null;
    const category_id = link.type === "category" ? link.id : null;
    const trimmedTitle = title.trim();
    const tags = entry
      ? mergeEntryTags(body, legacyTags, entry.body)
      : extractInlineTags(body);

    try {
      if (entry) {
        await updateEntry.mutateAsync({
          id: entry.id,
          changes: {
            day,
            title: trimmedTitle,
            body,
            mood,
            tags,
            habit_id,
            category_id,
            journal_id: effectiveJournalId || undefined,
            prompt_text: promptText,
          },
        });
        notifyDone("Entry updated");
      } else {
        await createEntry.mutateAsync({
          day,
          title: trimmedTitle,
          body,
          mood,
          tags,
          habit_id,
          category_id,
          journal_id: effectiveJournalId || undefined,
          prompt_text: promptText,
        });
        notifyDone("Entry saved");
        if (mode === "inline") {
          setTitle("");
          setBody("");
          holdStyle(null);
          setMood(null);
          setLegacyTags([]);
          setPromptText("");
          setLink(initialLink);
          setPickedJournalId(null);
        }
      }
      onSaved?.();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save entry.");
    }
  };

  const yesterday = addDays(today, -1);

  return (
    <form onSubmit={handleSubmit} className="hp-fw">
      <div className="hp-j-sh__h">
        {onCancel ? (
          <button
            type="button"
            onClick={onCancel}
            className="hp-j-sh__lnk hp-press-btn"
          >
            Cancel
          </button>
        ) : (
          <span />
        )}

        <div className="hp-j-sh__ttl">
          {activeJournal ? (
            <button
              type="button"
              aria-label={`Journal: ${activeJournal.name}`}
              aria-expanded={activePicker === "journal"}
              onClick={() => togglePicker("journal")}
              className="hp-fw__jpill hp-hit hp-press-btn"
            >
              <span
                className="hp-j-dot hp-tinted"
                style={tintStyle(activeJournal.color, "orange")}
              />
              <span>{activeJournal.name}</span>
              <Icon name="down" size={14} />
            </button>
          ) : (
            <span>{entry ? "Edit entry" : "New entry"}</span>
          )}
        </div>

        <button
          type="submit"
          disabled={busy}
          className="hp-fw__save hp-press-btn"
        >
          {busy ? "Saving…" : entry ? "Save" : "Add"}
        </button>
      </div>

      <div className="hp-fw__body">
        <div className="hp-fw__date-wrap">
          <button
            type="button"
            aria-expanded={datePickerOpen}
            onClick={() => setDatePickerOpen((v) => !v)}
            className="hp-fw__date hp-press-btn"
          >
            <Icon name="clock" size={16} />
            <span>
              {journalDayLabel(day, today)} ·{" "}
              {entry ? formatSheetTime(entry.entry_at) : "now"}
            </span>
            <Icon name="down" size={14} />
          </button>

          {datePickerOpen && (
            <div
              className="hp-fw__date-pop"
              role="region"
              aria-label="Choose entry date"
            >
              <button
                type="button"
                aria-pressed={day === today}
                onClick={() => {
                  setDay(today);
                  setDatePickerOpen(false);
                }}
                className={`hp-j-chip hp-press-btn${day === today ? " is-on" : ""}`}
              >
                Today
              </button>
              <button
                type="button"
                aria-pressed={day === yesterday}
                onClick={() => {
                  setDay(yesterday);
                  setDatePickerOpen(false);
                }}
                className={`hp-j-chip hp-press-btn${day === yesterday ? " is-on" : ""}`}
              >
                Yesterday
              </button>
              <label htmlFor={dateInputId} className="hp-sr">
                Entry date
              </label>
              <input
                id={dateInputId}
                type="date"
                max={today}
                value={day}
                onChange={(e) => {
                  const val = e.target.value;
                  if (val && val <= today) {
                    setDay(val);
                  }
                }}
                className="hp-fw__date-input"
              />
            </div>
          )}
        </div>

        <label htmlFor={titleId} className="hp-sr">
          Title
        </label>
        <input
          id={titleId}
          type="text"
          maxLength={JOURNAL_TITLE_MAX}
          placeholder="Title"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          className="hp-fw__title"
        />

        {promptText && (
          <div className="hp-qp">
            <span>{promptText}</span>
            <button
              type="button"
              aria-label="Remove prompt"
              onClick={() => setPromptText("")}
              className="hp-qp__x hp-hit"
            >
              <Icon name="close" size={16} />
            </button>
          </div>
        )}

        <label htmlFor={bodyId} className="hp-sr">
          Journal entry
        </label>
        <textarea
          ref={textareaRef}
          id={bodyId}
          maxLength={JOURNAL_BODY_MAX}
          placeholder="What's on your mind?  Type #tag to tag it, - for a list."
          value={body}
          onChange={(e) => {
            const el = e.target;
            setBody(el.value);
            // Words still being composed are styled once they are finished.
            if (!(e.nativeEvent as InputEvent).isComposing) styleTyped(el);
            setSelection([el.selectionStart, el.selectionEnd]);
          }}
          onCompositionEnd={(e) => styleTyped(e.currentTarget)}
          onSelect={(e) => handleSelect(e.currentTarget)}
          onKeyDown={handleBodyKey}
          className="hp-fw__wr"
        />

        {(selectedMood ||
          selectedHabit ||
          selectedCategory ||
          legacyTags.length > 0) && (
          <div className="hp-fw__chips">
            {selectedMood && (
              <button
                type="button"
                aria-label={`Mood: ${selectedMood.label}. Tap to change or remove`}
                onClick={() => setMood(null)}
                className="hp-mood hp-press-btn"
                style={{ "--m": selectedMood.color } as CSSProperties}
              >
                <span>{selectedMood.label}</span>
                <Icon name="close" size={14} />
              </button>
            )}
            {selectedHabit && (
              <button
                type="button"
                aria-label={`Linked habit: ${selectedHabit.name}. Tap to remove`}
                onClick={() => setLink({ type: "none" })}
                className="hp-j-chip hp-press-btn"
              >
                <span
                  className="hp-j-dot hp-tinted"
                  style={tintStyle(selectedHabit.color, "blue")}
                />
                <span>{selectedHabit.name}</span>
                <Icon name="close" size={14} />
              </button>
            )}
            {selectedCategory && (
              <button
                type="button"
                aria-label={`Linked routine: ${selectedCategory.name}. Tap to remove`}
                onClick={() => setLink({ type: "none" })}
                className="hp-j-chip hp-press-btn"
              >
                <span
                  className="hp-j-dot hp-tinted"
                  style={tintStyle(selectedCategory.color, "gray")}
                />
                <span>{selectedCategory.name}</span>
                <Icon name="close" size={14} />
              </button>
            )}
            {legacyTags.map((tag) => (
              <button
                key={tag}
                type="button"
                aria-label={`Remove tag #${tag}`}
                onClick={() =>
                  setLegacyTags((cur) => cur.filter((t) => t !== tag))
                }
                className="hp-j-chip hp-press-btn"
              >
                <span>#{tag}</span>
                <Icon name="close" size={14} />
              </button>
            ))}
          </div>
        )}

        {error && (
          <p role="alert" className="hp-err" style={{ marginTop: 10 }}>
            {error}
          </p>
        )}
      </div>

      {activePicker === "mood" && (
        <div className="hp-fw__pick" role="region" aria-label="Mood picker">
          {JOURNAL_MOODS.map((m) => {
            const on = mood === m.id;
            return (
              <button
                key={m.id}
                type="button"
                aria-pressed={on}
                onClick={() => {
                  setMood((cur) => (cur === m.id ? null : m.id));
                  setActivePicker(null);
                }}
                className={`hp-mood hp-fw__mood-opt hp-press-btn${on ? " is-on" : ""}`}
                style={{ "--m": m.color } as CSSProperties}
              >
                {m.label}
              </button>
            );
          })}
        </div>
      )}

      {activePicker === "link" && (
        <div
          className="hp-fw__pick"
          role="region"
          aria-label="Habit or routine link picker"
        >
          <button
            type="button"
            aria-pressed={link.type === "none"}
            onClick={() => {
              setLink({ type: "none" });
              setActivePicker(null);
            }}
            className={`hp-j-chip hp-press-btn${link.type === "none" ? " is-on" : ""}`}
          >
            None
          </button>
          {activeHabits.length > 0 && (
            <>
              <div className="hp-fw__pick-lbl">Habits</div>
              {activeHabits.map((h) => {
                const on = link.type === "habit" && link.id === h.id;
                return (
                  <button
                    key={h.id}
                    type="button"
                    aria-pressed={on}
                    onClick={() => {
                      setLink(
                        on ? { type: "none" } : { type: "habit", id: h.id },
                      );
                      setActivePicker(null);
                    }}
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
            </>
          )}
          {orderedCategories.length > 0 && (
            <>
              <div className="hp-fw__pick-lbl">Routines</div>
              {orderedCategories.map((c) => {
                const on = link.type === "category" && link.id === c.id;
                return (
                  <button
                    key={c.id}
                    type="button"
                    aria-pressed={on}
                    onClick={() => {
                      setLink(
                        on ? { type: "none" } : { type: "category", id: c.id },
                      );
                      setActivePicker(null);
                    }}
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
            </>
          )}
        </div>
      )}

      {activePicker === "prompt" && (
        <div
          className="hp-fw__pick hp-fw__pick--block"
          role="region"
          aria-label="Reflection prompt picker"
        >
          {activePrompt && (
            <div className="hp-fw__prompt-q">{activePrompt.text}</div>
          )}
          <div className="hp-fw__prompt-btns">
            {activePrompt && (
              <button
                type="button"
                onClick={() => {
                  setPromptText(activePrompt.text);
                  setActivePicker(null);
                }}
                className="hp-j-chip is-on hp-press-btn"
              >
                Use this
              </button>
            )}
            {promptPool.length > 1 && activePrompt && (
              <button
                type="button"
                onClick={() => {
                  const next = shufflePrompt(promptPool, activePrompt.id);
                  if (next) setShownPromptId(next.id);
                }}
                className="hp-j-chip hp-press-btn"
              >
                <Icon name="shuffle" size={14} />
                <span>Another</span>
              </button>
            )}
            <button
              type="button"
              onClick={() => setPromptsSheetOpen(true)}
              className="hp-j-chip hp-press-btn"
            >
              My prompts
            </button>
          </div>
        </div>
      )}

      {activePicker === "journal" && (
        <div className="hp-fw__pick" role="region" aria-label="Journal picker">
          {sortedJournals.map((j) => {
            const on = j.id === activeJournal?.id;
            return (
              <button
                key={j.id}
                type="button"
                aria-pressed={on}
                onClick={() => {
                  setPickedJournalId(j.id);
                  setActivePicker(null);
                }}
                className={`hp-j-chip hp-press-btn${on ? " is-on" : ""}`}
              >
                <span
                  className="hp-j-dot hp-tinted"
                  style={tintStyle(j.color, "orange")}
                />
                <span>{j.name}</span>
              </button>
            );
          })}
        </div>
      )}

      <div className="hp-fw__acc" role="toolbar" aria-label="Entry options">
        <div className="hp-fw__fmts" role="group" aria-label="Text style">
          {STYLES.map((style) => (
            <button
              key={style.mark}
              type="button"
              aria-label={style.label}
              aria-pressed={marksOn[style.mark]}
              // The text box keeps its cursor and the keyboard stays up.
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => pressStyle(style)}
              className="hp-fw__acc-btn hp-fw__fmt"
            >
              <Icon name={style.mark} size={19} />
            </button>
          ))}
        </div>
        <button
          type="button"
          aria-pressed={activePicker === "mood"}
          onClick={() => togglePicker("mood")}
          className={`hp-fw__acc-btn${activePicker === "mood" ? " is-on" : ""}`}
        >
          <Icon name="smile" size={18} />
          <span>Mood</span>
        </button>
        <button
          type="button"
          aria-pressed={activePicker === "link"}
          onClick={() => togglePicker("link")}
          className={`hp-fw__acc-btn${activePicker === "link" ? " is-on" : ""}`}
        >
          <Icon name="link" size={18} />
          <span>Link</span>
        </button>
        <button
          type="button"
          aria-pressed={activePicker === "prompt"}
          onClick={() => togglePicker("prompt")}
          className={`hp-fw__acc-btn${activePicker === "prompt" ? " is-on" : ""}`}
        >
          <Icon name="idea" size={18} />
          <span>Prompt</span>
        </button>
        <button
          type="button"
          aria-label="Insert tag"
          onClick={handleInsertHash}
          className="hp-fw__acc-btn"
        >
          <Icon name="hash" size={18} />
        </button>
        <span className="hp-fw__acc-grow" />
      </div>

      <CustomPromptsSheet
        open={promptsSheetOpen}
        prompts={customPrompts}
        onClose={() => setPromptsSheetOpen(false)}
        onPick={(prompt) => {
          const id = `custom:${prompt.id}`;
          setShownPromptId(id);
          setPromptText(prompt.text);
          setActivePicker(null);
        }}
      />
    </form>
  );
}

export function JournalComposerSheet({
  open,
  entry = null,
  initialDay,
  initialHabitId = null,
  initialCategoryId = null,
  today,
  habits,
  categories,
  journals,
  defaultJournalId = null,
  existingTags,
  onClose,
}: {
  open: boolean;
  entry?: JournalEntry | null;
  initialDay: string;
  initialHabitId?: string | null;
  initialCategoryId?: string | null;
  today: string;
  habits: readonly Habit[];
  categories: readonly Category[];
  journals?: readonly Journal[];
  defaultJournalId?: string | null;
  existingTags: readonly string[];
  onClose: () => void;
}) {
  const [dirty, setDirty] = useState(false);
  const [confirmDiscard, setConfirmDiscard] = useState(false);

  const attemptClose = () => {
    if (dirty) {
      setConfirmDiscard(true);
    } else {
      onClose();
    }
  };

  return (
    <Sheet
      open={open}
      onClose={attemptClose}
      label={entry ? "Edit journal entry" : "New journal entry"}
      tall
      flush
    >
      {open && (
        <JournalComposer
          key={entry?.id ?? `new-${initialDay}-${initialHabitId ?? ""}`}
          mode="sheet"
          entry={entry}
          initialDay={initialDay}
          initialHabitId={initialHabitId}
          initialCategoryId={initialCategoryId}
          today={today}
          habits={habits}
          categories={categories}
          journals={journals}
          defaultJournalId={defaultJournalId}
          existingTags={existingTags}
          onDirtyChange={setDirty}
          onCancel={attemptClose}
          onSaved={() => {
            setDirty(false);
            onClose();
          }}
        />
      )}

      {confirmDiscard && (
        <Confirm
          title="Discard changes?"
          body="Your unsaved journal entry will be lost."
          cta="Discard"
          keep="Keep editing"
          onConfirm={() => {
            setConfirmDiscard(false);
            setDirty(false);
            onClose();
          }}
          onCancel={() => setConfirmDiscard(false)}
        />
      )}
    </Sheet>
  );
}
