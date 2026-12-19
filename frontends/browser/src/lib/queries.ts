"use client";

import {
  infiniteQueryOptions,
  queryOptions,
  useInfiniteQuery,
  useMutation,
  useQueries,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";
import { notifyProblem } from "./hp-toast";
import {
  api,
  type CategoryInput,
  type DayView,
  type Group,
  type Habit,
  type HabitInput,
  type JournalCreateInput,
  type JournalEntryCreateInput,
  type JournalEntryPatchInput,
  type JournalPatchInput,
  type JournalQueryParams,
  type McpConnectionPatchInput,
  type McpConnectionsResponse,
  type McpKeyCreateInput,
  type TileSize,
} from "./api";
import { addDays, weekdayIndex } from "./dates";
import { applyLogChange, type LogChange, restoreEntry } from "./habits";
import { perfectRunBefore } from "./streak";

// Everything derived from habits and entries; refreshed after any change to them.
function refreshData(client: QueryClient) {
  return Promise.all([
    client.invalidateQueries({ queryKey: ["day"] }),
    client.invalidateQueries({ queryKey: ["stats"] }),
    client.invalidateQueries({ queryKey: ["habits"] }),
    client.invalidateQueries({ queryKey: ["categories"] }),
    client.invalidateQueries({ queryKey: ["groups"] }),
    client.invalidateQueries({ queryKey: ["habit-entries"] }),
    client.invalidateQueries({ queryKey: ["perfect-run"] }),
    client.invalidateQueries({ queryKey: ["journal"] }),
  ]);
}

function refreshJournal(client: QueryClient) {
  return Promise.all([
    client.invalidateQueries({ queryKey: ["journal"] }),
    client.invalidateQueries({ queryKey: ["journals"] }),
    client.invalidateQueries({ queryKey: ["stats", "mood"] }),
  ]);
}

// Each piece of data, defined once, so the screens and the prefetching below
// always agree on what it is called and how it is fetched.
const queries = {
  me: () =>
    queryOptions({ queryKey: ["me"], queryFn: api.me, staleTime: 5 * 60_000 }),
  habits: () => queryOptions({ queryKey: ["habits"], queryFn: api.habits }),
  categories: () =>
    queryOptions({ queryKey: ["categories"], queryFn: api.categories }),
  groups: () => queryOptions({ queryKey: ["groups"], queryFn: api.groups }),
  day: (day: string) =>
    queryOptions({ queryKey: ["day", day], queryFn: () => api.day(day) }),
  habitStats: (today: string) =>
    queryOptions({
      queryKey: ["stats", "habits", today],
      queryFn: () => api.habitStats(today),
    }),
  scores: (start: string, end: string) =>
    queryOptions({
      queryKey: ["stats", "scores", start, end],
      queryFn: () => api.scores(start, end),
    }),
  /**
   * Perfect days in a row before [today] (lib/streak.ts): the 100%
   * celebration's streak, with today's live score added on screen. Not under
   * "stats", so ticking today doesn't ask the server for a year of scores
   * again; a change to an earlier day refreshes it (useLogEntry).
   */
  perfectRun: (today: string, earliestDay?: string | null) =>
    queryOptions({
      queryKey: ["perfect-run", today, earliestDay ?? null],
      queryFn: () => perfectRunBefore(today, api.scores, earliestDay),
      staleTime: 5 * 60_000,
    }),
  sessions: () =>
    queryOptions({ queryKey: ["sessions"], queryFn: api.sessions }),
  /** The newest few, for the card in Settings. */
  activity: () =>
    queryOptions({ queryKey: ["activity"], queryFn: () => api.activity(0, 6) }),
  /** All of it (90 days), a page at a time. */
  allActivity: () =>
    infiniteQueryOptions({
      queryKey: ["activity", "all"],
      queryFn: ({ pageParam }) => api.activity(pageParam, 50),
      initialPageParam: 0,
      getNextPageParam: (last, pages) =>
        last.more
          ? pages.reduce((sum, page) => sum + page.items.length, 0)
          : undefined,
    }),
  habitEntries: (id: string) =>
    queryOptions({
      queryKey: ["habit-entries", id],
      queryFn: () => api.habitEntries(id),
    }),
  journals: () =>
    queryOptions({ queryKey: ["journals"], queryFn: api.journals }),
  journalDetail: (id: string) =>
    queryOptions({
      queryKey: ["journals", id],
      queryFn: () => api.journal(id),
    }),
  journalEntries: (params: JournalQueryParams = {}) =>
    queryOptions({
      queryKey: ["journal", "entries", params],
      queryFn: () => api.journalEntries(params),
    }),
  journalPrompts: () =>
    queryOptions({
      queryKey: ["journal", "prompts"],
      queryFn: api.journalPrompts,
    }),
  moodStats: (days: number, today: string) =>
    queryOptions({
      queryKey: ["stats", "mood", days, today],
      queryFn: () => api.moodStats(days, today),
    }),
  mcpConnections: () =>
    queryOptions({
      queryKey: ["mcp-connections"],
      queryFn: api.mcpConnections,
    }),
};

export const useMe = () => useQuery(queries.me());
export const useHabits = () => useQuery(queries.habits());
export const useCategories = () => useQuery(queries.categories());
export const useGroups = () => useQuery(queries.groups());
export const useDay = (day: string, enabled = true) =>
  useQuery({ ...queries.day(day), enabled });
export const useDays = (days: string[]) =>
  useQueries({
    queries: days.map((day) => ({
      ...queries.day(day),
    })),
  });
export const useHabitStats = (today: string) =>
  useQuery(queries.habitStats(today));
export const useScores = (start: string, end: string, enabled = true) =>
  useQuery({
    ...queries.scores(start, end),
    enabled,
    // Keep showing the previous range while a new one loads.
    placeholderData: (previous) => previous,
  });
export const usePerfectRun = (
  today: string,
  earliestDay?: string | null,
  enabled = true,
) => useQuery({ ...queries.perfectRun(today, earliestDay), enabled });
export const useSessions = () => useQuery(queries.sessions());
export const useActivity = () => useQuery(queries.activity());
export const useAllActivity = (enabled: boolean) =>
  useInfiniteQuery({ ...queries.allActivity(), enabled });
export const useHabitEntries = (id: string, enabled = true) =>
  useQuery({ ...queries.habitEntries(id), enabled });
export const useJournals = (enabled = true) =>
  useQuery({ ...queries.journals(), enabled });
export const useJournalDetail = (id: string | null, enabled = true) =>
  useQuery({
    ...queries.journalDetail(id ?? ""),
    enabled: enabled && Boolean(id),
  });
export const useJournalEntries = (
  params: JournalQueryParams = {},
  enabled = true,
) =>
  useQuery({
    ...queries.journalEntries(params),
    enabled,
    placeholderData: (previous) => previous,
  });
export const useJournalPrompts = (enabled = true) =>
  useQuery({ ...queries.journalPrompts(), enabled });
export function useMoodStats(days: number, today: string, enabled = true) {
  return useQuery({ ...queries.moodStats(days, today), enabled });
}
export function useMcpConnections() {
  return useQuery(queries.mcpConnections());
}

/** The span the Stats page shows: 52 full weeks plus this one, from a Monday. */
export function statsRange(today: string): [start: string, end: string] {
  return [addDays(today, -(weekdayIndex(today) + 52 * 7)), today];
}

// ---------------------------------------------------------------- prefetching

/**
 * Fetches, in the background, what the other screens need, so moving between
 * them shows their content straight away instead of a loading skeleton.
 * Anything already fresh is left alone, so calling this often costs nothing.
 */
export function prefetchScreens(client: QueryClient, today: string): void {
  void client.prefetchQuery(queries.habits());
  void client.prefetchQuery(queries.categories());
  void client.prefetchQuery(queries.groups());
  void client.prefetchQuery(queries.day(today));
  void client.prefetchQuery(queries.scores(...statsRange(today)));
  void client.prefetchQuery(queries.journals());
  void client.prefetchQuery(queries.journalEntries({}));
  void client.prefetchQuery(queries.journalPrompts());
  void client.prefetchQuery(queries.moodStats(30, today));
  void client.prefetchQuery(queries.sessions());
  void client.prefetchQuery(queries.activity());
  void client.prefetchQuery(queries.me());
}

/** A day, ahead of the person moving to it. */
export function prefetchDay(client: QueryClient, day: string): void {
  void client.prefetchQuery(queries.day(day));
}

/** A score range (e.g. the previous or next week), ahead of the user moving there. */
export function prefetchScores(
  client: QueryClient,
  start: string,
  end: string,
): void {
  void client.prefetchQuery(queries.scores(start, end));
}

/** A habit's page, e.g. while the pointer is over a link to it. */
export function prefetchHabit(client: QueryClient, id: string): void {
  void client.prefetchQuery(queries.habitEntries(id));
}

/** The account, answered fresh from the cache or asked for (lib/sign-in-check.ts). */
export function fetchMe(client: QueryClient) {
  return client.fetchQuery(queries.me());
}

// ---------------------------------------------------------------- logging

export type EntryChange = { day: string; habitId: string } & LogChange;

const LOG_KEY = ["log-entry"];

/**
 * Log, change or clear a habit for a day. The screen updates before the server
 * answers. The day travels with each change (rather than being fixed when the
 * hook is created) so a save started on one day can never land on another.
 */
export function useLogEntry() {
  const client = useQueryClient();
  return useMutation({
    mutationKey: LOG_KEY,
    mutationFn: (change: EntryChange): Promise<unknown> =>
      "clear" in change
        ? api.clearEntry(change.habitId, change.day)
        : api.setEntry(change.habitId, change.day, change.value, change.note),
    onMutate: async (change) => {
      const key = ["day", change.day];
      await client.cancelQueries({ queryKey: key });
      const view = client.getQueryData<DayView>(key);
      if (!view) return undefined;
      client.setQueryData<DayView>(
        key,
        applyLogChange(view, change.habitId, change),
      );
      // What this habit had before, to put back if the save fails.
      const index = view.items.findIndex(
        (it) => it.habit.id === change.habitId,
      );
      const item = index >= 0 ? view.items[index] : undefined;
      return {
        key,
        entry: item?.entry ?? null,
        habit: item?.habit,
        index: index >= 0 ? index : undefined,
      };
    },
    onError: (error, change, context) => {
      // Put back this habit only: a snapshot of the whole day would also
      // throw away changes made to other habits since.
      if (context) {
        const view = client.getQueryData<DayView>(context.key);
        if (view)
          client.setQueryData<DayView>(
            context.key,
            restoreEntry(
              view,
              change.habitId,
              context.entry,
              context.habit,
              context.index,
            ),
          );
      }
      notifyProblem(
        "That change was not saved",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: (_data, _error, change) => {
      // A change to an earlier day can make or break the run of perfect days
      // before today (the celebration's streak).
      void client.invalidateQueries({
        queryKey: ["perfect-run"],
        predicate: (query) => change.day < String(query.queryKey[1]),
      });
      // With several saves in flight, wait for the last one before asking the
      // server again; an early refetch would briefly undo the newer changes.
      if (client.isMutating({ mutationKey: LOG_KEY }) > 1) return;
      // Then everything the saves could have touched, whichever days and
      // habits they were for.
      return Promise.all([
        client.invalidateQueries({ queryKey: ["day"] }),
        client.invalidateQueries({ queryKey: ["stats"] }),
        client.invalidateQueries({ queryKey: ["habit-entries"] }),
      ]);
    },
  });
}

// ---------------------------------------------------------------- habits

export function useCreateHabit() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (input: HabitInput) => api.createHabit(input),
    onSuccess: () => refreshData(client),
  });
}

export function useUpdateHabit() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      id,
      changes,
    }: {
      id: string;
      changes: Record<string, unknown>;
    }) => api.updateHabit(id, changes),
    onSuccess: () => refreshData(client),
  });
}

/**
 * Archive or restore a habit optimistically, rolling back only that single
 * habit (never a whole-list snapshot) and alerting if the server refuses.
 */
export function useArchiveHabit() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      id,
      archived_on,
    }: {
      id: string;
      archived_on: string | null;
    }) => api.updateHabit(id, { archived_on }),
    onMutate: async ({ id, archived_on }) => {
      await client.cancelQueries({ queryKey: ["habits"] });
      const list = client.getQueryData<Habit[]>(["habits"]);
      const previous = list?.find((h) => h.id === id)?.archived_on;
      if (list) {
        client.setQueryData<Habit[]>(
          ["habits"],
          list.map((h) => (h.id === id ? { ...h, archived_on } : h)),
        );
      }
      return { id, previous };
    },
    onError: (error, vars, context) => {
      if (context && context.previous !== undefined) {
        const current = client.getQueryData<Habit[]>(["habits"]);
        if (current) {
          client.setQueryData<Habit[]>(
            ["habits"],
            current.map((h) =>
              h.id === context.id
                ? { ...h, archived_on: context.previous ?? null }
                : h,
            ),
          );
        }
      }
      notifyProblem(
        vars.archived_on
          ? "Could not archive habit"
          : "Could not restore habit",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: () => refreshData(client),
  });
}

/**
 * Persist a habit's Today tile size ("compact" | "wide") with an instant
 * optimistic update across cached day views and habit lists, rolling back only
 * that single habit on error.
 */
export function useSetTileSize() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, tile_size }: { id: string; tile_size: TileSize }) =>
      api.updateHabit(id, { tile_size }),
    onMutate: async ({ id, tile_size }) => {
      await client.cancelQueries({ queryKey: ["day"] });
      await client.cancelQueries({ queryKey: ["habits"] });
      const list = client.getQueryData<Habit[]>(["habits"]);
      const days = client.getQueriesData<DayView>({ queryKey: ["day"] });
      const previousTileSize =
        list?.find((h) => h.id === id)?.tile_size ??
        days.flatMap(([, v]) => v?.items ?? []).find((it) => it.habit.id === id)
          ?.habit.tile_size ??
        "compact";

      const patchHabit = (habit: Habit, size: TileSize): Habit =>
        habit.id === id ? { ...habit, tile_size: size } : habit;

      if (list) {
        client.setQueryData<Habit[]>(
          ["habits"],
          list.map((h) => patchHabit(h, tile_size)),
        );
      }
      for (const [key, view] of days) {
        if (!view) continue;
        client.setQueryData<DayView>(key, {
          ...view,
          items: view.items.map((item) =>
            item.habit.id === id
              ? { ...item, habit: patchHabit(item.habit, tile_size) }
              : item,
          ),
        });
      }
      return { id, previousTileSize };
    },
    onError: (error, _vars, context) => {
      if (context) {
        const restore = (habit: Habit): Habit =>
          habit.id === context.id
            ? { ...habit, tile_size: context.previousTileSize }
            : habit;
        const list = client.getQueryData<Habit[]>(["habits"]);
        if (list) {
          client.setQueryData<Habit[]>(["habits"], list.map(restore));
        }
        const days = client.getQueriesData<DayView>({ queryKey: ["day"] });
        for (const [key, view] of days) {
          if (!view) continue;
          client.setQueryData<DayView>(key, {
            ...view,
            items: view.items.map((item) =>
              item.habit.id === context.id
                ? { ...item, habit: restore(item.habit) }
                : item,
            ),
          });
        }
      }
      notifyProblem(
        "Tile size was not saved",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ["day"] }),
        client.invalidateQueries({ queryKey: ["habits"] }),
      ]),
  });
}

/**
 * [onDeleted] runs the moment the server confirms, before the lists are
 * fetched again: a screen showing the habit can leave first, instead of
 * finding it gone underneath itself.
 */
export function useDeleteHabit(onDeleted?: (id: string) => void) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteHabit(id),
    onSuccess: (_data, id) => {
      // Its history is gone with it: forget it, rather than ask the server
      // again for something that no longer exists.
      client.removeQueries({ queryKey: ["habit-entries", id], exact: true });
      onDeleted?.(id);
      return refreshData(client);
    },
  });
}

/**
 * Save a new habit order ([ids]: every habit, first to last; the server gives
 * them positions 0, 1, 2, ...). The habit list and any cached day on Today
 * move at once; a refusal puts the previous order back.
 */
export function useReorderHabits() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (ids: string[]) => api.reorderHabits(ids),
    onMutate: async (ids) => {
      await client.cancelQueries({ queryKey: ["habits"] });
      await client.cancelQueries({ queryKey: ["day"] });
      const list = client.getQueryData<Habit[]>(["habits"]);
      const days = client.getQueriesData<DayView>({ queryKey: ["day"] });
      const rank = new Map(ids.map((id, i) => [id, i]));
      const byRank = (a: string, b: string) =>
        (rank.get(a) ?? Number.MAX_SAFE_INTEGER) -
        (rank.get(b) ?? Number.MAX_SAFE_INTEGER);
      if (list) {
        client.setQueryData<Habit[]>(
          ["habits"],
          [...list]
            .sort((a, b) => byRank(a.id, b.id))
            .map((h) => ({ ...h, position: rank.get(h.id) ?? h.position })),
        );
      }
      for (const [key, view] of days) {
        if (!view) continue;
        client.setQueryData<DayView>(key, {
          ...view,
          items: [...view.items].sort((a, b) => byRank(a.habit.id, b.habit.id)),
        });
      }
      return { list, days };
    },
    onError: (error, _ids, context) => {
      if (context?.list) client.setQueryData(["habits"], context.list);
      for (const [key, view] of context?.days ?? []) {
        if (view) client.setQueryData(key, view);
      }
      notifyProblem(
        "The order was not saved",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: () => refreshData(client),
  });
}

/**
 * Reorder mode with groups on Tiles: a habit dragged past a group heading
 * joins that group. [ids] is every habit, first to last; [moves] the habits
 * whose group changes. The list and any cached day move at once; a refusal
 * puts them back.
 */
export function useArrangeHabits() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({
      ids,
      moves,
    }: {
      ids: string[];
      moves: { habitId: string; groupId: string | null }[];
    }) => {
      const byTarget = new Map<string | null, string[]>();
      for (const { habitId, groupId } of moves) {
        byTarget.set(groupId, [...(byTarget.get(groupId) ?? []), habitId]);
      }
      for (const [groupId, habitIds] of byTarget) {
        await api.moveToGroup(habitIds, groupId);
      }
      await api.reorderHabits(ids);
    },
    onMutate: async ({ ids, moves }) => {
      await client.cancelQueries({ queryKey: ["habits"] });
      await client.cancelQueries({ queryKey: ["day"] });
      const list = client.getQueryData<Habit[]>(["habits"]);
      const days = client.getQueriesData<DayView>({ queryKey: ["day"] });
      const rank = new Map(ids.map((id, i) => [id, i]));
      const groupOf = new Map(moves.map((m) => [m.habitId, m.groupId]));
      const byRank = (a: string, b: string) =>
        (rank.get(a) ?? Number.MAX_SAFE_INTEGER) -
        (rank.get(b) ?? Number.MAX_SAFE_INTEGER);
      const moved = (h: Habit): Habit =>
        groupOf.has(h.id) ? { ...h, group_id: groupOf.get(h.id) ?? null } : h;
      if (list) {
        client.setQueryData<Habit[]>(
          ["habits"],
          [...list]
            .sort((a, b) => byRank(a.id, b.id))
            .map((h) => ({
              ...moved(h),
              position: rank.get(h.id) ?? h.position,
            })),
        );
      }
      for (const [key, view] of days) {
        if (!view) continue;
        client.setQueryData<DayView>(key, {
          ...view,
          items: [...view.items]
            .sort((a, b) => byRank(a.habit.id, b.habit.id))
            .map((item) => ({ ...item, habit: moved(item.habit) })),
        });
      }
      return { list, days };
    },
    onError: (error, _vars, context) => {
      if (context?.list) client.setQueryData(["habits"], context.list);
      for (const [key, view] of context?.days ?? []) {
        if (view) client.setQueryData(key, view);
      }
      notifyProblem(
        "The order was not saved",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: () => refreshData(client),
  });
}

// ---------------------------------------------------------------- categories

export function useCreateCategory() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (input: CategoryInput) => api.createCategory(input),
    onSuccess: () => refreshData(client),
  });
}

export function useUpdateCategory() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...changes }: Partial<CategoryInput> & { id: string }) =>
      api.updateCategory(id, changes),
    onSuccess: () => refreshData(client),
  });
}

export function useDeleteCategory() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteCategory(id),
    onSuccess: () => refreshData(client),
  });
}

// ---------------------------------------------------------------- groups

/** A new group, holding [habit_ids] (Group mode on Tiles) or nothing yet. */
export function useCreateGroup() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (input: { name: string; habit_ids?: string[] }) =>
      api.createGroup(input),
    onSuccess: () => refreshData(client),
  });
}

export function useRenameGroup() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, name }: { id: string; name: string }) =>
      api.renameGroup(id, name),
    onSuccess: () => refreshData(client),
  });
}

/** Its habits stay, without a group. */
export function useDeleteGroup() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteGroup(id),
    onSuccess: () => refreshData(client),
  });
}

/** Put habits in a group, or in none (group_id null). */
export function useMoveToGroup() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      habit_ids,
      group_id,
    }: {
      habit_ids: string[];
      group_id: string | null;
    }) => api.moveToGroup(habit_ids, group_id),
    onSuccess: () => refreshData(client),
  });
}

/**
 * Save a new group order ([ids]: every group, first to last). The list moves
 * at once; a refusal puts the previous order back.
 */
export function useReorderGroups() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (ids: string[]) => api.reorderGroups(ids),
    onMutate: async (ids) => {
      await client.cancelQueries({ queryKey: ["groups"] });
      const list = client.getQueryData<Group[]>(["groups"]);
      if (list) {
        const rank = new Map(ids.map((id, i) => [id, i]));
        client.setQueryData<Group[]>(
          ["groups"],
          [...list]
            .map((g) => ({ ...g, position: rank.get(g.id) ?? g.position }))
            .sort((a, b) => a.position - b.position),
        );
      }
      return { list };
    },
    onError: (error, _ids, context) => {
      if (context?.list) client.setQueryData(["groups"], context.list);
      notifyProblem(
        "The order was not saved",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: () => refreshData(client),
  });
}

// ---------------------------------------------------------------- journal

export function useCreateJournal() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (input: JournalCreateInput) => api.createJournal(input),
    onSuccess: () => refreshJournal(client),
  });
}

export function useUpdateJournal() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, changes }: { id: string; changes: JournalPatchInput }) =>
      api.updateJournal(id, changes),
    onSuccess: () => refreshJournal(client),
  });
}

export function useDeleteJournal() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteJournal(id),
    onSuccess: () => refreshJournal(client),
  });
}

export function useCreateJournalEntry() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (input: JournalEntryCreateInput) =>
      api.createJournalEntry(input),
    onSuccess: () => refreshJournal(client),
  });
}

export function useUpdateJournalEntry() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      id,
      changes,
    }: {
      id: string;
      changes: JournalEntryPatchInput;
    }) => api.updateJournalEntry(id, changes),
    onSuccess: () => refreshJournal(client),
  });
}

export function useDeleteJournalEntry() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteJournalEntry(id),
    onSuccess: () => refreshJournal(client),
  });
}

export function useCreateJournalPrompt() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (text: string) => api.createJournalPrompt(text),
    onSuccess: () =>
      client.invalidateQueries({ queryKey: ["journal", "prompts"] }),
  });
}

export function useUpdateJournalPrompt() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, text }: { id: string; text: string }) =>
      api.updateJournalPrompt(id, { text }),
    onSuccess: () =>
      client.invalidateQueries({ queryKey: ["journal", "prompts"] }),
  });
}

export function useDeleteJournalPrompt() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.deleteJournalPrompt(id),
    onSuccess: () =>
      client.invalidateQueries({ queryKey: ["journal", "prompts"] }),
  });
}

// ---------------------------------------------------------------- ai & mcp

function refreshMcp(client: QueryClient) {
  return Promise.all([
    client.invalidateQueries({ queryKey: ["mcp-connections"] }),
    client.invalidateQueries({ queryKey: ["activity"] }),
  ]);
}

export function useCreateMcpKey() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (input: McpKeyCreateInput) => api.createMcpKey(input),
    onSuccess: () => refreshMcp(client),
  });
}

export function useUpdateMcpConnection() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({
      id,
      changes,
    }: {
      id: string;
      changes: McpConnectionPatchInput;
    }) => api.updateMcpConnection(id, changes),
    onMutate: async ({ id, changes }) => {
      await client.cancelQueries({ queryKey: ["mcp-connections"] });
      const prev = client.getQueryData<McpConnectionsResponse>([
        "mcp-connections",
      ]);
      if (prev) {
        client.setQueryData<McpConnectionsResponse>(["mcp-connections"], {
          ...prev,
          connections: prev.connections.map((c) => {
            if (c.id !== id) return c;
            return {
              ...c,
              name: changes.name ?? c.name,
              permissions: {
                can_log_habits:
                  changes.can_log_habits ?? c.permissions.can_log_habits,
                can_write_habits:
                  changes.can_write_habits ?? c.permissions.can_write_habits,
                can_read_journal:
                  changes.can_read_journal ?? c.permissions.can_read_journal,
                can_write_journal:
                  changes.can_write_journal ?? c.permissions.can_write_journal,
                can_archive_habits:
                  changes.can_archive_habits ??
                  c.permissions.can_archive_habits,
              },
            };
          }),
        });
      }
      return { prev };
    },
    onError: (error, _vars, context) => {
      if (context?.prev) {
        client.setQueryData(["mcp-connections"], context.prev);
      }
      notifyProblem(
        "Could not update permissions",
        error instanceof Error ? error.message : undefined,
      );
    },
    onSettled: () => refreshMcp(client),
  });
}

export function useRevokeMcpConnection() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.revokeMcpConnection(id),
    onSuccess: () => refreshMcp(client),
  });
}
